package com.tuapp.ssoma.detection

import ai.onnxruntime.OrtException
import android.content.Context
import android.graphics.Bitmap
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.camera.core.ImageProxy
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tuapp.ssoma.Fechas
import com.tuapp.ssoma.Preferencias
import com.tuapp.ssoma.camera.VideoReader
import com.tuapp.ssoma.camera.aGris
import com.tuapp.ssoma.camera.focalRelativa
import com.tuapp.ssoma.database.DatabaseRepository
import com.tuapp.ssoma.database.FUENTE_VIDEO
import com.tuapp.ssoma.database.IncidenciaDetalle
import com.tuapp.ssoma.database.InfractionEntity
import com.tuapp.ssoma.database.MarcadorEntity
import com.tuapp.ssoma.database.PersonaEntity
import com.tuapp.ssoma.database.PuntoRecorridoEntity
import com.tuapp.ssoma.database.RondaEntity
import com.tuapp.ssoma.odometry.EstadoRecorrido
import com.tuapp.ssoma.odometry.PuntoMapa
import com.tuapp.ssoma.odometry.VisualOdometry
import com.tuapp.ssoma.recognition.EventoIdentidad
import com.tuapp.ssoma.recognition.FaceEngine
import com.tuapp.ssoma.recognition.FrameExtractor
import com.tuapp.ssoma.recognition.IdentityManager
import com.tuapp.ssoma.recognition.ReIdExtractor
import com.tuapp.ssoma.recognition.recortar
import com.tuapp.ssoma.reporting.MarcadoresPdf
import com.tuapp.ssoma.reporting.ReportManager
import com.tuapp.ssoma.reporting.VideoResultado
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.opencv.android.OpenCVLoader
import org.opencv.core.CvException
import java.io.File
import java.io.IOException
import java.util.Date
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Video guardado que se está analizando, con el último fotograma procesado. */
data class EstadoVideo(val fotograma: Bitmap, val posicionMs: Long, val duracionMs: Long) {
    val avance: Float get() = (posicionMs.toFloat() / duracionMs).coerceIn(0f, 1f)
}

class DetectionViewModel(context: Context) : ViewModel() {

    private val appContext = context.applicationContext

    private val _persons = MutableStateFlow<List<PersonInfo>>(emptyList())
    val persons: StateFlow<List<PersonInfo>> = _persons.asStateFlow()

    /** Cascos y chalecos (puestos o faltantes) detectados en el último fotograma. */
    private val _epp = MutableStateFlow<List<Detection>>(emptyList())
    val epp: StateFlow<List<Detection>> = _epp.asStateFlow()

    /** Ronda en curso; null si no hay ninguna. */
    private val _rondaId = MutableStateFlow<Int?>(null)
    val rondaId: StateFlow<Int?> = _rondaId.asStateFlow()

    /** Distinto de null solo si la ronda en curso analiza un video y no la cámara. */
    private val _video = MutableStateFlow<EstadoVideo?>(null)
    val video: StateFlow<EstadoVideo?> = _video.asStateFlow()

    /** La ronda con la cámara se está guardando en un video. */
    private val _grabando = MutableStateFlow(false)
    val grabando: StateFlow<Boolean> = _grabando.asStateFlow()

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

    private val preferencias = Preferencias.getInstance(appContext)

    val datos: StateFlow<Preferencias.Datos> = preferencias.datos

    val rondas: StateFlow<List<RondaEntity>> = repository.rondasFinalizadas
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val pendientes: StateFlow<List<IncidenciaDetalle>> = repository.incidenciasPendientes
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Incidencias de la ronda en curso. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val incidencias: StateFlow<List<IncidenciaDetalle>> = _rondaId
        .flatMapLatest { id -> if (id == null) flowOf(emptyList<IncidenciaDetalle>()) else repository.incidenciasDeRonda(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Nombre de cada marcador ArUco registrado. */
    val marcadores: StateFlow<List<MarcadorEntity>> = repository.marcadores
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _recorrido = MutableStateFlow(EstadoRecorrido())
    val recorrido: StateFlow<EstadoRecorrido> = _recorrido.asStateFlow()

    /** Fotogramas analizados por segundo. */
    private val _fps = MutableStateFlow(0)
    val fps: StateFlow<Int> = _fps.asStateFlow()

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
    private var inicioFps = 0L
    private var cuentaFps = 0

    // Video de la ronda con la cámara. Va aparte de lock para no frenar el resto mientras codifica
    private val lockGrabacion = Any()
    private var grabacion: VideoResultado? = null
    private var rondaGrabada: Int? = null
    private var inicioGrabacion = 0L
    private var cuadrosGrabados = 0

    // Odometría: solo se usa desde el hilo de la cámara
    private val openCvListo by lazy { OpenCVLoader.initLocal() }
    private val focal by lazy { focalRelativa(appContext) * VisualOdometry.LADO }
    private var odometria: VisualOdometry? = null
    private var rondaOdometria: Int? = null
    @Volatile private var guardadoRecorrido = 0L

    private val sensores = appContext.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val sensorGravedad = sensores.getDefaultSensor(Sensor.TYPE_GRAVITY)

    @Volatile private var gravedad: FloatArray? = null
    private val escuchaGravedad = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            gravedad = event.values.clone()
        }

        override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
    }

