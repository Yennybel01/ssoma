package com.tuapp.ssoma.detection

import ai.onnxruntime.OrtException
import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tuapp.ssoma.Fechas
import com.tuapp.ssoma.database.DatabaseRepository
import com.tuapp.ssoma.database.InfractionEntity
import com.tuapp.ssoma.database.PersonaEntity
import com.tuapp.ssoma.database.RondaEntity
import com.tuapp.ssoma.recognition.EventoIdentidad
import com.tuapp.ssoma.recognition.FaceEngine
import com.tuapp.ssoma.recognition.FrameExtractor
import com.tuapp.ssoma.recognition.IdentityManager
import com.tuapp.ssoma.recognition.ReIdExtractor
import com.tuapp.ssoma.recognition.recortar
import com.tuapp.ssoma.reporting.ReportManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException
import java.util.Date

class DetectionViewModel(context: Context) : ViewModel() {

    private val appContext = context.applicationContext

    private val _detections = MutableStateFlow<List<Detection>>(emptyList())
    val detections: StateFlow<List<Detection>> = _detections.asStateFlow()

    private val _persons = MutableStateFlow<List<PersonInfo>>(emptyList())
    val persons: StateFlow<List<PersonInfo>> = _persons.asStateFlow()

    private val _infractions = MutableStateFlow<List<ComplianceEvaluator.NewInfraction>>(emptyList())
    val infractions: StateFlow<List<ComplianceEvaluator.NewInfraction>> = _infractions.asStateFlow()

    /** Ronda en curso; null si no hay ninguna. */
    private val _rondaId = MutableStateFlow<Int?>(null)
    val rondaId: StateFlow<Int?> = _rondaId.asStateFlow()

    /** Se está iniciando o cerrando una ronda. */
    private val _ocupado = MutableStateFlow(false)
    val ocupado: StateFlow<Boolean> = _ocupado.asStateFlow()

    /** PDF recién generado al finalizar la ronda. */
    private val _reporteListo = MutableStateFlow<File?>(null)
    val reporteListo: StateFlow<File?> = _reporteListo.asStateFlow()

    private val _mensaje = MutableStateFlow<String?>(null)
    val mensaje: StateFlow<String?> = _mensaje.asStateFlow()

    // Tamaño del fotograma analizado (para escalar las cajas a la pantalla)
    private val _frameSize = MutableStateFlow(960 to 1280)
    val frameSize: StateFlow<Pair<Int, Int>> = _frameSize.asStateFlow()

    private val repository = DatabaseRepository.getInstance(appContext)
    private val reportes = ReportManager(appContext)

    val rondas: StateFlow<List<RondaEntity>> = repository.rondasFinalizadas
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Los modelos se cargan con el primer fotograma, en el hilo de análisis
    private val detector by lazy { EppDetector.getInstance(appContext) }
    private val reId by lazy { ReIdExtractor(appContext) }
    private val rostros by lazy { FaceEngine.getInstance(appContext) }

    /** Protege el estado que comparten el hilo de la cámara y el inicio/fin de ronda. */
    private val lock = Any()
    private val tracker = PersonTracker()
    private val identidades = IdentityManager()
    private val evaluador = ComplianceEvaluator()
    private var inicioRonda = 0L

    init {
        // Dispatchers.Default: esperar el lock en el hilo principal trabaría la pantalla
        viewModelScope.launch(Dispatchers.Default) {
            repository.trabajadoresConocidos.collect { lista ->
                synchronized(lock) { identidades.actualizarTrabajadores(lista) }
            }
        }
        // ocupado impide iniciar una ronda nueva mientras se cierran las que quedaron abiertas
        _ocupado.value = true
        viewModelScope.launch {
            try {
                reportes.recuperarRondasAbiertas()
            } finally {
                _ocupado.value = false
            }
        }
    }

    // ---------- Análisis ----------

    /** Se llama desde el hilo de análisis de la cámara. */
    fun processFrame(bitmap: Bitmap) {
        try {
            val todas = detector.detect(bitmap)
            synchronized(lock) { analizar(bitmap, todas) }
        } catch (e: OrtException) {
            Log.e(TAG, "Error al ejecutar los modelos", e)
            _mensaje.value = "Error al ejecutar los modelos: ${e.message}"
        }
    }

    private fun analizar(bitmap: Bitmap, todas: List<Detection>) {
        val (personas, epp) = todas.partition { it.label == "Person" }
        val visibles = tracker.update(personas)
        val vivos = tracker.idsVivos

        val (identificadas, eventos) = identidades.procesar(
            visibles, vivos, FrameExtractor(bitmap, visibles, { reId }, { rostros })
        )
        val ronda = _rondaId.value
        eventos.forEach { aplicar(it, ronda) }

        evaluador.conservarTracks(vivos)
        val (evaluadas, nuevas) = evaluador.evaluate(identificadas, epp, bitmap.height)

        _frameSize.value = bitmap.width to bitmap.height
        _detections.value = epp
        _persons.value = evaluadas

        // Sin ronda activa solo se muestra la detección; no se registra nada
        if (ronda != null) nuevas.forEach { registrarInfraccion(it, bitmap, ronda) }
    }

