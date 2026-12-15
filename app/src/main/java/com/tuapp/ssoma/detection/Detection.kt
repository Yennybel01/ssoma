package com.tuapp.ssoma.detection

data class BoundingBox(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
)

data class Detection(
    val label: String,
    val confidence: Float,
    val boundingBox: BoundingBox
)

data class PersonInfo(
    val trackId: Int,
    val boundingBox: BoundingBox,
    val confidence: Float,
    var hasHelmet: Boolean = false,
    var hasVest: Boolean = false,
    var helmetStatus: String = "unknown", // "yes", "no", "unknown"
    var vestStatus: String = "unknown",   // "yes", "no", "unknown"
    val infractions: MutableSet<String> = mutableSetOf()
)