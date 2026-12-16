package com.tuapp.ssoma.recognition

import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tuapp.ssoma.Fechas
import com.tuapp.ssoma.database.DatabaseRepository
import com.tuapp.ssoma.database.TrabajadorEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Date

/** Alta y baja de trabajadores con su rostro. */
class RegistroViewModel(context: Context) : ViewModel() {

    private val appContext = context.applicationContext
    private val repository = DatabaseRepository.getInstance(appContext)
    private val rostros by lazy { FaceEngine.getInstance(appContext) }

    val trabajadores: StateFlow<List<TrabajadorEntity>> = repository.trabajadores
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val conocidos: StateFlow<List<TrabajadorConocido>> = repository.trabajadoresConocidos
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    data class Captura(
        val muestras: Int = 0,
        val aviso: String = "Mire a la cámara",
        val completa: Boolean = false,
        /** Trabajador ya registrado con un rostro parecido. */
        val parecidoA: String? = null
    )

    private val _captura = MutableStateFlow(Captura())
    val captura: StateFlow<Captura> = _captura.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val muestras = mutableListOf<FloatArray>()
    private var ultimaMuestra = 0L

    fun reiniciarCaptura() {
        synchronized(muestras) {
            muestras.clear()
            _captura.value = Captura()
        }
        _error.value = null
    }

    /** Se llama desde el hilo de análisis de la cámara. */
    fun procesarFotograma(bitmap: Bitmap) {
        if (_captura.value.completa) return
        val detectados = rostros.detectar(bitmap, umbral = 0.8f)
        val aviso = when {
            detectados.isEmpty() -> "No se ve ningún rostro"
            detectados.size > 1 -> "Debe aparecer una sola persona"
            detectados[0].box.width < bitmap.width * 0.18f -> "Acérquese a la cámara"
            else -> null
        }
        if (aviso != null) {
            synchronized(muestras) { _captura.value = _captura.value.copy(aviso = aviso) }
            return
        }
        val ahora = SystemClock.elapsedRealtime()
        if (ahora - ultimaMuestra < INTERVALO_MS) return
        ultimaMuestra = ahora
        val descriptor = rostros.describir(bitmap, detectados[0])

        synchronized(muestras) {
            if (muestras.size >= MUESTRAS) return
            if (muestras.isNotEmpty() && similitud(muestras[0], descriptor) < UMBRAL_ROSTRO) {
                // Cambió la persona o la primera muestra salió mal: se empieza de nuevo
                muestras.clear()
            }
            muestras += descriptor
            val completa = muestras.size >= MUESTRAS
            _captura.value = Captura(
                muestras = muestras.size,
                aviso = if (completa) "Rostro capturado" else "Gire un poco la cabeza",
                completa = completa,
                parecidoA = buscarTrabajador(descriptor, conocidos.value)?.first?.nombre
            )
        }
    }

    fun guardar(nombre: String, codigo: String, cargo: String, alTerminar: () -> Unit) {
        val descriptores = synchronized(muestras) { muestras.toList() }
        if (descriptores.size < MUESTRAS) return
        viewModelScope.launch {
            if (repository.existeCodigo(codigo.trim())) {
                _error.value = "Ya existe un trabajador con ese código"
                return@launch
            }
            repository.registrarTrabajador(
                TrabajadorEntity(
                    nombre = nombre.trim(),
                    codigo = codigo.trim(),
                    cargo = cargo.trim(),
                    fechaRegistro = Fechas.fechaHora(Date())
                ),
                descriptores
            )
            alTerminar()
        }
    }

    fun eliminar(id: Int) {
        viewModelScope.launch { repository.eliminarTrabajador(id) }
    }

    companion object {
        const val MUESTRAS = 5
        private const val INTERVALO_MS = 500L
    }
}