    private fun aplicar(evento: EventoIdentidad, ronda: Int?) {
        when (evento) {
            is EventoIdentidad.NuevaPersona -> if (ronda != null) {
                repository.guardarPersona(
                    PersonaEntity(
                        rondaId = ronda,
                        numero = evento.numero,
                        primeraVez = Fechas.fechaHora(Date())
                    )
                )
            }

            is EventoIdentidad.Identificada -> {
                _infractions.update { lista ->
                    lista.map {
                        if (it.personaId == evento.numero) it.copy(nombre = evento.trabajador.nombre) else it
                    }
                }
                if (ronda != null) {
                    repository.identificarPersona(
                        ronda, evento.numero, evento.trabajador, evento.similitud
                    )
                }
            }

            is EventoIdentidad.Fusion -> {
                evaluador.fusionar(evento.origen, evento.destino)
                _infractions.update { lista ->
                    lista.map {
                        if (it.personaId == evento.origen) {
                            it.copy(personaId = evento.destino, nombre = evento.nombre)
                        } else {
                            it
                        }
                    }.distinctBy { it.personaId to it.type }
                }
                if (ronda != null) repository.fusionarPersonas(ronda, evento.origen, evento.destino)
            }

            is EventoIdentidad.CambioDePersona -> evaluador.olvidarTrack(evento.trackId)
        }
    }

    private fun registrarInfraccion(
        infraccion: ComplianceEvaluator.NewInfraction,
        frame: Bitmap,
        ronda: Int
    ) {
        _infractions.update { it + infraccion }
        val ahora = Date()
        repository.guardarInfraccion(
            InfractionEntity(
                trackId = infraccion.trackId,
                tipo = infraccion.type,
                regla = infraccion.rule,
                fechaHora = Fechas.fechaHora(ahora),
                hora = Fechas.hora(ahora),
                rondaId = ronda,
                bboxLeft = infraccion.bbox.left,
                bboxTop = infraccion.bbox.top,
                bboxRight = infraccion.bbox.right,
                bboxBottom = infraccion.bbox.bottom,
                personaId = infraccion.personaId,
                evidencia = guardarEvidencia(frame, infraccion, ronda, ahora)
            )
        )
    }

    /** Guarda el recorte de la persona y devuelve su ruta, o "" si no se pudo. */
    private fun guardarEvidencia(
        frame: Bitmap,
        infraccion: ComplianceEvaluator.NewInfraction,
        ronda: Int,
        fecha: Date
    ): String {
        val b = infraccion.bbox
        val mx = b.width * 0.1f
        val my = b.height * 0.1f
        val recorte = frame.recortar(
            BoundingBox(b.left - mx, b.top - my, b.right + mx, b.bottom + my)
        ) ?: return ""
        return try {
            val carpeta = File(appContext.filesDir, "evidencias/ronda_$ronda").apply { mkdirs() }
            val tipo = infraccion.type.replace(' ', '_')
            val archivo = File(carpeta, "p${infraccion.personaId}_${tipo}_${fecha.time}.jpg")
            // El PDF la muestra pequeña: 480 px de alto alcanzan y el archivo queda liviano
            val escala = minOf(1f, 480f / recorte.height)
            val reducido = Bitmap.createScaledBitmap(
                recorte,
                (recorte.width * escala).toInt().coerceAtLeast(1),
                (recorte.height * escala).toInt().coerceAtLeast(1),
                true
            )
            archivo.outputStream().use { reducido.compress(Bitmap.CompressFormat.JPEG, 85, it) }
            archivo.path
        } catch (e: IOException) {
            Log.e(TAG, "No se pudo guardar la evidencia", e)
            ""
        }
    }

    // ---------- Rondas ----------

    fun iniciarRonda(fuente: String = "Cámara") {
        if (_rondaId.value != null || _ocupado.value) return
        _ocupado.value = true
        viewModelScope.launch(Dispatchers.Default) {
            try {
                val ahora = Date()
                val id = repository.crearRonda(Fechas.fechaHora(ahora), fuente)
                synchronized(lock) {
                    // Cada ronda empieza sin personas ni historial de la anterior
                    tracker.reset()
                    identidades.reset()
                    evaluador.reset()
                    _infractions.value = emptyList()
                    inicioRonda = ahora.time
                    _rondaId.value = id
                }
            } finally {
                _ocupado.value = false
            }
        }
    }

    /** Cierra la ronda y genera su PDF automáticamente. */
    fun finalizarRonda() {
        if (_rondaId.value == null || _ocupado.value) return
        _ocupado.value = true
        viewModelScope.launch(Dispatchers.Default) {
            try {
                val ahora = Date()
                val id = synchronized(lock) { _rondaId.value.also { _rondaId.value = null } }
                    ?: return@launch
                repository.finalizarRonda(
                    id, Fechas.fechaHora(ahora), (ahora.time - inicioRonda) / 1000f
                )
                val pdf = reportes.generar(id)
                if (pdf != null) {
                    _reporteListo.value = pdf
                } else {
                    _mensaje.value = "La ronda se guardó, pero no se pudo generar el PDF"
                }
            } finally {
                _ocupado.value = false
            }
        }
    }

    /** Busca el PDF de una ronda anterior (lo rehace si falta) y lo entrega a [accion]. */
    fun conReporte(rondaId: Int, accion: (File) -> Unit) {
        viewModelScope.launch {
            val pdf = reportes.obtener(rondaId)
            if (pdf != null) accion(pdf) else _mensaje.value = "No se pudo generar el PDF"
        }
    }

    fun reporteVisto() {
        _reporteListo.value = null
    }

    fun mensajeVisto() {
        _mensaje.value = null
    }

    private companion object {
        const val TAG = "DetectionViewModel"
    }
}
