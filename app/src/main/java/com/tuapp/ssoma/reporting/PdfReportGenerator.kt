package com.tuapp.ssoma.reporting

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.text.TextPaint
import android.text.TextUtils
import com.tuapp.ssoma.Fechas
import com.tuapp.ssoma.database.EstadoIncidencia
import com.tuapp.ssoma.database.InfractionEntity
import com.tuapp.ssoma.database.PersonaEntity
import com.tuapp.ssoma.database.RondaEntity
import com.tuapp.ssoma.database.esVideo
import com.tuapp.ssoma.detection.ComplianceEvaluator
import com.tuapp.ssoma.odometry.Encuadre
import com.tuapp.ssoma.odometry.PuntoMapa
import java.io.File
import java.io.IOException
import java.util.Date
import java.util.Locale

/** Reporte A4 de una ronda. Agrega páginas según haga falta. */
class PdfReportGenerator {

    @Throws(IOException::class)
    fun generar(
        ronda: RondaEntity,
        infracciones: List<InfractionEntity>,
        personas: List<PersonaEntity>,
        recorrido: List<PuntoMapa>,
        destino: File
    ) {
        val documento = PdfDocument()
        try {
            Escritor(documento).apply {
                portada(ronda, infracciones, personas)
                tablaInfracciones(infracciones, personas.associateBy { it.numero })
                tablaPersonas(personas, infracciones)
                mapa(recorrido, infracciones)
                firmas()
                terminar()
            }
            destino.parentFile?.mkdirs()
            // Se escribe aparte y se renombra: nunca queda un PDF a medias con el nombre final
            val temporal = File(destino.path + ".tmp")
            temporal.outputStream().use { documento.writeTo(it) }
            destino.delete()
            if (!temporal.renameTo(destino)) throw IOException("No se pudo guardar ${destino.name}")
        } finally {
            documento.close()
        }
    }

    private class Escritor(private val documento: PdfDocument) {
        private var numeroPagina = 0
        private lateinit var pagina: PdfDocument.Page
        private lateinit var canvas: Canvas
        private var y = 0f
        private val generado = Fechas.fechaHora(Date())

        private val titulo = texto(20f, Color.WHITE, negrita = true)
        private val seccion = texto(13f, AZUL, negrita = true)
        private val normal = texto(10f, Color.BLACK)
        private val fuerte = texto(10f, Color.BLACK, negrita = true)
        private val cabecera = texto(9f, Color.WHITE, negrita = true)
        private val pie = texto(8f, Color.GRAY)
        private val relleno = Paint().apply {
            style = Paint.Style.FILL
            color = AZUL
        }
        private val linea = Paint().apply {
            color = Color.LTGRAY
            strokeWidth = 0.7f
        }
        private val camino = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(47, 111, 224)
            strokeWidth = 2.5f
            strokeCap = Paint.Cap.ROUND
        }
        private val foto = Paint(Paint.FILTER_BITMAP_FLAG)

        init {
            nuevaPagina()
        }

