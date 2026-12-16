package com.tuapp.ssoma

import com.tuapp.ssoma.detection.BoundingBox
import com.tuapp.ssoma.detection.ComplianceEvaluator
import com.tuapp.ssoma.detection.Detection
import com.tuapp.ssoma.detection.PersonInfo
import com.tuapp.ssoma.detection.PersonTracker
import com.tuapp.ssoma.odometry.Encuadre
import com.tuapp.ssoma.odometry.PuntoMapa
import com.tuapp.ssoma.odometry.Rotacion
import com.tuapp.ssoma.recognition.EventoIdentidad
import com.tuapp.ssoma.recognition.ExtractorIdentidad
import com.tuapp.ssoma.recognition.IdentityManager
import com.tuapp.ssoma.recognition.TrabajadorConocido
import com.tuapp.ssoma.reporting.Plano
import com.tuapp.ssoma.reporting.copiarYuv
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer

class InspeccionTest {

    private val caja = BoundingBox(100f, 100f, 200f, 500f)

    private fun vector(i: Int) = FloatArray(4).also { it[i] = 1f }

    private class Falso(
        val cuerpos: Map<Int, FloatArray> = emptyMap(),
        val caras: Map<Int, FloatArray> = emptyMap()
    ) : ExtractorIdentidad {
        override fun cuerpo(persona: PersonInfo) = cuerpos[persona.trackId]
        override fun rostro(persona: PersonInfo) = caras[persona.trackId]
    }

    // ---------- Video con resultados ----------

    @Test
    fun `los colores se convierten a YUV respetando el relleno de cada fila`() {
        // Blanco a la izquierda y rojo a la derecha; U y V intercalados, como en muchos celulares
        val pixeles = IntArray(8) { if (it % 4 < 2) 0xFFFFFFFF.toInt() else 0xFFFF0000.toInt() }
        val y = ByteBuffer.allocate(12)
        val uv = ByteBuffer.allocate(6)
        val v = uv.duplicate().apply { position(1) }.slice()
        copiarYuv(pixeles, 4, 2, Plano(y, 6, 1), Plano(uv, 6, 2), Plano(v, 6, 2))
        fun ByteBuffer.valores() = array().map { it.toInt() and 0xFF }
        assertEquals(listOf(235, 235, 82, 82, 0, 0, 235, 235, 82, 82, 0, 0), y.valores())
        assertEquals(listOf(128, 128, 90, 240, 0, 0), uv.valores())
    }

    // ---------- Recorrido ----------

    @Test
    fun `con el celular vertical la camara ya esta nivelada`() {
        val r = Rotacion.desdeGravedad(floatArrayOf(0f, 9.8f, 0f))
        for (i in 0..8) assertEquals(Rotacion.IDENTIDAD.m[i], r.m[i], 1e-6)
    }

    @Test
    fun `con el celular inclinado la gravedad apunta hacia abajo en el mapa`() {
        // Inclinado 30 grados: la gravedad se reparte entre los ejes y, z del celular
        val r = Rotacion.desdeGravedad(floatArrayOf(0f, 8.487f, 4.9f))
        val abajo = r * doubleArrayOf(0.0, 0.866, 0.5)
        assertEquals(0.0, abajo[0], 1e-3)
        assertEquals(1.0, abajo[1], 1e-3)
        assertEquals(0.0, abajo[2], 1e-3)
    }

    @Test
    fun `el recorrido completo entra en el dibujo`() {
        val puntos = listOf(PuntoMapa(-3f, 0f), PuntoMapa(20f, 5f), PuntoMapa(4f, 40f))
        val e = Encuadre(puntos, 300f, 200f, 10f)
        for (p in puntos) {
            assertTrue(e.x(p) in 9.9f..290.1f)
            assertTrue(e.y(p) in 9.9f..190.1f)
        }
        assertTrue(e.y(puntos[2]) < e.y(puntos[0])) // adelante es arriba
    }

    // ---------- Tracker ----------

