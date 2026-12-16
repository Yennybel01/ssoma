package com.tuapp.ssoma.detection

data class BoundingBox(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f
}

internal fun interseccion(a: BoundingBox, b: BoundingBox): Float {
    val w = minOf(a.right, b.right) - maxOf(a.left, b.left)
    val h = minOf(a.bottom, b.bottom) - maxOf(a.top, b.top)
    return if (w <= 0f || h <= 0f) 0f else w * h
}

internal fun iou(a: BoundingBox, b: BoundingBox): Float {
    val inter = interseccion(a, b)
    val union = a.width * a.height + b.width * b.height - inter
    return if (union <= 0f) 0f else inter / union
}

data class Detection(
    val label: String,
    val confidence: Float,
    val boundingBox: BoundingBox
)

data class PersonInfo(
    /** Id del tracker: cambia si la persona sale de cámara. */
    val trackId: Int,
    val boundingBox: BoundingBox,
    val confidence: Float,
    /** Número estable asignado por re-identificación; null mientras se resuelve. */
    val personaId: Int? = null,
    /** Nombre del trabajador reconocido por el rostro. */
    val nombre: String? = null,
    val helmetStatus: String = "unknown", // "yes", "no", "unknown"
    val vestStatus: String = "unknown",   // "yes", "no", "unknown"
    val infractions: Set<String> = emptySet()
)