        private fun texto(tam: Float, colorTexto: Int, negrita: Boolean = false) =
            TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = tam
                color = colorTexto
                isFakeBoldText = negrita
            }

        private fun nuevaPagina() {
            numeroPagina++
            pagina = documento.startPage(
                PdfDocument.PageInfo.Builder(ANCHO, ALTO, numeroPagina).create()
            )
            canvas = pagina.canvas
            y = MARGEN
        }

        private fun cerrarPagina() {
            canvas.drawText("Inspector SSOMA - generado el $generado", MARGEN, ALTO - 24f, pie)
            val num = "Página $numeroPagina"
            canvas.drawText(num, DERECHA - pie.measureText(num), ALTO - 24f, pie)
            documento.finishPage(pagina)
        }

        fun terminar() = cerrarPagina()

        /** Salta de página si no quedan [alto] puntos. Devuelve true si saltó. */
        private fun asegurar(alto: Float): Boolean {
            if (y + alto <= ALTO - 45f) return false
            cerrarPagina()
            nuevaPagina()
            return true
        }

        private fun escribir(t: String, x: Float, base: Float, paint: TextPaint, ancho: Float) {
            val corto = TextUtils.ellipsize(t, paint, ancho, TextUtils.TruncateAt.END)
            canvas.drawText(corto.toString(), x, base, paint)
        }

        fun portada(
            ronda: RondaEntity,
            infracciones: List<InfractionEntity>,
            personas: List<PersonaEntity>
        ) {
            canvas.drawRect(0f, 0f, ANCHO.toFloat(), 70f, relleno)
            canvas.drawText("Reporte de ronda SSOMA N.º ${ronda.id}", MARGEN, 44f, titulo)
            y = 95f

            val conInfraccion = infracciones.map { it.personaId }.filter { it > 0 }.distinct().size
            val datos = listOf(
                "Inicio" to ronda.fechaInicio,
                "Fin" to ronda.fechaFin,
                "Fuente" to ronda.fuente.ifEmpty { "-" },
                (if (ronda.esVideo) "Video analizado" else "Duración") to Fechas.duracion(ronda.duracionSeg.toInt()),
                "Lugar" to ronda.lugar.ifEmpty { "-" },
                "Supervisor" to ronda.supervisor.ifEmpty { "-" },
                "Recorrido estimado" to
                    if (ronda.esVideo) "-" else String.format(Locale.US, "%.0f m", ronda.distanciaM),
                "Personas observadas" to "${personas.size}",
                "Identificadas por rostro" to "${personas.count { it.nombre.isNotEmpty() }}",
                "Personas con infracción" to "$conInfraccion",
                "Total de infracciones" to "${infracciones.size}",
                "Sin casco" to "${infracciones.count { it.tipo == "sin casco" }}",
                "Sin chaleco" to "${infracciones.count { it.tipo == "sin chaleco" }}",
                "Pendientes de revisión" to "${infracciones.count { it.estado == EstadoIncidencia.PENDIENTE }}"
            )
            datos.chunked(2).forEach { fila ->
                fila.forEachIndexed { i, (nombre, valor) ->
                    val x = MARGEN + i * 260f
                    canvas.drawText("$nombre:", x, y, fuerte)
                    escribir(valor, x + 135f, y, normal, 115f)
                }
                y += 17f
            }
            y += 10f
        }

        private fun encabezado(columnas: List<Pair<String, Float>>) {
            canvas.drawRect(MARGEN, y, DERECHA, y + 18f, relleno)
            columnas.forEach { (t, x) -> canvas.drawText(t, x, y + 12.5f, cabecera) }
            y += 18f
        }

        fun tablaInfracciones(infracciones: List<InfractionEntity>, personas: Map<Int, PersonaEntity>) {
            asegurar(120f)
            canvas.drawText("Infracciones detectadas", MARGEN, y + 10f, seccion)
            y += 20f
            if (infracciones.isEmpty()) {
                canvas.drawText("No se detectaron infracciones en esta ronda.", MARGEN, y + 10f, normal)
                y += 30f
                return
            }
            val columnas = listOf(
                "Evidencia" to 44f, "Persona" to 110f, "Infracción" to 270f,
                "Ubicación y criterio" to 350f, "Hora" to 490f
            )
            encabezado(columnas)
            val alto = 74f
            for (inf in infracciones) {
                if (asegurar(alto)) encabezado(columnas)
                dibujarEvidencia(inf.evidencia, RectF(44f, y + 4f, 100f, y + alto - 4f))
                val persona = personas[inf.personaId]
                val medio = y + alto / 2
                if (persona != null && persona.nombre.isNotEmpty()) {
                    escribir(persona.nombre, 110f, medio - 3f, fuerte, 152f)
                    escribir("Código ${persona.codigo} - Persona ${persona.numero}", 110f, medio + 10f, pie, 152f)
                } else {
                    val id = if (inf.personaId > 0) "Persona ${inf.personaId}" else "ID ${inf.trackId}"
                    escribir(id, 110f, medio - 3f, fuerte, 152f)
                    escribir("No identificada", 110f, medio + 10f, pie, 152f)
                }
                escribir(inf.tipo.replaceFirstChar { it.uppercase() }, 270f, medio + 3f, normal, 75f)
                escribir(inf.ubicacion.ifEmpty { "Sin ubicación" }, 350f, medio - 3f, normal, 135f)
                escribir(describirRegla(inf.regla), 350f, medio + 10f, pie, 135f)
                canvas.drawText(inf.hora, 490f, medio - 3f, normal)
                canvas.drawText(
                    if (inf.estado == EstadoIncidencia.REVISADA) "Revisada" else "Pendiente",
                    490f, medio + 10f, pie
                )
                y += alto
                canvas.drawLine(MARGEN, y, DERECHA, y, linea)
            }
            y += 24f
        }

        private fun dibujarEvidencia(ruta: String, marco: RectF) {
            val bitmap: Bitmap? = if (ruta.isEmpty()) null else BitmapFactory.decodeFile(ruta)
            if (bitmap == null) {
                canvas.drawText("Sin imagen", marco.left, marco.centerY(), pie)
                return
            }
            val escala = minOf(marco.width() / bitmap.width, marco.height() / bitmap.height)
            val w = bitmap.width * escala
            val h = bitmap.height * escala
            val izq = marco.centerX() - w / 2
            val sup = marco.centerY() - h / 2
            canvas.drawBitmap(bitmap, null, RectF(izq, sup, izq + w, sup + h), foto)
            // Sin recycle(): el PDF puede seguir usando el bitmap hasta writeTo()
        }

        fun tablaPersonas(personas: List<PersonaEntity>, infracciones: List<InfractionEntity>) {
            if (personas.isEmpty()) return
            asegurar(80f)
            canvas.drawText("Personas observadas", MARGEN, y + 10f, seccion)
            y += 20f
            val columnas = listOf(
                "N.º" to 44f, "Nombre" to 80f, "Código" to 250f,
                "Primera vez" to 330f, "Infracciones" to 440f
            )
            encabezado(columnas)
            val porPersona = infracciones.groupBy { it.personaId }
            for (p in personas) {
                if (asegurar(18f)) encabezado(columnas)
                val base = y + 12.5f
                val tipos = porPersona[p.numero].orEmpty().map { it.tipo }.distinct()
                canvas.drawText("${p.numero}", 44f, base, normal)
                escribir(p.nombre.ifEmpty { "No identificada" }, 80f, base, normal, 165f)
                escribir(p.codigo.ifEmpty { "-" }, 250f, base, normal, 75f)
                escribir(p.primeraVez.substringAfter(' '), 330f, base, normal, 105f)
                escribir(tipos.joinToString(", ").ifEmpty { "Ninguna" }, 440f, base, normal, 113f)
                y += 18f
                canvas.drawLine(MARGEN, y, DERECHA, y, linea)
            }
            y += 24f
        }

        fun mapa(recorrido: List<PuntoMapa>, infracciones: List<InfractionEntity>) {
            if (recorrido.size < 2) return
            val ancho = DERECHA - MARGEN
            val alto = 260f
            asegurar(alto + 50f)
            canvas.drawText("Recorrido estimado", MARGEN, y + 10f, seccion)
            y += 20f
            val e = Encuadre(recorrido, ancho, alto, 24f)

            canvas.save()
            canvas.translate(MARGEN, y)
            canvas.clipRect(0f, 0f, ancho, alto)
            val metros = e.pasoCuadricula(30f)
            val paso = metros * e.escala
            var g = 0f
            while (g <= ancho) {
                canvas.drawLine(g, 0f, g, alto, linea)
                g += paso
            }
            g = alto
            while (g >= 0f) {
                canvas.drawLine(0f, g, ancho, g, linea)
                g -= paso
            }
            for ((a, b) in recorrido.zipWithNext()) {
                canvas.drawLine(e.x(a), e.y(a), e.x(b), e.y(b), camino)
            }
            marca(e, recorrido.first(), VERDE)
            marca(e, recorrido.last(), AZUL)
            infracciones.mapNotNull { recorrido.getOrNull(it.punto) }.forEach { marca(e, it, ROJO) }
            canvas.restore()

            y += alto + 14f
            canvas.drawText(
                "Verde: inicio. Azul: fin. Rojo: infracción. Cada cuadro mide $metros m. Posiciones aproximadas.",
                MARGEN, y, pie
            )
            y += 20f
        }

        private fun marca(e: Encuadre, p: PuntoMapa, colorMarca: Int) {
            val pintura = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colorMarca }
            canvas.drawCircle(e.x(p), e.y(p), 5f, pintura)
        }

        fun firmas() {
            asegurar(90f)
            y += 55f
            canvas.drawLine(MARGEN + 20f, y, MARGEN + 200f, y, linea)
            canvas.drawLine(DERECHA - 200f, y, DERECHA - 20f, y, linea)
            canvas.drawText("Inspector SSOMA", MARGEN + 65f, y + 14f, normal)
            canvas.drawText("Supervisor de área", DERECHA - 155f, y + 14f, normal)
            y += 30f
        }

        private fun describirRegla(regla: String) = when (regla) {
            ComplianceEvaluator.REGLA_EXPLICITA -> "Detección directa"
            ComplianceEvaluator.REGLA_AUSENCIA -> "No se observa el EPP"
            else -> regla
        }
    }

    private companion object {
        const val ANCHO = 595
        const val ALTO = 842
        const val MARGEN = 40f
        const val DERECHA = ANCHO - MARGEN
        val AZUL = Color.rgb(27, 58, 107)
        val VERDE = Color.rgb(22, 138, 58)
        val ROJO = Color.rgb(200, 30, 38)
    }
}