    @Test
    fun `el tracker conserva el id tras una oclusion corta`() {
        val tracker = PersonTracker()
        fun persona(x: Float) = listOf(Detection("Person", 0.9f, BoundingBox(x, 100f, x + 100f, 500f)))
        var x = 100f
        repeat(5) { tracker.update(persona(x)); x += 5f }
        repeat(4) { tracker.update(emptyList()); x += 5f }
        assertEquals(listOf(1), tracker.update(persona(x)).map { it.trackId })
    }

    @Test
    fun `una deteccion aislada no se publica`() {
        val tracker = PersonTracker()
        assertTrue(tracker.update(listOf(Detection("Person", 0.9f, caja))).isEmpty())
    }

    // ---------- Cumplimiento ----------

    private fun evaluar(vararg epp: Detection): Set<String> {
        val evaluador = ComplianceEvaluator()
        val persona = PersonInfo(trackId = 1, boundingBox = caja, confidence = 0.9f, personaId = 1)
        return (1..20).flatMap { evaluador.evaluate(listOf(persona), epp.toList(), 640).second }
            .map { it.type }.toSet()
    }

    private val casco = Detection("helmet", 0.8f, BoundingBox(130f, 95f, 170f, 140f))
    private val chaleco = Detection("vest", 0.8f, BoundingBox(110f, 180f, 190f, 320f))

    @Test
    fun `con casco y chaleco no hay infraccion`() {
        assertTrue(evaluar(casco, chaleco).isEmpty())
    }

    @Test
    fun `sin casco se detecta aunque tenga chaleco`() {
        assertEquals(setOf("sin casco"), evaluar(casco.copy(label = "no_helmet"), chaleco))
    }

    @Test
    fun `la misma persona con otro track no repite la infraccion`() {
        val evaluador = ComplianceEvaluator()
        val total = listOf(1, 2).sumOf { track ->
            val p = PersonInfo(track, caja, 0.9f, personaId = 7)
            (1..20).sumOf { evaluador.evaluate(listOf(p), listOf(casco), 640).second.size }
        }
        assertEquals(1, total) // un solo "sin chaleco"
    }

    // ---------- Identidad ----------

    private fun IdentityManager.avanzar(track: Int, extractor: Falso, veces: Int): Pair<PersonInfo, List<EventoIdentidad>> {
        val eventos = mutableListOf<EventoIdentidad>()
        var ultimo = PersonInfo(track, caja, 0.9f)
        repeat(veces) {
            val (personas, nuevos) = procesar(listOf(PersonInfo(track, caja, 0.9f)), setOf(track), extractor)
            ultimo = personas.first()
            eventos += nuevos
        }
        return ultimo to eventos
    }

    @Test
    fun `quien vuelve a entrar recupera su numero`() {
        val identidades = IdentityManager()
        val extractor = Falso(cuerpos = mapOf(1 to vector(0), 2 to vector(1), 3 to vector(0)))
        assertEquals(1, identidades.avanzar(1, extractor, 5).first.personaId)
        assertEquals(2, identidades.avanzar(2, extractor, 5).first.personaId)
        assertEquals(1, identidades.avanzar(3, extractor, 5).first.personaId)
    }

    @Test
    fun `el rostro identifica al trabajador`() {
        val identidades = IdentityManager()
        identidades.actualizarTrabajadores(listOf(TrabajadorConocido(9, "Ana", "A1", listOf(vector(2)))))
        val extractor = Falso(mapOf(1 to vector(0)), mapOf(1 to vector(2)))
        assertEquals("Ana", identidades.avanzar(1, extractor, 20).first.nombre)
    }

    @Test
    fun `el mismo rostro con otra ropa se fusiona en una persona`() {
        val identidades = IdentityManager()
        identidades.actualizarTrabajadores(listOf(TrabajadorConocido(9, "Ana", "A1", listOf(vector(2)))))
        val extractor = Falso(
            cuerpos = mapOf(1 to vector(0), 2 to vector(1)),
            caras = mapOf(1 to vector(2), 2 to vector(2))
        )
        identidades.avanzar(1, extractor, 20)
        // Suficientes fotogramas para pasar también por los controles de continuidad
        val (persona, eventos) = identidades.avanzar(2, extractor, 40)
        assertEquals(1, persona.personaId)
        assertTrue(eventos.any { it is EventoIdentidad.Fusion })
    }
}
