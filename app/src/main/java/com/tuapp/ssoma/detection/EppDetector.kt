package com.tuapp.ssoma.detection

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import java.nio.FloatBuffer

class EppDetector private constructor(
    private val session: OrtSession,
    private val environment: OrtEnvironment,
    private val inputSize: Int,
    private val labels: List<String>,
    private val confidenceThreshold: Float
) {

    companion object {
        enum class Modelo(val assetPath: String, val inputSize: Int) {
            NANO_480("models/ppe_yolo11n_v2_480.onnx", 480),
            SMALL_640("models/ppe_yolo11s_v2_640.onnx", 640)
        }

        private val DEFAULT_LABELS = listOf("Person", "helmet", "vest", "no_helmet", "no_vest")

        @Volatile private var instance: EppDetector? = null

        fun getInstance(
            context: Context,
            modelo: Modelo = Modelo.NANO_480,
            labels: List<String> = DEFAULT_LABELS,
            confidenceThreshold: Float = 0.35f
        ): EppDetector {
            return instance ?: synchronized(this) {
                instance ?: create(context, modelo, labels, confidenceThreshold).also { instance = it }
            }
        }

        fun switchModel(
            context: Context,
            nuevoModelo: Modelo,
            labels: List<String> = DEFAULT_LABELS,
            confidenceThreshold: Float = 0.35f
        ): EppDetector = synchronized(this) {
            instance?.close()
            create(context, nuevoModelo, labels, confidenceThreshold).also { instance = it }
        }

        private fun create(
            context: Context,
            modelo: Modelo,
            labels: List<String>,
            confidenceThreshold: Float
        ): EppDetector {
            val env = OrtEnvironment.getEnvironment()
            val options = OrtSession.SessionOptions().apply {
                setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            }
            // Lee el modelo directamente del asset (sin archivo temporal)
            val bytes = context.applicationContext.assets.open(modelo.assetPath).use { it.readBytes() }
            val session = env.createSession(bytes, options)
            return EppDetector(session, env, modelo.inputSize, labels, confidenceThreshold)
        }
    }

    /** Devuelve detecciones en coordenadas del bitmap recibido. */
    fun detect(bitmap: Bitmap): List<Detection> {
        val srcW = bitmap.width
        val srcH = bitmap.height

        val resized = Bitmap.createScaledBitmap(bitmap, inputSize, inputSize, true)
        val plane = inputSize * inputSize
        val pixels = IntArray(plane)
        resized.getPixels(pixels, 0, inputSize, 0, 0, inputSize, inputSize)
        if (resized !== bitmap) resized.recycle()

        // NCHW: planos R, G, B
        val floats = FloatArray(3 * plane)
        for (i in 0 until plane) {
            val p = pixels[i]
            floats[i] = ((p shr 16) and 0xFF) / 255f
            floats[plane + i] = ((p shr 8) and 0xFF) / 255f
            floats[2 * plane + i] = (p and 0xFF) / 255f
        }

        val shape = longArrayOf(1L, 3L, inputSize.toLong(), inputSize.toLong())
        val inputName = session.inputNames.first()

        OnnxTensor.createTensor(environment, FloatBuffer.wrap(floats), shape).use { input ->
            session.run(mapOf(inputName to input)).use { results ->
                val out = results[0] as OnnxTensor
                val fb = out.floatBuffer
                val data = FloatArray(fb.remaining())
                fb.get(data)
                return parseDetections(data, srcW, srcH)
            }
        }
    }

    /**
     * Salida YOLO11: [1, 4 + numClases, N]  (sin obj_conf).
     * El valor del canal c para el ancla i está en data[c * N + i].
     * Las cajas (cx, cy, w, h) vienen en píxeles del input.
     */
    private fun parseDetections(data: FloatArray, srcW: Int, srcH: Int): List<Detection> {
        val numClasses = labels.size
        val channels = 4 + numClasses
        val n = data.size / channels
        val scaleX = srcW.toFloat() / inputSize
        val scaleY = srcH.toFloat() / inputSize

        val candidates = mutableListOf<Detection>()
        for (i in 0 until n) {
            var bestClass = 0
            var bestConf = data[4 * n + i]
            for (c in 1 until numClasses) {
                val conf = data[(4 + c) * n + i]
                if (conf > bestConf) {
                    bestConf = conf
                    bestClass = c
                }
            }
            if (bestConf < confidenceThreshold) continue

            val cx = data[i]
            val cy = data[n + i]
            val w = data[2 * n + i]
            val h = data[3 * n + i]

            candidates.add(
                Detection(
                    label = labels[bestClass],
                    confidence = bestConf,
                    boundingBox = BoundingBox(
                        left = ((cx - w / 2) * scaleX).coerceIn(0f, srcW.toFloat()),
                        top = ((cy - h / 2) * scaleY).coerceIn(0f, srcH.toFloat()),
                        right = ((cx + w / 2) * scaleX).coerceIn(0f, srcW.toFloat()),
                        bottom = ((cy + h / 2) * scaleY).coerceIn(0f, srcH.toFloat())
                    )
                )
            )
        }
        return nms(candidates)
    }

    private fun nms(dets: List<Detection>, iouThreshold: Float = 0.45f): List<Detection> {
        val keep = mutableListOf<Detection>()
        for (d in dets.sortedByDescending { it.confidence }) {
            if (keep.none { it.label == d.label && iou(it.boundingBox, d.boundingBox) > iouThreshold }) {
                keep.add(d)
            }
        }
        return keep
    }

    fun close() {
        session.close()
        instance = null
    }
}