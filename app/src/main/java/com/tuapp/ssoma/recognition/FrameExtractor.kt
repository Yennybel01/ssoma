package com.tuapp.ssoma.recognition

import android.graphics.Bitmap
import com.tuapp.ssoma.detection.BoundingBox
import com.tuapp.ssoma.detection.PersonInfo
import com.tuapp.ssoma.detection.interseccion

/** Recorta cuerpos y rostros de un fotograma, descartando los que no sirven para identificar. */
class FrameExtractor(
    private val frame: Bitmap,
    private val personas: List<PersonInfo>,
    // Funciones para cargar cada modelo recién cuando se necesita
    private val reId: () -> ReIdExtractor,
    private val rostros: () -> FaceEngine
) : ExtractorIdentidad {

    override fun cuerpo(persona: PersonInfo): FloatArray? {
        val b = persona.boundingBox
        if (b.height < 96f || b.width < 32f) return null
        // Muy ancho: solo se ve una parte del cuerpo
        if (b.height / b.width < 1.2f) return null
        // Cortado por un costado de la imagen
        if (b.left < 2f || b.right > frame.width - 2f) return null
        // Tapado por otra persona: el descriptor mezclaría a las dos
        val area = b.width * b.height
        val tapado = personas.any {
            it.trackId != persona.trackId && interseccion(b, it.boundingBox) / area > 0.35f
        }
        if (tapado) return null

        val recorte = frame.recortar(b) ?: return null
        return reId().extraer(recorte).also { if (recorte !== frame) recorte.recycle() }
    }

    override fun rostro(persona: PersonInfo): FloatArray? {
        val b = persona.boundingBox
        val altoBusqueda = maxOf(b.height * 0.45f, minOf(b.height, b.width * 0.9f))
        val region = BoundingBox(
            left = (b.left - b.width * 0.1f).coerceAtLeast(0f),
            top = (b.top - b.height * 0.08f).coerceAtLeast(0f),
            right = (b.right + b.width * 0.1f).coerceAtMost(frame.width.toFloat()),
            bottom = (b.top + altoBusqueda).coerceAtMost(frame.height.toFloat())
        )
        val rostro = rostros().detectar(frame, region)
            .filter { it.box.centerX in b.left..b.right && it.box.width >= MIN_ROSTRO }
            // Si otra persona también contiene el rostro no se sabe de quién es
            .filter { r ->
                personas.none {
                    it.trackId != persona.trackId && it.boundingBox.contieneCabeza(r.box)
                }
            }
            .maxByOrNull { it.box.width } ?: return null
        return rostros().describir(frame, rostro)
    }

    private fun BoundingBox.contieneCabeza(r: BoundingBox): Boolean =
        r.centerX in left..right && r.centerY in top..(top + height * 0.45f)

    private companion object {
        const val MIN_ROSTRO = 40f
    }
}

/** Recorte limitado a los bordes de la imagen; null si queda vacío. */
internal fun Bitmap.recortar(b: BoundingBox): Bitmap? {
    val x = b.left.toInt().coerceIn(0, width - 1)
    val y = b.top.toInt().coerceIn(0, height - 1)
    val w = (b.right.toInt() - x).coerceAtMost(width - x)
    val h = (b.bottom.toInt() - y).coerceAtMost(height - y)
    return if (w < 2 || h < 2) null else Bitmap.createBitmap(this, x, y, w, h)
}
