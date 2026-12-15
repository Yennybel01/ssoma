package com.tuapp.ssoma.recognition

import android.content.Context
import android.graphics.Bitmap

/**
 * LMBN-n (LightMBN, backbone OSNet) entrenado en Market-1501.
 * Entrada 384x128 RGB 0..1; la normalización ImageNet y la L2 ya van dentro del ONNX.
 * Salida: 3584 floats (7 ramas x 512) con norma 1, comparables con el coseno.
 */
class ReIdExtractor(context: Context) {
    private val model = OnnxModel(context, "models/lmbn_n_market_384x128.onnx", ANCHO, ALTO)

    fun extraer(recorte: Bitmap): FloatArray {
        val escalado = Bitmap.createScaledBitmap(recorte, ANCHO, ALTO, true)
        val entrada = escalado.toNchw(1f / 255f)
        if (escalado !== recorte) escalado.recycle()
        return model.run(entrada).getValue("embedding")
    }

    private companion object {
        const val ANCHO = 128
        const val ALTO = 384
    }
}
