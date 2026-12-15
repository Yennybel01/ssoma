package com.tuapp.ssoma.detection

/**
 * Tracker multi-persona estilo ByteTrack:
 *  - Kalman de velocidad constante para predecir dónde estará cada caja.
 *  - Primera asociación con detecciones confiables y segunda con las débiles, que suelen ser
 *    personas parcialmente tapadas.
 *  - Un track se publica después de [minHits] detecciones, para no contar falsos positivos.
 */
class PersonTracker(
    private val highThreshold: Float = 0.45f,
    private val iouThreshold: Float = 0.25f,
    private val iouThresholdLow: Float = 0.45f,
    private val minHits: Int = 3,
    private val maxMissedFrames: Int = 15
) {
    /** Kalman 1D (posición, velocidad) para cada componente de la caja. */
    private class Kalman1D(var x: Float, escalaInicial: Float) {
        private var v = 0f
        private var p00 = (0.05f * escalaInicial).let { it * it }
        private var p01 = 0f
        private var p11 = (0.05f * escalaInicial).let { it * it }

        // Los ruidos son relativos al tamaño de la persona
        fun predict(escala: Float) {
            val qPos = (0.05f * escala).let { it * it }
            val qVel = (0.02f * escala).let { it * it }
            x += v
            p00 += 2 * p01 + p11 + qPos
            p01 += p11
            p11 += qVel
        }

        fun update(z: Float, escala: Float) {
            val r = (0.05f * escala).let { it * it }
            val s = p00 + r
            val k0 = p00 / s
            val k1 = p01 / s
            val y = z - x
            x += k0 * y
            v += k1 * y
            p11 -= k1 * p01
            p01 *= (1 - k0)
            p00 *= (1 - k0)
        }

        fun frenar() {
            v *= 0.8f
        }
    }

    private class Track(val id: Int, det: Detection) {
        val cx = Kalman1D(det.boundingBox.centerX, det.boundingBox.height)
        val cy = Kalman1D(det.boundingBox.centerY, det.boundingBox.height)
        val w = Kalman1D(det.boundingBox.width, det.boundingBox.height)
        val h = Kalman1D(det.boundingBox.height, det.boundingBox.height)
        var detBox = det.boundingBox
        var confidence = det.confidence
        var hits = 1
        var missed = 0

        val box: BoundingBox
            get() {
                val mw = maxOf(w.x, 1f) / 2
                val mh = maxOf(h.x, 1f) / 2
                return BoundingBox(cx.x - mw, cy.x - mh, cx.x + mw, cy.x + mh)
            }

        fun predict() {
            val escala = maxOf(h.x, 1f)
            listOf(cx, cy, w, h).forEach {
                if (missed > 0) it.frenar()
                it.predict(escala)
            }
        }

        fun update(det: Detection) {
            val b = det.boundingBox
            val escala = maxOf(b.height, 1f)
            cx.update(b.centerX, escala)
            cy.update(b.centerY, escala)
            w.update(b.width, escala)
            h.update(b.height, escala)
            detBox = b
            confidence = det.confidence
            hits++
            missed = 0
        }
    }

    private val tracks = mutableListOf<Track>()
    private var nextId = 1

    /** Ids que siguen vivos, incluidos los que están ocultos momentáneamente. */
    val idsVivos: Set<Int> get() = tracks.mapTo(mutableSetOf()) { it.id }

    /** Devuelve los tracks confirmados que se ven en este fotograma. */
    fun update(personDetections: List<Detection>): List<PersonInfo> {
        tracks.forEach { it.predict() }

        val (altas, bajas) = personDetections.partition { it.confidence >= highThreshold }

        val libres = tracks.toMutableList()
        val altasLibres = asociar(libres, altas, iouThreshold)
        // Las débiles solo continúan tracks ya confirmados; nunca crean uno nuevo
        val confirmados = libres.filterTo(mutableListOf()) { it.hits >= minHits }
        asociar(confirmados, bajas, iouThresholdLow)

        for (det in altasLibres) tracks.add(Track(nextId++, det).apply { missed = -1 })

        val visibles = mutableListOf<PersonInfo>()
        for (track in tracks) {
            when {
                track.missed == -1 -> track.missed = 0 // recién creado
                track in actualizados -> Unit
                else -> track.missed++
            }
            if (track.missed == 0 && track.hits >= minHits) {
                visibles += PersonInfo(track.id, track.detBox, track.confidence)
            }
        }
        actualizados.clear()

        // Un track sin confirmar se descarta al primer fallo
        tracks.removeAll { it.missed > maxMissedFrames || (it.hits < minHits && it.missed > 0) }
        return visibles
    }

    private val actualizados = mutableSetOf<Track>()

    /** Asocia por IoU de mayor a menor. Retira de [libres] los asignados y devuelve las sobrantes. */
    private fun asociar(
        libres: MutableList<Track>,
        detecciones: List<Detection>,
        umbral: Float
    ): List<Detection> {
        val pares = libres.flatMap { t -> detecciones.map { d -> Triple(t, d, iou(t.box, d.boundingBox)) } }
            .filter { it.third >= umbral }
            .sortedByDescending { it.third }
        val usadas = mutableSetOf<Detection>()
        for ((track, det, _) in pares) {
            if (track in actualizados || det in usadas) continue
            track.update(det)
            actualizados += track
            usadas += det
        }
        libres.removeAll { it in actualizados }
        return detecciones.filter { it !in usadas }
    }

    fun reset() {
        tracks.clear()
        actualizados.clear()
        nextId = 1
    }
}
