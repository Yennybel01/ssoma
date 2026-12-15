package com.tuapp.ssoma

import java.text.ParseException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Formatos de fecha usados en la base de datos y los reportes. */
object Fechas {
    private const val FECHA_HORA = "yyyy-MM-dd HH:mm:ss"

    // SimpleDateFormat no es seguro entre hilos: se crea uno por llamada
    fun fechaHora(fecha: Date): String = SimpleDateFormat(FECHA_HORA, Locale.US).format(fecha)

    fun hora(fecha: Date): String = SimpleDateFormat("HH:mm:ss", Locale.US).format(fecha)

    fun leer(texto: String): Date? = try {
        SimpleDateFormat(FECHA_HORA, Locale.US).parse(texto)
    } catch (e: ParseException) {
        null
    }

    fun duracion(segundos: Int): String =
        String.format(Locale.US, "%02d:%02d:%02d", segundos / 3600, segundos / 60 % 60, segundos % 60)
}
