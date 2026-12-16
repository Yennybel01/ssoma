package com.tuapp.ssoma.camera

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.util.Log

/** Entrega fotogramas de un video guardado, ya girados como se ven al reproducirlo. */
class VideoReader private constructor(
    private val retriever: MediaMetadataRetriever,
    val nombre: String,
    val duracionMs: Long,
    private val ladoMayor: Int
) {
    /** Fotograma más cercano a [ms], o null si no se pudo decodificar. */
    fun fotograma(ms: Long): Bitmap? = try {
        decodificar(ms)
    } catch (e: RuntimeException) {
        Log.w(TAG, "No se pudo leer el fotograma en $ms ms", e)
        null
    }

    private fun decodificar(ms: Long): Bitmap? {
        val us = ms * 1000
        val opcion = MediaMetadataRetriever.OPTION_CLOSEST
        if (ladoMayor <= LADO_MAXIMO) return retriever.getFrameAtTime(us, opcion)
        // Con ambos límites iguales conserva la proporción, sea vertical u horizontal
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            return retriever.getScaledFrameAtTime(us, opcion, LADO_MAXIMO, LADO_MAXIMO)
        }
        val completo = retriever.getFrameAtTime(us, opcion) ?: return null
        val escala = LADO_MAXIMO.toFloat() / maxOf(completo.width, completo.height)
        return Bitmap.createScaledBitmap(
            completo,
            (completo.width * escala).toInt().coerceAtLeast(1),
            (completo.height * escala).toInt().coerceAtLeast(1),
            true
        )
    }

    fun cerrar() = retriever.release()

    companion object {
        private const val TAG = "VideoReader"

        /** El mismo tamaño con el que se analiza la cámara. */
        private const val LADO_MAXIMO = 1280

        /** Devuelve null si el archivo no se puede leer como video. */
        fun abrir(context: Context, uri: Uri): VideoReader? {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                fun numero(clave: Int) = retriever.extractMetadata(clave)?.toLongOrNull() ?: 0L
                val duracion = numero(MediaMetadataRetriever.METADATA_KEY_DURATION)
                val ancho = numero(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                val alto = numero(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                if (duracion > 0 && ancho > 0 && alto > 0) {
                    return VideoReader(
                        retriever, nombreDe(context, uri), duracion, maxOf(ancho, alto).toInt()
                    )
                }
            } catch (e: RuntimeException) {
                // setDataSource lanza distintas excepciones según el formato y el fabricante
                Log.e(TAG, "No se pudo abrir el video", e)
            }
            retriever.release()
            return null
        }

        private fun nombreDe(context: Context, uri: Uri): String {
            val columnas = arrayOf(OpenableColumns.DISPLAY_NAME)
            val nombre = context.contentResolver.query(uri, columnas, null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
            return nombre ?: "sin nombre"
        }
    }
}