    init {
        // Dispatchers.Default: esperar el lock en el hilo principal trabaría la pantalla
        viewModelScope.launch(Dispatchers.Default) {
            repository.trabajadoresConocidos.collect { lista ->
                synchronized(lock) { identidades.actualizarTrabajadores(lista) }
            }
        }
        sensorGravedad?.let {
            sensores.registerListener(escuchaGravedad, it, SensorManager.SENSOR_DELAY_UI)
        }
        // ocupado impide iniciar una ronda nueva mientras se cierran las que quedaron abiertas
        _ocupado.value = true
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { VideoResultado.borrarIncompletos(appContext) }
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
            var ronda: Int? = null
            var personas = emptyList<PersonInfo>()
            var epp = emptyList<Detection>()
            synchronized(lock) {
                // Un último fotograma de la cámara puede llegar cuando ya empezó un video
                if (_video.value == null) {
                    analizar(bitmap, todas)
                    ronda = _rondaId.value
                    personas = _persons.value
                    epp = _epp.value
                }
            }
            ronda?.let { grabar(it, bitmap, personas, epp) }
            medirFps()
        } catch (e: OrtException) {
            Log.e(TAG, "Error al ejecutar los modelos", e)
            _mensaje.value = "Error al ejecutar los modelos: ${e.message}"
        }
    }

    /** Agrega un fotograma de la cámara, con sus cajas, al video de la ronda. */
    private fun grabar(ronda: Int, frame: Bitmap, personas: List<PersonInfo>, epp: List<Detection>) {
        synchronized(lockGrabacion) {
            // La ronda pudo finalizar mientras se esperaba
            if (_rondaId.value != ronda) return
            val ahora = SystemClock.elapsedRealtime()
            if (rondaGrabada != ronda) {
                rondaGrabada = ronda
                inicioGrabacion = ahora
                cuadrosGrabados = 0
                // Más chico que el análisis: codificar no debe bajar mucho los FPS
                val escala = minOf(1f, LADO_GRABACION / maxOf(frame.width, frame.height))
                grabacion = VideoResultado.crear(
                    appContext, ronda,
                    (frame.width * escala).toInt(), (frame.height * escala).toInt(), FPS_GRABACION
                )
                _grabando.value = grabacion != null
                if (grabacion == null) _mensaje.value = "Este celular no pudo grabar la ronda. La inspección continúa."
            }
            val video = grabacion ?: return
            if (cuadrosGrabados++ % 50 == 0 && appContext.filesDir.usableSpace < ESPACIO_MINIMO) {
                terminarGrabacion()
                _mensaje.value = "Queda poco espacio: se dejó de grabar, pero la inspección continúa."
                return
            }
            video.agregar(frame, personas, epp, ahora - inicioGrabacion, Fechas.hora(Date()))
        }
    }

    /** Cierra el video de la cámara, si hay uno abierto. */
    private fun terminarGrabacion() {
        synchronized(lockGrabacion) {
            val video = grabacion ?: return
            grabacion = null
            _grabando.value = false
            if (!video.cerrar()) _mensaje.value = VIDEO_NO_CREADO
        }
    }

    private fun medirFps() {
        cuentaFps++
        val ahora = SystemClock.elapsedRealtime()
        val pasado = ahora - inicioFps
        if (pasado >= 1000) {
            _fps.value = (cuentaFps * 1000f / pasado).roundToInt()
            cuentaFps = 0
            inicioFps = ahora
        }
    }

    /** Se llama con cada imagen, en el hilo de la cámara: actualiza el recorrido. */
    fun procesarImagen(imagen: ImageProxy) {
        val ronda = _rondaId.value
        if (ronda == null || _video.value != null) {
            odometria = null
            rondaOdometria = null
            return
        }
        if (!openCvListo) return
        if (rondaOdometria != ronda) {
            // Sin la gravedad el mapa saldría inclinado: se espera la primera lectura
            if (sensorGravedad != null && gravedad == null) return
            odometria = VisualOdometry(focal, VisualOdometry.LADO_MARCADOR_M, gravedad)
            rondaOdometria = ronda
        }
        val calculo = odometria ?: return
        val gris = imagen.aGris()
        val estado = try {
            calculo.procesar(gris, imagen.imageInfo.timestamp / 1e9)
        } catch (e: CvException) {
            Log.e(TAG, "Error en la odometría", e)
            return
        } finally {
            gris.release()
        }

        // Sin tomar el lock: la detección lo retiene mucho y aquí se perderían imágenes
        if (_rondaId.value != ronda) return
        _recorrido.value = estado
        // Guardado periódico: si la app se cierra no se pierde el recorrido
        val ahora = SystemClock.elapsedRealtime()
        if (ahora - guardadoRecorrido > 10_000) {
            guardadoRecorrido = ahora
            guardarRecorrido(ronda, estado)
        }
    }

    private fun guardarRecorrido(ronda: Int, estado: EstadoRecorrido) {
        repository.guardarRecorrido(
            ronda, estado.ruta.mapIndexed { i, p -> PuntoRecorridoEntity(ronda, i, p.x, p.z) }
        )
    }

    /** Nombre del marcador más cercano (hasta 10 m); si no hay, el lugar de la ronda. */
    private fun ubicacion(estado: EstadoRecorrido): String {
        val cercano = estado.marcadores.minByOrNull { (_, p) ->
            hypot(p.x - estado.posicion.x, p.z - estado.posicion.z)
        }
        if (cercano != null) {
            val p = cercano.value
            if (hypot(p.x - estado.posicion.x, p.z - estado.posicion.z) <= 10f) {
                return nombreMarcador(cercano.key)
            }
        }
        return preferencias.datos.value.lugar
    }

    fun nombreMarcador(id: Int): String =
        marcadores.value.firstOrNull { it.id == id }?.nombre ?: "Marcador $id"

    /** [videoMs]: posición en el video; null si la imagen es de la cámara. */
    private fun analizar(bitmap: Bitmap, todas: List<Detection>, videoMs: Long? = null) {
        val (personas, epp) = todas.partition { it.label == "Person" }
        val visibles = tracker.update(personas)
        val vivos = tracker.idsVivos

        val (identificadas, eventos) = identidades.procesar(
            visibles, vivos, FrameExtractor(bitmap, visibles, { reId }, { rostros })
        )
        val ronda = _rondaId.value
        eventos.forEach { aplicar(it, ronda, videoMs) }

        evaluador.conservarTracks(vivos)
        val (evaluadas, nuevas) = evaluador.evaluate(identificadas, epp, bitmap.height)

        _frameSize.value = bitmap.width to bitmap.height
        _persons.value = evaluadas
        _epp.value = epp

        // Sin ronda activa solo se muestra la detección; no se registra nada
        if (ronda != null) nuevas.forEach { registrarInfraccion(it, bitmap, ronda, videoMs) }
    }

    private fun aplicar(evento: EventoIdentidad, ronda: Int?, videoMs: Long?) {
        when (evento) {
            is EventoIdentidad.NuevaPersona -> if (ronda != null) {
                repository.guardarPersona(
                    PersonaEntity(
                        rondaId = ronda,
                        numero = evento.numero,
                        primeraVez = if (videoMs != null) "$FUENTE_VIDEO ${enVideo(videoMs)}" else Fechas.fechaHora(Date())
                    )
                )
            }

            is EventoIdentidad.Identificada -> {
                if (ronda != null) {
                    repository.identificarPersona(
                        ronda, evento.numero, evento.trabajador, evento.similitud
                    )
                }
            }

            is EventoIdentidad.Fusion -> {
                evaluador.fusionar(evento.origen, evento.destino)
                if (ronda != null) repository.fusionarPersonas(ronda, evento.origen, evento.destino)
            }

            is EventoIdentidad.CambioDePersona -> evaluador.olvidarTrack(evento.trackId)
        }
    }

    private fun registrarInfraccion(
        infraccion: ComplianceEvaluator.NewInfraction,
        frame: Bitmap,
        ronda: Int,
        videoMs: Long?
    ) {
        val camino = _recorrido.value
        val ahora = Date()
        repository.guardarInfraccion(
            InfractionEntity(
                trackId = infraccion.trackId,
                tipo = infraccion.type,
                regla = infraccion.rule,
                fechaHora = Fechas.fechaHora(ahora),
                hora = if (videoMs != null) enVideo(videoMs) else Fechas.hora(ahora),
                rondaId = ronda,
                bboxLeft = infraccion.bbox.left,
                bboxTop = infraccion.bbox.top,
                bboxRight = infraccion.bbox.right,
                bboxBottom = infraccion.bbox.bottom,
                personaId = infraccion.personaId,
                evidencia = guardarEvidencia(frame, infraccion, ronda, ahora),
                ubicacion = if (videoMs != null) "Video, ${enVideo(videoMs)}" else ubicacion(camino),
                punto = if (videoMs != null) -1 else camino.ruta.size - 1
            )
        )
    }

    private fun enVideo(ms: Long): String = Fechas.duracion((ms / 1000).toInt())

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

    fun iniciarRonda() {
        if (_rondaId.value != null || _ocupado.value) return
        _ocupado.value = true
        viewModelScope.launch(Dispatchers.Default) {
            try {
                abrirRonda("Cámara", null)
            } finally {
                _ocupado.value = false
            }
        }
    }

    private suspend fun abrirRonda(fuente: String, video: EstadoVideo?): Int {
        val ahora = Date()
        val id = repository.crearRonda(
            RondaEntity(
                fechaInicio = Fechas.fechaHora(ahora),
                fuente = fuente,
                lugar = preferencias.datos.value.lugar,
                supervisor = preferencias.datos.value.supervisor
            )
        )
        synchronized(lock) {
            // Cada ronda empieza sin personas ni historial de la anterior
            tracker.reset()
            identidades.reset()
            evaluador.reset()
            _persons.value = emptyList()
            _epp.value = emptyList()
            _recorrido.value = EstadoRecorrido()
            guardadoRecorrido = 0L
            inicioRonda = ahora.time
            // Antes que rondaId: con una ronda y sin video la interfaz abre la cámara
            _video.value = video
            _rondaId.value = id
        }
        return id
    }

    /** Analiza un video guardado como una ronda más: al terminar genera su PDF. */
    fun analizarVideo(uri: Uri) {
        if (_rondaId.value != null || _ocupado.value) return
        _ocupado.value = true
        viewModelScope.launch(Dispatchers.Default) {
            val lector = VideoReader.abrir(appContext, uri)
            if (lector == null) {
                _mensaje.value = VIDEO_ILEGIBLE
                _ocupado.value = false
                return@launch
            }
            try {
                val (ronda, primero) = try {
                    val primero = lector.fotograma(0)
                    if (primero == null) {
                        _mensaje.value = VIDEO_ILEGIBLE
                        return@launch
                    }
                    abrirRonda(
                        "$FUENTE_VIDEO: ${lector.nombre}", EstadoVideo(primero, 0, lector.duracionMs)
                    ) to primero
                } finally {
                    _ocupado.value = false
                }
                val salida = VideoResultado.crear(
                    appContext, ronda, primero.width, primero.height, (1000 / PASO_VIDEO_MS).toInt()
                )
                recorrerVideo(lector, ronda, salida) { isActive }
                val guardado = salida?.cerrar() ?: false
                if (!guardado && _mensaje.value == null) {
                    _mensaje.value = VIDEO_NO_CREADO
                }
                // En el hilo principal, igual que el botón: así no se cierra dos veces
                withContext(Dispatchers.Main) {
                    if (_rondaId.value == ronda) finalizarRonda()
                }
            } finally {
                lector.cerrar()
            }
        }
    }

    /** Termina al final del video, si se cierra la ronda o si falla un modelo. */
    private fun recorrerVideo(
        lector: VideoReader,
        ronda: Int,
        salida: VideoResultado?,
        activo: () -> Boolean
    ) {
        try {
            var ms = 0L
            while (ms < lector.duracionMs) {
                if (!activo() || _rondaId.value != ronda) return
                val fotograma = lector.fotograma(ms)
                if (fotograma != null) {
                    val todas = detector.detect(fotograma)
                    val (personas, epp) = synchronized(lock) {
                        // La ronda pudo cerrarse mientras se ejecutaba el detector
                        if (_rondaId.value != ronda) return
                        analizar(fotograma, todas, ms)
                        _video.value = EstadoVideo(fotograma, ms, lector.duracionMs)
                        _persons.value to _epp.value
                    }
                    salida?.agregar(fotograma, personas, epp, ms, enVideo(ms))
                }
                ms += PASO_VIDEO_MS
            }
            synchronized(lock) {
                if (_rondaId.value == ronda) {
                    _video.value = _video.value?.copy(posicionMs = lector.duracionMs)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error al analizar el video", e)
            _mensaje.value = "El análisis del video se detuvo: ${e.message}. " +
                "El reporte solo incluye la parte analizada."
        }
    }

    /** Cierra la ronda y genera su PDF automáticamente. */
    fun finalizarRonda() {
        if (_rondaId.value == null || _ocupado.value) return
        _ocupado.value = true
        viewModelScope.launch(Dispatchers.Default) {
            try {
                val ahora = Date()
                val (id, video) = synchronized(lock) {
                    val abierta = _rondaId.value ?: return@launch
                    val analizado = _video.value
                    if (analizado == null) guardarRecorrido(abierta, _recorrido.value)
                    // En este orden: con una ronda y sin video la interfaz abre la cámara
                    _rondaId.value = null
                    _video.value = null
                    abierta to analizado
                }
                _fps.value = 0
                terminarGrabacion()
                repository.finalizarRonda(
                    id, Fechas.fechaHora(ahora), (video?.posicionMs ?: (ahora.time - inicioRonda)) / 1000f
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

    fun tieneVideo(rondaId: Int): Boolean = VideoResultado.archivo(appContext, rondaId).exists()

    /** Entrega a [accion] el video con los cuadros de una ronda, si existe. */
    fun conVideo(rondaId: Int, accion: (File) -> Unit) {
        val video = VideoResultado.archivo(appContext, rondaId)
        if (video.exists()) accion(video) else _mensaje.value = "Esta ronda no tiene video con resultados"
    }

    fun guardarDatos(supervisor: String, lugar: String) = preferencias.guardar(supervisor, lugar)

    fun incidencia(id: Int): Flow<IncidenciaDetalle?> = repository.incidencia(id)

    fun incidenciasDeRonda(id: Int): Flow<List<IncidenciaDetalle>> = repository.incidenciasDeRonda(id)

    suspend fun recorridoDeRonda(id: Int): List<PuntoMapa> =
        repository.getRecorrido(id).map { PuntoMapa(it.x, it.z) }

    fun cambiarEstado(incidenciaId: Int, estado: String) {
        viewModelScope.launch { repository.cambiarEstado(incidenciaId, estado) }
    }

    fun guardarMarcador(id: Int, nombre: String) {
        viewModelScope.launch { repository.guardarMarcador(MarcadorEntity(id, nombre.trim())) }
    }

    fun eliminarMarcador(id: Int) {
        viewModelScope.launch { repository.eliminarMarcador(id) }
    }

    /** Crea las hojas para imprimir y las entrega a [accion]. */
    fun imprimirMarcadores(accion: (File) -> Unit) {
        viewModelScope.launch {
            val pdf = withContext(Dispatchers.IO) {
                try {
                    MarcadoresPdf.generar(appContext, marcadores.value)
                } catch (e: IOException) {
                    Log.e(TAG, "No se pudieron generar los marcadores", e)
                    null
                }
            }
            if (pdf != null) accion(pdf) else _mensaje.value = "No se pudieron generar los marcadores"
        }
    }

    override fun onCleared() {
        sensores.unregisterListener(escuchaGravedad)
        // Sin cerrarlo, el video de una ronda abierta quedaría ilegible
        terminarGrabacion()
    }

    fun reporteVisto() {
        _reporteListo.value = null
    }

    fun mensajeVisto() {
        _mensaje.value = null
    }

    private companion object {
        const val TAG = "DetectionViewModel"

        /** Cinco fotogramas por segundo: analizarlos todos tardaría mucho más. */
        const val PASO_VIDEO_MS = 200L
        const val VIDEO_NO_CREADO = "No se pudo crear el video con los cuadros. El reporte sí se genera."

        const val LADO_GRABACION = 960f

        /** Orientativo: cada fotograma lleva su tiempo real. */
        const val FPS_GRABACION = 5
        const val ESPACIO_MINIMO = 300L * 1024 * 1024
        const val VIDEO_ILEGIBLE = "No se pudo leer el video. Pruebe con otro archivo MP4."
    }
}
