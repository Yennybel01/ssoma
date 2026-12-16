package com.tuapp.ssoma.recognition

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import java.nio.FloatBuffer

/** Modelo ONNX de una sola entrada de imagen [1, 3, alto, ancho], cargado desde assets. */
class OnnxModel(
    context: Context,
    assetPath: String,
    private val width: Int,
    private val height: Int
) {
    private val environment = OrtEnvironment.getEnvironment()
    private val session: OrtSession = OrtSession.SessionOptions().use { options ->
        options.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
        val bytes = context.applicationContext.assets.open(assetPath).use { it.readBytes() }
        environment.createSession(bytes, options)
    }
    private val inputName = session.inputNames.first()

    /** Ejecuta el modelo y devuelve todas sus salidas por nombre. */
    fun run(nchw: FloatArray): Map<String, FloatArray> {
        val shape = longArrayOf(1L, 3L, height.toLong(), width.toLong())
        return OnnxTensor.createTensor(environment, FloatBuffer.wrap(nchw), shape).use { input ->
            session.run(mapOf(inputName to input)).use { result ->
                result.associate { (name, value) ->
                    val buffer = (value as OnnxTensor).floatBuffer
                    name to FloatArray(buffer.remaining()).also { buffer.get(it) }
                }
            }
        }
    }
}

/** Pasa el bitmap a planos NCHW multiplicando cada canal (0..255) por [escala]. */
internal fun Bitmap.toNchw(escala: Float, bgr: Boolean = false): FloatArray {
    val plano = width * height
    val pixels = IntArray(plano)
    getPixels(pixels, 0, width, 0, 0, width, height)
    val out = FloatArray(3 * plano)
    val offR = if (bgr) 2 * plano else 0
    val offB = if (bgr) 0 else 2 * plano
    for (i in 0 until plano) {
        val p = pixels[i]
        out[offR + i] = ((p shr 16) and 0xFF) * escala
        out[plano + i] = ((p shr 8) and 0xFF) * escala
        out[offB + i] = (p and 0xFF) * escala
    }
    return out
}

internal fun normalizarL2(v: FloatArray): FloatArray {
    var s = 0f
    for (x in v) s += x * x
    val n = kotlin.math.sqrt(s)
    return if (n < 1e-9f) v else FloatArray(v.size) { v[it] / n }
}
