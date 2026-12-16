package com.tuapp.ssoma

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Datos del supervisor que se repiten en cada ronda. */
class Preferencias private constructor(context: Context) {

    data class Datos(val supervisor: String = "", val lugar: String = "")

    private val archivo = context.getSharedPreferences("ssoma", Context.MODE_PRIVATE)

    private val _datos = MutableStateFlow(
        Datos(
            supervisor = archivo.getString("supervisor", "").orEmpty(),
            lugar = archivo.getString("lugar", "").orEmpty()
        )
    )
    val datos: StateFlow<Datos> = _datos.asStateFlow()

    fun guardar(supervisor: String, lugar: String) {
        val nuevos = Datos(supervisor.trim(), lugar.trim())
        archivo.edit()
            .putString("supervisor", nuevos.supervisor)
            .putString("lugar", nuevos.lugar)
            .apply()
        _datos.value = nuevos
    }

    companion object {
        @Volatile private var instance: Preferencias? = null

        fun getInstance(context: Context): Preferencias =
            instance ?: synchronized(this) {
                instance ?: Preferencias(context.applicationContext).also { instance = it }
            }
    }
}
