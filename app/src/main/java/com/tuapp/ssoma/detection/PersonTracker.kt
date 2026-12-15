package com.tuapp.ssoma.detection

internal fun iou(a: BoundingBox, b: BoundingBox): Float {
    val interW = minOf(a.right, b.right) - maxOf(a.left, b.left)
    val interH = minOf(a.bottom, b.bottom) - maxOf(a.top, b.top)
    if (interW <= 0f || interH <= 0f) return 0f
    val inter = interW * interH
    val areaA = (a.right - a.left) * (a.bottom - a.top)
    val areaB = (b.right - b.left) * (b.bottom - b.top)
    val union = areaA + areaB - inter
    return if (union <= 0f) 0f else inter / union
}

class PersonTracker(
    private val iouThreshold: Float = 0.3f,
    private val maxMissedFrames: Int = 10
) {
    private class Track(
        val id: Int,
        var box: BoundingBox,
        var confidence: Float,
        var missed: Int = 0
    )

    private val tracks = mutableListOf<Track>()
    private var nextId = 1

    fun update(personDetections: List<Detection>): List<PersonInfo> {
        val unmatched = personDetections.toMutableList()
        val result = mutableListOf<PersonInfo>()

        for (track in tracks) {
            val best = unmatched.maxByOrNull { iou(track.box, it.boundingBox) }
            if (best != null && iou(track.box, best.boundingBox) >= iouThreshold) {
                track.box = best.boundingBox
                track.confidence = best.confidence
                track.missed = 0
                unmatched.remove(best)
                result.add(track.toInfo())
            } else {
                track.missed++
            }
        }

        for (det in unmatched) {
            val track = Track(nextId++, det.boundingBox, det.confidence)
            tracks.add(track)
            result.add(track.toInfo())
        }

        tracks.removeAll { it.missed > maxMissedFrames }
        return result
    }

    fun reset() {
        tracks.clear()
        nextId = 1
    }

    private fun Track.toInfo() = PersonInfo(
        trackId = id,
        boundingBox = box,
        confidence = confidence,
        hasHelmet = false,
        hasVest = false,
        helmetStatus = "unknown",
        vestStatus = "unknown",
        infractions = mutableSetOf()
    )
}