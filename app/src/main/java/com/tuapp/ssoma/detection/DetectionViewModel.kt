package com.tuapp.ssoma.detection

import android.content.Context
import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tuapp.ssoma.database.DatabaseRepository
import com.tuapp.ssoma.reporting.PdfReportGenerator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class DetectionViewModel(context: Context) : ViewModel() {

    private val appContext = context.applicationContext

    private val _detections = MutableStateFlow<List<Detection>>(emptyList())
    val detections: StateFlow<List<Detection>> = _detections.asStateFlow()

    private val _persons = MutableStateFlow<List<PersonInfo>>(emptyList())
    val persons: StateFlow<List<PersonInfo>> = _persons.asStateFlow()

    private val _infractions = MutableStateFlow<List<ComplianceEvaluator.NewInfraction>>(emptyList())
    val infractions: StateFlow<List<ComplianceEvaluator.NewInfraction>> = _infractions.asStateFlow()

    private val _isDetecting = MutableStateFlow(false)
    val isDetecting: StateFlow<Boolean> = _isDetecting.asStateFlow()

    private val _rondaId = MutableStateFlow<Int?>(null)
    val rondaId: StateFlow<Int?> = _rondaId.asStateFlow()

    // Tamaño del fotograma analizado (para escalar las cajas a la pantalla)
    private val _frameSize = MutableStateFlow(480 to 640)
    val frameSize: StateFlow<Pair<Int, Int>> = _frameSize.asStateFlow()

    private val complianceEvaluator = ComplianceEvaluator()
    private val tracker = PersonTracker()
    private val databaseRepository = DatabaseRepository(appContext)
    private val pdfGenerator = PdfReportGenerator(appContext)

    // Se crea la primera vez que llega un fotograma (hilo de análisis, no el principal)
    private val detector by lazy { EppDetector.getInstance(appContext) }

    private var rondaStartTime = 0L

    private fun formatoFechaHora(fecha: Date): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(fecha)

    private fun formatoHora(fecha: Date): String =
        SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(fecha)

    /** Se llama desde el hilo de análisis de la cámara. */
    fun processFrame(bitmap: Bitmap) {
        val all = detector.detect(bitmap)
        val personDets = all.filter { it.label == "Person" }
        val eppDets = all.filter { it.label != "Person" }

        val tracked = tracker.update(personDets)

        _frameSize.value = bitmap.width to bitmap.height
        _detections.value = eppDets
        evaluateCompliance(tracked, eppDets, bitmap.height)
    }

    fun updateDetections(newDetections: List<Detection>) {
        _detections.value = newDetections
    }

    fun updatePersons(newPersons: List<PersonInfo>) {
        _persons.value = newPersons
    }

    fun addInfraction(infraction: ComplianceEvaluator.NewInfraction) {
        _infractions.update { it + infraction }

        val ahora = Date()
        databaseRepository.insertarInfracionAsync(
            trackId = infraction.trackId,
            tipo = infraction.type,
            regla = infraction.rule,
            fechaHora = formatoFechaHora(ahora),
            hora = formatoHora(ahora),
            rondaId = _rondaId.value ?: 0
        ) { insertedId ->
            // Guardado exitoso
        }
    }

    fun iniciarRonda(fuente: String) {
        val ahora = Date()
        rondaStartTime = ahora.time
        databaseRepository.crearRondaAsync(formatoFechaHora(ahora), fuente) { id ->
            _rondaId.value = id.toInt()
        }
    }

    fun finalizarRonda() {
        val ahora = Date()
        val duracionSeg = (ahora.time - rondaStartTime) / 1000f
        val idRonda = _rondaId.value ?: 0
        val totalInfracciones = _infractions.value.size

        databaseRepository.finalizarRondaAsync(
            rondaId = idRonda,
            fechaFin = formatoFechaHora(ahora),
            duracionSeg = duracionSeg,
            totalInfracciones = totalInfracciones
        ) {
            databaseRepository.getInfraccionesDeRondaAsync(idRonda) { infracciones ->
                viewModelScope.launch {
                    val ronda = databaseRepository.getUltimaRonda()
                    if (ronda != null) {
                        withContext(Dispatchers.IO) {
                            pdfGenerator.generarReportePDF(ronda, infracciones)
                        }
                    }
                }
            }
        }
    }

    @Synchronized
    fun clearInfractions() {
        _infractions.value = emptyList()
        _persons.value = emptyList()
        complianceEvaluator.reset()
        tracker.reset()
    }

    fun setDetecting(value: Boolean) {
        _isDetecting.value = value
    }

    @Synchronized
    fun evaluateCompliance(
        persons: List<PersonInfo>,
        detections: List<Detection>,
        imageHeight: Int
    ) {
        val (results, newInfractions) = complianceEvaluator.evaluate(persons, detections, imageHeight)
        // toPersonInfo() ya trae helmetStatus, vestStatus e infractions
        _persons.value = results.values.map { it.toPersonInfo() }

        for (inf in newInfractions) {
            addInfraction(inf)
        }
    }
}