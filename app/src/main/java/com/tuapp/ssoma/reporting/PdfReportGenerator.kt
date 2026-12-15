package com.tuapp.ssoma.reporting

import android.content.Context
import android.graphics.pdf.PdfDocument
import android.os.Environment
import androidx.core.content.ContextCompat
import com.tuapp.ssoma.database.InfractionEntity
import com.tuapp.ssoma.database.RondaEntity
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class PdfReportGenerator(private val context: Context) {

    fun generarReportePDF(ronda: RondaEntity, infracciones: List<InfractionEntity>): File? {
        return try {
            val pdfDocument = PdfDocument()
            val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create()
            val page = pdfDocument.startPage(pageInfo)
            val canvas = page.canvas

            // Título
            val paintTitle = android.graphics.Paint()
            paintTitle.textSize = 24f
            paintTitle.isAntiAlias = true
            paintTitle.color = android.graphics.Color.parseColor("#6650a4")
            canvas.drawText("REPORTE DE RONDA SSOMA", 50f, 60f, paintTitle)

            // Información de la ronda
            val paintInfo = android.graphics.Paint()
            paintInfo.textSize = 14f
            paintInfo.isAntiAlias = true
            paintInfo.color = android.graphics.Color.BLACK

            val fechaHora = SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.getDefault())
                .format(Date(ronda.fechaInicio.toLongOrNull() ?: System.currentTimeMillis()))

            canvas.drawText("Fecha: $fechaHora", 50f, 100f, paintInfo)
            canvas.drawText("Fuente: ${ronda.fuente}", 50f, 120f, paintInfo)
            canvas.drawText("Duración: ${ronda.duracionSeg.toInt()} segundos", 50f, 140f, paintInfo)
            canvas.drawText("Total infracciones: ${ronda.totalInfracciones}", 50f, 160f, paintInfo)

            // Tabla de infracciones
            var yPos = 200f
            canvas.drawText("INFRACCIONES DETECTADAS:", 50f, yPos, paintInfo)
            yPos += 30f

            val paintHeader = android.graphics.Paint()
            paintHeader.textSize = 12f
            paintHeader.isAntiAlias = true
            paintHeader.color = android.graphics.Color.parseColor("#6650a4")
            paintHeader.isFakeBoldText = true

            canvas.drawText("ID Persona", 50f, yPos, paintHeader)
            canvas.drawText("Tipo", 150f, yPos, paintHeader)
            canvas.drawText("Regla", 250f, yPos, paintHeader)
            canvas.drawText("Hora", 350f, yPos, paintHeader)
            yPos += 20f

            val paintRow = android.graphics.Paint()
            paintRow.textSize = 12f
            paintRow.isAntiAlias = true
            paintRow.color = android.graphics.Color.BLACK

            for (inf in infracciones) {
                canvas.drawText("${inf.trackId}", 50f, yPos, paintRow)
                canvas.drawText("${inf.tipo}", 150f, yPos, paintRow)
                canvas.drawText("${inf.regla}", 250f, yPos, paintRow)
                canvas.drawText("${inf.hora}", 350f, yPos, paintRow)
                yPos += 25f
                if (yPos > 800f) break
            }

            pdfDocument.finishPage(page)

            // Guardar archivo
            val outputDir = File(context.externalMediaDirs.firstOrNull() ?: context.cacheDir, "ssoma_reportes")
            outputDir.mkdirs()

            val fileName = "reporte_ronda_${ronda.id}_${System.currentTimeMillis()}.pdf"
            val pdfFile = File(outputDir, fileName)

            pdfDocument.writeTo(FileOutputStream(pdfFile))
            pdfDocument.close()

            pdfFile
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }
}