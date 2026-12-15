package com.tuapp.ssoma.detection

class ComplianceEvaluator(
    private val windowFrames: Int = 20,
    private val minFramesExplicit: Int = 8,
    private val minFramesAbsence: Int = 16,
    private val minPersonHeightRatio: Float = 0.30f,
    private val headZoneTop: Float = -0.15f,
    private val headZoneBottom: Float = 0.30f,
    private val torsoZoneTop: Float = 0.20f,
    private val torsoZoneBottom: Float = 0.75f,
    private val margin: Float = 0.10f
) {

    private val history = mutableMapOf<Int, MutableList<FrameStatus>>()
    private val registered = mutableSetOf<Pair<Int, String>>()
    private var nFrame = 0

    data class FrameStatus(
        val helmet: String,
        val vest: String,
        val isClose: Boolean
    )

    data class PersonResult(
        val trackId: Int,
        val bbox: BoundingBox,
        val confidence: Float,
        var helmetStatus: String = "unknown",
        var vestStatus: String = "unknown",
        val infractions: MutableSet<String> = mutableSetOf(),
        val pending: MutableSet<String> = mutableSetOf()
    ) {
        fun toPersonInfo(): PersonInfo {
            return PersonInfo(
                trackId = trackId,
                boundingBox = bbox,
                confidence = confidence,
                hasHelmet = helmetStatus == "yes",
                hasVest = vestStatus == "yes",
                helmetStatus = helmetStatus,
                vestStatus = vestStatus,
                infractions = infractions
            )
        }
    }

    data class NewInfraction(
        val trackId: Int,
        val type: String,
        val rule: String,
        val bbox: BoundingBox
    )

    fun evaluate(
        persons: List<PersonInfo>,
        detections: List<Detection>,
        imageHeight: Int
    ): Pair<Map<Int, PersonResult>, List<NewInfraction>> {
        nFrame++
        val results = mutableMapOf<Int, PersonResult>()
        val newInfractions = mutableListOf<NewInfraction>()

        for (person in persons) {
            val helmetStatus = evaluateEpp(
                person.boundingBox, detections, 1, 3,
                headZoneTop, headZoneBottom
            )
            val vestStatus = evaluateEpp(
                person.boundingBox, detections, 2, 4,
                torsoZoneTop, torsoZoneBottom
            )
            val isClose = (person.boundingBox.bottom - person.boundingBox.top) / imageHeight >= minPersonHeightRatio

            val frameStatus = FrameStatus(helmetStatus, vestStatus, isClose)
            history.getOrPut(person.trackId) { mutableListOf() }.add(frameStatus)

            val personHistory = history[person.trackId]!!
            if (personHistory.size > windowFrames) {
                personHistory.removeAt(0)
            }

            val result = PersonResult(
                trackId = person.trackId,
                bbox = person.boundingBox,
                confidence = person.confidence,
                helmetStatus = helmetStatus,
                vestStatus = vestStatus
            )

            checkInfraction(person.trackId, 0, "sin casco", result, newInfractions, person.boundingBox)
            checkInfraction(person.trackId, 1, "sin chaleco", result, newInfractions, person.boundingBox)

            results[person.trackId] = result
        }

        return results to newInfractions
    }

    private fun evaluateEpp(
        bbox: BoundingBox,
        detections: List<Detection>,
        classYes: Int,
        classNo: Int,
        yFrom: Float,
        yTo: Float
    ): String {
        var hasYes = false
        var hasNo = false

        val centerX = (bbox.left + bbox.right) / 2
        val centerY = (bbox.top + bbox.bottom) / 2
        val width = bbox.right - bbox.left
        val height = bbox.bottom - bbox.top

        val marginW = width * margin

        for (det in detections) {
            val isYes = when (classYes) {
                1 -> det.label == "helmet"
                2 -> det.label == "vest"
                else -> false
            }
            val isNo = when (classNo) {
                3 -> det.label == "no_helmet"
                4 -> det.label == "no_vest"
                else -> false
            }

            val detCenterX = (det.boundingBox.left + det.boundingBox.right) / 2
            val detCenterY = (det.boundingBox.top + det.boundingBox.bottom) / 2

            val inZoneX = (det.boundingBox.left - marginW) <= centerX && centerX <= (det.boundingBox.right + marginW)
            val inZoneY = (bbox.top + yFrom * height) <= centerY && centerY <= (bbox.top + yTo * height)

            if (isYes && inZoneX && inZoneY) hasYes = true
            if (isNo && inZoneX && inZoneY) hasNo = true
        }

        return if (hasYes && !hasNo) "yes"
        else if (hasNo) "no"
        else "unknown"
    }

    private fun checkInfraction(
        trackId: Int,
        idx: Int,
        type: String,
        result: PersonResult,
        newInfractions: MutableList<NewInfraction>,
        bbox: BoundingBox
    ) {
        val personHistory = history[trackId] ?: return

        val nNo = personHistory.count { e ->
            when (idx) {
                0 -> e.helmet == "no"
                1 -> e.vest == "no"
                else -> false
            }
        }

        val nAbsence = personHistory.count { e ->
            val isNotYes = when (idx) {
                0 -> e.helmet != "yes"
                1 -> e.vest != "yes"
                else -> false
            }
            isNotYes && e.isClose
        }

        var rule: String? = null
        if (nNo >= minFramesExplicit) {
            rule = "deteccion_explicita"
        } else if (nAbsence >= minFramesAbsence) {
            rule = "ausencia_de_epp"
        }

        if (rule != null) {
            result.infractions.add(type)
            val pair = trackId to type
            if (pair !in registered) {
                registered.add(pair)
                newInfractions.add(NewInfraction(trackId, type, rule, bbox))
            }
        } else {
            val pendingCount = personHistory.count { e ->
                when (idx) {
                    0 -> e.helmet == "no" || (e.helmet == "unknown" && e.isClose)
                    1 -> e.vest == "no" || (e.vest == "unknown" && e.isClose)
                    else -> false
                }
            }
            if (pendingCount >= 3) {
                result.pending.add(type)
            }
        }
    }

    fun reset() {
        history.clear()
        registered.clear()
        nFrame = 0
    }
}