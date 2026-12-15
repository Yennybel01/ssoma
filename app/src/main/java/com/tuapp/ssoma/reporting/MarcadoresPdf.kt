package com.tuapp.ssoma.reporting

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import com.tuapp.ssoma.database.MarcadorEntity
import com.tuapp.ssoma.odometry.VisualOdometry
import org.opencv.android.OpenCVLoader
import org.opencv.core.Mat
import org.opencv.objdetect.Objdetect
import java.io.File
import java.io.IOException

/** Hojas A4 con los marcadores ArUco en tamaño real, para imprimir y pegar en la pared. */
object MarcadoresPdf {

    @Throws(IOException::class)
    fun generar(context: Context, marcadores: List<MarcadorEntity>): File {
        if (!OpenCVLoader.initLocal()) throw IOException("OpenCV no está disponible")
        val diccionario = Objdetect.getPredefinedDictionary(Objdetect.DICT_4X4_50)
        // 1 punto = 1/72 de pulgada
        val lado = (VisualOdometry.LADO_MARCADOR_M / 0.0254 * 72).toFloat()
        val titulo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 22f
            textAlign = Paint.Align.CENTER
        }
        val nota = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 11f
            color = Color.DKGRAY
            textAlign = Paint.Align.CENTER
        }
        val documento = PdfDocument()
        try {
            marcadores.forEachIndexed { i, marcador ->
                val pagina = documento.startPage(PdfDocument.PageInfo.Builder(595, 842, i + 1).create())
                val izquierda = (595 - lado) / 2
                val arriba = 150f
                pagina.canvas.drawText(marcador.nombre, 297.5f, 90f, titulo)
                // Sin filtro: los bordes de los cuadros deben quedar nítidos
                pagina.canvas.drawBitmap(
                    dibujar(diccionario, marcador.id), null,
                    RectF(izquierda, arriba, izquierda + lado, arriba + lado), Paint()
                )
                val base = arriba + lado + 50f
                pagina.canvas.drawText("Marcador ${marcador.id} - Inspector SSOMA", 297.5f, base, nota)
                pagina.canvas.drawText(
                    "Imprimir al 100 %, sin ajustar a la página. El cuadrado negro debe medir 15 cm.",
                    297.5f, base + 18f, nota
                )
                pagina.canvas.drawText(
                    "Pegar derecho, en una pared vertical y a la altura del pecho. No mover.",
                    297.5f, base + 36f, nota
                )
                documento.finishPage(pagina)
            }
            val archivo = File(context.filesDir, "reportes/marcadores_aruco.pdf")
            archivo.parentFile?.mkdirs()
            archivo.outputStream().use { documento.writeTo(it) }
            return archivo
        } finally {
            documento.close()
        }
    }

    private fun dibujar(diccionario: org.opencv.objdetect.Dictionary, id: Int): Bitmap {
        val n = 300
        val imagen = Mat()
        Objdetect.generateImageMarker(diccionario, id, n, imagen, 1)
        val grises = ByteArray(n * n)
        imagen.get(0, 0, grises)
        imagen.release()
        val colores = IntArray(n * n) { if (grises[it].toInt() == 0) Color.BLACK else Color.WHITE }
        return Bitmap.createBitmap(colores, n, n, Bitmap.Config.ARGB_8888)
    }
}
