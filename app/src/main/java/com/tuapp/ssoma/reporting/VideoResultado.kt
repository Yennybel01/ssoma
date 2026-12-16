package com.tuapp.ssoma.reporting

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.util.Log
import androidx.compose.ui.graphics.toArgb
import com.tuapp.ssoma.detection.Detection
import com.tuapp.ssoma.detection.PersonInfo
import com.tuapp.ssoma.ui.etiquetaEpp
import com.tuapp.ssoma.ui.etiquetaPersona
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer

/**
 * Escribe un MP4 (H.264, sin audio) con los fotogramas analizados y las cajas dibujadas.
 * Un fallo aquí no detiene el análisis: [cerrar] devuelve false y no queda ningún archivo.
 *
 * No es segura entre hilos: quien la usa debe evitar llamadas simultáneas.
 */
class VideoResultado private constructor(
    private val destino: File,
    private val temporal: File,
    private val codec: MediaCodec,
    private val muxer: MediaMuxer,
    private val ancho: Int,
    private val alto: Int
) {
    private val lienzo = Bitmap.createBitmap(ancho, alto, Bitmap.Config.ARGB_8888)
    private val canvas = Canvas(lienzo)
    private val pixeles = IntArray(ancho * alto)
    private val info = MediaCodec.BufferInfo()
    private var pista = -1
    private var ultimoUs = -1L
    private var falla = false

    // Grosor y letra proporcionales, para que se lean igual en cualquier resolución
    private val unidad = maxOf(ancho, alto) / 100f
    private val suave = Paint(Paint.FILTER_BITMAP_FLAG)
    private val borde = Paint().apply {
        style = Paint.Style.STROKE
        strokeWidth = unidad * 0.35f
    }
    private val fondo = Paint()
    private val letra = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = unidad * 1.9f
        isFakeBoldText = true
    }

    /** [ms]: momento dentro del video. [hora]: texto que se muestra en la esquina. */
    fun agregar(
        fotograma: Bitmap,
        personas: List<PersonInfo>,
        epp: List<Detection>,
        ms: Long,
        hora: String
    ) {
        if (falla) return
        try {
            dibujar(fotograma, personas, epp, hora)
            lienzo.getPixels(pixeles, 0, ancho, 0, 0, ancho, alto)
            // El MP4 exige tiempos siempre crecientes
            ultimoUs = maxOf(ms * 1000, ultimoUs + 1000)
            enviar(ultimoUs)
            vaciar(hastaElFinal = false)
        } catch (e: RuntimeException) {
            Log.e(TAG, "No se pudo agregar el fotograma de $ms ms", e)
            falla = true
        }
    }

    /** Termina el archivo y libera el codificador. Devuelve false si el video no se pudo crear. */
    fun cerrar(): Boolean {
        if (!falla) {
            try {
                codec.queueInputBuffer(
                    esperarEntrada(), 0, 0, ultimoUs + 1000, MediaCodec.BUFFER_FLAG_END_OF_STREAM
                )
                vaciar(hastaElFinal = true)
                muxer.stop()
            } catch (e: RuntimeException) {
                Log.e(TAG, "No se pudo terminar el video", e)
                falla = true
            }
        }
        liberar(codec, muxer)
        lienzo.recycle()
        if (!falla) {
            destino.delete()
            falla = !temporal.renameTo(destino)
        }
        if (falla) temporal.delete()
        return !falla
    }

    private fun dibujar(fotograma: Bitmap, personas: List<PersonInfo>, epp: List<Detection>, hora: String) {
        canvas.drawBitmap(fotograma, null, RectF(0f, 0f, ancho.toFloat(), alto.toFloat()), suave)
        val ex = ancho.toFloat() / fotograma.width
        val ey = alto.toFloat() / fotograma.height
        for (objeto in epp) {
            val b = objeto.boundingBox
            val (texto, color) = etiquetaEpp(objeto)
            borde.color = color.toArgb()
            canvas.drawRect(b.left * ex, b.top * ey, b.right * ex, b.bottom * ey, borde)
            // Debajo de la caja, para no tapar el nombre de la persona
            rotulo(texto, b.left * ex, b.bottom * ey, color.toArgb())
        }
        for (persona in personas) {
            val b = persona.boundingBox
            val (texto, color) = etiquetaPersona(persona)
            borde.color = color.toArgb()
            canvas.drawRect(b.left * ex, b.top * ey, b.right * ex, b.bottom * ey, borde)
            rotulo(texto, b.left * ex, b.top * ey - ALTO_ROTULO * unidad, color.toArgb())
        }
        rotulo(hora, unidad, unidad, Color.rgb(20, 33, 61))
    }

    /** Texto con fondo, sin salirse de la imagen. */
    private fun rotulo(texto: String, x: Float, y: Float, color: Int) {
        val w = letra.measureText(texto) + unidad
        val h = ALTO_ROTULO * unidad
        val izq = x.coerceIn(0f, maxOf(0f, ancho - w))
        val sup = y.coerceIn(0f, alto - h)
        fondo.color = color
        canvas.drawRect(izq, sup, izq + w, sup + h, fondo)
        canvas.drawText(texto, izq + unidad / 2, sup + h * 0.74f, letra)
    }

    private fun enviar(us: Long) {
        val i = esperarEntrada()
        // Se lee antes de pedir la imagen, porque pedirla invalida el buffer
        val bytes = codec.getInputBuffer(i)?.capacity() ?: 0
        val imagen = checkNotNull(codec.getInputImage(i)) { "El codificador no acepta imágenes" }
        val (y, u, v) = imagen.planes.map { Plano(it.buffer, it.rowStride, it.pixelStride) }
        copiarYuv(pixeles, ancho, alto, y, u, v)
        codec.queueInputBuffer(i, 0, bytes, us, 0)
    }

    private fun esperarEntrada(): Int {
        repeat(INTENTOS) {
            val i = codec.dequeueInputBuffer(ESPERA_US)
            if (i >= 0) return i
            // Sin retirar la salida, el codificador no libera entradas
            vaciar(hastaElFinal = false)
        }
        error("El codificador no responde")
    }

    private fun vaciar(hastaElFinal: Boolean) {
        var intentos = 0
        while (true) {
            val i = codec.dequeueOutputBuffer(info, if (hastaElFinal) ESPERA_US else 0)
            if (i == MediaCodec.INFO_TRY_AGAIN_LATER) {
                if (!hastaElFinal) return
                check(++intentos < INTENTOS) { "El codificador no terminó" }
            } else if (i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                pista = muxer.addTrack(codec.outputFormat)
                muxer.start()
            } else if (i >= 0) {
                val datos = codec.getOutputBuffer(i)
                // La configuración ya va en el formato de la pista
                val esConfiguracion = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                if (datos != null && info.size > 0 && !esConfiguracion) {
                    datos.position(info.offset)
                    datos.limit(info.offset + info.size)
                    muxer.writeSampleData(pista, datos, info)
                }
                codec.releaseOutputBuffer(i, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
            }
        }
    }

    companion object {
        private const val TAG = "VideoResultado"
        private const val ESPERA_US = 10_000L
        private const val INTENTOS = 500
        private const val ALTO_ROTULO = 2.7f

        fun archivo(context: Context, ronda: Int) =
            File(context.filesDir, "videos/video_ronda_$ronda.mp4")

        /** Restos de videos que se cortaron al cerrarse la app. Llamar antes de crear otro. */
        fun borrarIncompletos(context: Context) {
            File(context.filesDir, "videos").listFiles { f -> f.extension == "tmp" }?.forEach { it.delete() }
        }

        /** Prepara el video de [ronda]; null si el celular no puede codificarlo. */
        fun crear(context: Context, ronda: Int, anchoVideo: Int, altoVideo: Int, fps: Int): VideoResultado? {
            val destino = archivo(context, ronda)
            destino.parentFile?.mkdirs()
            val temporal = File(destino.path + ".tmp")

            // Algunos codificadores solo aceptan múltiplos de 16
            val ancho = (anchoVideo / 16 * 16).coerceAtLeast(16)
            val alto = (altoVideo / 16 * 16).coerceAtLeast(16)
            var codec: MediaCodec? = null
            var muxer: MediaMuxer? = null
            try {
                val formato = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, ancho, alto).apply {
                    setInteger(
                        MediaFormat.KEY_COLOR_FORMAT,
                        MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible
                    )
                    setInteger(MediaFormat.KEY_BIT_RATE, maxOf(ancho * alto * 3, 500_000))
                    setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                    setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
                    // Los mismos que usa copiarYuv
                    setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT601_NTSC)
                    setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED)
                    setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
                }
                val c = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
                codec = c
                c.configure(formato, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                c.start()
                val m = MediaMuxer(temporal.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                muxer = m
                return VideoResultado(destino, temporal, c, m, ancho, alto)
            } catch (e: IOException) {
                Log.e(TAG, "No se pudo crear el video", e)
            } catch (e: RuntimeException) {
                Log.e(TAG, "El celular no puede codificar el video", e)
            }
            liberar(codec, muxer)
            temporal.delete()
            return null
        }

        private fun liberar(codec: MediaCodec?, muxer: MediaMuxer?) {
            // release() falla si hubo un error antes; el archivo se descarta igual
            runCatching { codec?.release() }
            runCatching { muxer?.release() }
        }
    }
}

/** Plano de una imagen YUV: los valores pueden ir separados por [paso] bytes. */
internal class Plano(val buffer: ByteBuffer, val fila: Int, val paso: Int)

/** Convierte píxeles ARGB a YUV 4:2:0 (BT.601, rango limitado). [ancho] y [alto] deben ser pares. */
internal fun copiarYuv(pixeles: IntArray, ancho: Int, alto: Int, y: Plano, u: Plano, v: Plano) {
    for (f in 0 until alto) {
        for (c in 0 until ancho) {
            val p = pixeles[f * ancho + c]
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            y.buffer.put(f * y.fila + c * y.paso, (((66 * r + 129 * g + 25 * b + 128) shr 8) + 16).toByte())
            if (f % 2 == 0 && c % 2 == 0) {
                val cu = ((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128
                val cv = ((112 * r - 94 * g - 18 * b + 128) shr 8) + 128
                u.buffer.put(f / 2 * u.fila + c / 2 * u.paso, cu.toByte())
                v.buffer.put(f / 2 * v.fila + c / 2 * v.paso, cv.toByte())
            }
        }
    }
}
