package com.tuapp.ssoma.reporting

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.util.Log
import android.widget.Toast
import androidx.core.content.FileProvider
import com.tuapp.ssoma.Fechas
import com.tuapp.ssoma.database.DatabaseRepository
import com.tuapp.ssoma.database.EstadoIncidencia
import com.tuapp.ssoma.odometry.PuntoMapa
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.Date

/** Genera los PDF a partir de la base de datos y los guarda en la carpeta privada `reportes`. */
class ReportManager(context: Context) {
    private val appContext = context.applicationContext
    private val repository = DatabaseRepository.getInstance(appContext)
    private val generador = PdfReportGenerator()

    /** Crea (o rehace) el PDF de una ronda finalizada. Devuelve null si falla. */
    suspend fun generar(rondaId: Int): File? = withContext(Dispatchers.IO) {
        val ronda = repository.getRonda(rondaId) ?: return@withContext null
        val archivo = File(appContext.filesDir, "reportes/reporte_ronda_$rondaId.pdf")
        try {
            generador.generar(
                ronda,
                repository.getInfraccionesDeRonda(rondaId)
                    .filter { it.estado != EstadoIncidencia.DESCARTADA },
                repository.getPersonasDeRonda(rondaId),
                repository.getRecorrido(rondaId).map { PuntoMapa(it.x, it.z) },
                archivo
            )
            repository.guardarReporte(rondaId, archivo.path)
            archivo
        } catch (e: IOException) {
            Log.e(TAG, "No se pudo generar el reporte de la ronda $rondaId", e)
            null
        }
    }

    /** Devuelve el PDF ya guardado o lo genera si no existe. */
    suspend fun obtener(rondaId: Int): File? {
        val guardado = repository.getRonda(rondaId)?.reportePath.orEmpty()
        return File(guardado).takeIf { guardado.isNotEmpty() && it.exists() } ?: generar(rondaId)
    }

    /**
     * Cierra las rondas que quedaron abiertas porque la app se cerró sin finalizarlas y genera
     * sus reportes. Las que no registraron nada se cierran sin PDF.
     */
    suspend fun recuperarRondasAbiertas() {
        for (ronda in repository.getRondasAbiertas()) {
            val personas = repository.getPersonasDeRonda(ronda.id)
            // En los videos primeraVez es la posición en el video, no una fecha
            val fin = listOfNotNull(
                repository.ultimaInfraccion(ronda.id),
                personas.map { it.primeraVez }.filter { Fechas.leer(it) != null }.maxOrNull()
            ).maxOrNull()
            val inicio = Fechas.leer(ronda.fechaInicio)
            val fechaFin = fin?.let { Fechas.leer(it) }
            val duracion = if (inicio != null && fechaFin != null) {
                (fechaFin.time - inicio.time) / 1000f
            } else {
                0f
            }
            repository.finalizarRonda(
                ronda.id,
                fin ?: ronda.fechaInicio.ifEmpty { Fechas.fechaHora(Date()) },
                duracion
            )
            if (fin != null || personas.isNotEmpty()) generar(ronda.id)
        }
    }

    companion object {
        private const val TAG = "ReportManager"

        private fun uri(context: Context, archivo: File) =
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", archivo)

        private fun tipo(archivo: File) =
            if (archivo.extension == "mp4") "video/mp4" else "application/pdf"

        /** Abre un PDF o un video con otra app. */
        fun abrir(context: Context, archivo: File) {
            val intent = Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri(context, archivo), tipo(archivo))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            try {
                context.startActivity(intent)
            } catch (e: ActivityNotFoundException) {
                Toast.makeText(context, "No hay una app para abrir este archivo", Toast.LENGTH_LONG).show()
            }
        }

        fun compartir(context: Context, archivo: File) {
            val uri = uri(context, archivo)
            val intent = Intent(Intent.ACTION_SEND)
                .setType(tipo(archivo))
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            intent.clipData = ClipData.newRawUri("", uri)
            context.startActivity(Intent.createChooser(intent, "Compartir"))
        }
    }
}
