package com.tuapp.ssoma.detection

/**
 * Decide si una persona incumple el uso de EPP mirando una ventana de fotogramas, no uno solo.
 * El historial va por track; el registro de infracciones va por persona re-identificada, así
 * quien sale y vuelve a entrar no genera la misma infracción dos veces.
 */
class ComplianceEvaluator(
    private val windowFrames: Int = 20,
    private val minFramesExplicit: Int = 8,
    private val minFramesAbsence: Int = 16,
    private val minPersonHeightRatio: Float = 0.30f,
    private val headZoneTop: Float = -0.15f,
    private val headZoneBottom: Float = 0.30f,
    private val torsoZoneTop: Float = 0.15f,
    private val torsoZoneBottom: Float = 0.75f,
    private val margin: Float = 0.10f
) {
    private enum class Epp(val si: String, val no: String, val infraccion: String) {
        CASCO("helmet", "no_helmet", "sin casco"),
        CHALECO("vest", "no_vest", "sin chaleco")
    }

    /** [evaluable]: la persona está cerca y la zona del EPP se ve, así que su ausencia cuenta. */
    private class Observacion(val estado: String, val evaluable: Boolean)

    private val history = mutableMapOf<Pair<Int, Epp>, MutableList<Observacion>>()
    private val registered = mutableSetOf<Pair<Int, String>>()

    data class NewInfraction(
        val trackId: Int,
        val personaId: Int,
        val type: String,
        val rule: String,
        val bbox: BoundingBox,
        val nombre: String? = null
    )

    fun evaluate(
        persons: List<PersonInfo>,
        detections: List<Detection>,
        imageHeight: Int
    ): Pair<List<PersonInfo>, List<NewInfraction>> {
        val nuevas = mutableListOf<NewInfraction>()

        val evaluadas = persons.map { person ->
            val box = person.boundingBox
            val cerca = box.height / imageHeight >= minPersonHeightRatio
            // Si la caja toca el borde superior, la cabeza puede estar fuera de la imagen
            val cabezaVisible = box.top > imageHeight * 0.02f

            val casco = estadoEpp(box, detections, Epp.CASCO, headZoneTop, headZoneBottom)
            val chaleco = estadoEpp(box, detections, Epp.CHALECO, torsoZoneTop, torsoZoneBottom)
            registrar(person.trackId, Epp.CASCO, Observacion(casco, cerca && cabezaVisible))
            registrar(person.trackId, Epp.CHALECO, Observacion(chaleco, cerca))

            val activas = mutableSetOf<String>()
            for (epp in Epp.entries) {
                val regla = reglaIncumplida(person.trackId, epp) ?: continue
                activas += epp.infraccion
                // Sin identidad todavía: se registra en cuanto la re-identificación la resuelva
                val persona = person.personaId ?: continue
                if (registered.add(persona to epp.infraccion)) {
                    nuevas += NewInfraction(
                        person.trackId, persona, epp.infraccion, regla, box, person.nombre
                    )
                }
            }
            person.copy(helmetStatus = casco, vestStatus = chaleco, infractions = activas)
        }
        return evaluadas to nuevas
    }

    private fun registrar(trackId: Int, epp: Epp, obs: Observacion) {
        val lista = history.getOrPut(trackId to epp) { mutableListOf() }
        lista.add(obs)
        if (lista.size > windowFrames) lista.removeAt(0)
    }

    /** El centro del EPP debe caer dentro de la zona (cabeza o torso) de la persona. */
    private fun estadoEpp(
        person: BoundingBox,
        detections: List<Detection>,
        epp: Epp,
        yFrom: Float,
        yTo: Float
    ): String {
        val marginW = person.width * margin
        val enZona = detections.filter { det ->
            val b = det.boundingBox
            b.centerX in (person.left - marginW)..(person.right + marginW) &&
                b.centerY in (person.top + yFrom * person.height)..(person.top + yTo * person.height)
        }
        val si = enZona.filter { it.label == epp.si }.maxOfOrNull { it.confidence } ?: 0f
        val no = enZona.filter { it.label == epp.no }.maxOfOrNull { it.confidence } ?: 0f
        return when {
            si == 0f && no == 0f -> "unknown"
            si > no -> "yes"
            else -> "no"
        }
    }

    private fun reglaIncumplida(trackId: Int, epp: Epp): String? {
        val lista = history[trackId to epp] ?: return null
        val si = lista.count { it.estado == "yes" }
        val no = lista.count { it.estado == "no" }
        val ausente = lista.count { it.estado != "yes" && it.evaluable }
        return when {
            no >= minFramesExplicit && no > si -> REGLA_EXPLICITA
            ausente >= minFramesAbsence -> REGLA_AUSENCIA
            else -> null
        }
    }

    /** La persona [origen] resultó ser [destino]. */
    fun fusionar(origen: Int, destino: Int) {
        val tipos = registered.filter { it.first == origen }
        registered.removeAll(tipos.toSet())
        tipos.forEach { registered += destino to it.second }
    }

    /** El track pasó a ser otra persona: su historial anterior no le pertenece. */
    fun olvidarTrack(trackId: Int) {
        history.keys.removeAll { it.first == trackId }
    }

    fun conservarTracks(vivos: Set<Int>) {
        history.keys.removeAll { it.first !in vivos }
    }

    fun reset() {
        history.clear()
        registered.clear()
    }

    companion object {
        const val REGLA_EXPLICITA = "deteccion_explicita"
        const val REGLA_AUSENCIA = "ausencia_de_epp"
    }
}
