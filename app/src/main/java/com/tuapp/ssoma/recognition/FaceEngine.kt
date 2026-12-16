package com.tuapp.ssoma.recognition

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import com.tuapp.ssoma.detection.BoundingBox
import com.tuapp.ssoma.detection.iou
import kotlin.math.exp
import kotlin.math.sqrt

/** Rostro con 5 puntos (ojo, ojo, nariz, boca, boca) como x0,y0,x1,y1... en píxeles de la imagen. */
class Rostro(val box: BoundingBox, val puntos: FloatArray, val confianza: Float)

/** Detección con YuNet y reconocimiento con SFace (modelos de OpenCV Zoo). */
class FaceEngine private constructor(context: Context) {

    private val detector = OnnxModel(context, "models/face_yunet_320.onnx", LADO, LADO)
    private val reconocedor = OnnxModel(context, "models/face_sface_112.onnx", 112, 112)
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)

    /** Detecta rostros dentro de [region] (toda la imagen si es null). */
    @Synchronized
    fun detectar(
        imagen: Bitmap,
        region: BoundingBox? = null,
        umbral: Float = 0.7f
    ): List<Rostro> {
        val r = region ?: BoundingBox(0f, 0f, imagen.width.toFloat(), imagen.height.toFloat())
        if (r.width < 8f || r.height < 8f) return emptyList()
        val escala = LADO / maxOf(r.width, r.height)

        val lienzo = Bitmap.createBitmap(LADO, LADO, Bitmap.Config.ARGB_8888)
        Canvas(lienzo).apply {
            drawColor(android.graphics.Color.BLACK)
            clipRect(0f, 0f, r.width * escala, r.height * escala)
            drawBitmap(imagen, Matrix().apply {
                postTranslate(-r.left, -r.top)
                postScale(escala, escala)
            }, paint)
        }
        val salidas = detector.run(lienzo.toNchw(1f, bgr = true))
        lienzo.recycle()

        val candidatos = mutableListOf<Rostro>()
        for (paso in intArrayOf(8, 16, 32)) {
            val cols = LADO / paso
            val cls = salidas.getValue("cls_$paso")
            val obj = salidas.getValue("obj_$paso")
            val bbox = salidas.getValue("bbox_$paso")
            val kps = salidas.getValue("kps_$paso")
            for (i in cls.indices) {
                val conf = sqrt(cls[i].coerceIn(0f, 1f) * obj[i].coerceIn(0f, 1f))
                if (conf < umbral) continue
                val col = i % cols
                val fila = i / cols
                val cx = (col + bbox[4 * i]) * paso
                val cy = (fila + bbox[4 * i + 1]) * paso
                val w = exp(bbox[4 * i + 2]) * paso
                val h = exp(bbox[4 * i + 3]) * paso
                candidatos += Rostro(
                    box = BoundingBox(
                        (cx - w / 2) / escala + r.left, (cy - h / 2) / escala + r.top,
                        (cx + w / 2) / escala + r.left, (cy + h / 2) / escala + r.top
                    ),
                    puntos = FloatArray(10) { k ->
                        if (k % 2 == 0) (kps[10 * i + k] + col) * paso / escala + r.left
                        else (kps[10 * i + k] + fila) * paso / escala + r.top
                    },
                    confianza = conf
                )
            }
        }

        val finales = mutableListOf<Rostro>()
        for (c in candidatos.sortedByDescending { it.confianza }) {
            if (finales.none { iou(it.box, c.box) > 0.3f }) finales += c
        }
        return finales
    }

    /** Descriptor de 128 floats con norma 1. */
    @Synchronized
    fun describir(imagen: Bitmap, rostro: Rostro): FloatArray {
        val alineado = Bitmap.createBitmap(112, 112, Bitmap.Config.ARGB_8888)
        Canvas(alineado).apply {
            drawColor(android.graphics.Color.BLACK)
            drawBitmap(imagen, Matrix().apply { setValues(alinear(rostro.puntos)) }, paint)
        }
        val salida = reconocedor.run(alineado.toNchw(1f)).getValue("fc1")
        alineado.recycle()
        return normalizarL2(salida)
    }

    companion object {
        private const val LADO = 320

        /** Posición estándar de los 5 puntos en un rostro de 112x112 (ArcFace/SFace). */
        private val PLANTILLA = floatArrayOf(
            38.2946f, 51.6963f, 73.5318f, 51.5014f, 56.0252f, 71.7366f,
            41.5493f, 92.3655f, 70.7299f, 92.2041f
        )

        /**
         * Transformación de semejanza (rotación, escala y traslación) por mínimos cuadrados que
         * lleva [puntos] a la plantilla. Devuelve la matriz 3x3 por filas.
         */
        internal fun alinear(puntos: FloatArray): FloatArray {
            var mx = 0f; var my = 0f; var mu = 0f; var mv = 0f
            for (i in 0 until 5) {
                mx += puntos[2 * i] / 5; my += puntos[2 * i + 1] / 5
                mu += PLANTILLA[2 * i] / 5; mv += PLANTILLA[2 * i + 1] / 5
            }
            var num1 = 0f; var num2 = 0f; var den = 0f
            for (i in 0 until 5) {
                val x = puntos[2 * i] - mx
                val y = puntos[2 * i + 1] - my
                val u = PLANTILLA[2 * i] - mu
                val v = PLANTILLA[2 * i + 1] - mv
                num1 += x * u + y * v
                num2 += x * v - y * u
                den += x * x + y * y
            }
            val a = num1 / maxOf(den, 1e-6f)
            val b = num2 / maxOf(den, 1e-6f)
            return floatArrayOf(
                a, -b, mu - a * mx + b * my,
                b, a, mv - b * mx - a * my,
                0f, 0f, 1f
            )
        }

        @Volatile private var instance: FaceEngine? = null

        fun getInstance(context: Context): FaceEngine =
            instance ?: synchronized(this) {
                instance ?: FaceEngine(context.applicationContext).also { instance = it }
            }
    }
}
