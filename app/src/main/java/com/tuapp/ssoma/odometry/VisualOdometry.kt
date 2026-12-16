package com.tuapp.ssoma.odometry

import org.opencv.calib3d.Calib3d
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfByte
import org.opencv.core.MatOfDouble
import org.opencv.core.MatOfFloat
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.MatOfPoint3f
import org.opencv.core.Point
import org.opencv.core.Point3
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import org.opencv.objdetect.ArucoDetector
import org.opencv.objdetect.DetectorParameters
import org.opencv.objdetect.Objdetect
import org.opencv.video.Video
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/** Punto del plano en metros: x a la derecha y z hacia adelante de la dirección inicial. */
data class PuntoMapa(val x: Float, val z: Float)

data class EstadoRecorrido(
    val ruta: List<PuntoMapa> = listOf(PuntoMapa(0f, 0f)),
    val posicion: PuntoMapa = PuntoMapa(0f, 0f),
    /** Marcadores ArUco vistos en la ronda. */
    val marcadores: Map<Int, PuntoMapa> = emptyMap()
)

/**
 * Odometría visual con una sola cámara, corregida con marcadores ArUco.
 *
 * - Entre marcadores: sigue esquinas con flujo óptico (KLT) y obtiene de ellas el giro y la
 *   dirección del avance. Una sola cámara no da la distancia, así que se usa la velocidad de
 *   caminata, que se mide cada vez que hay un marcador a la vista.
 * - Con un marcador: su tamaño es conocido, así que da la posición en metros. Al volver a ver uno
 *   ya registrado se corrige la posición y se reparte el error acumulado en el tramo recorrido.
 *
 * No es segura entre hilos: usarla siempre desde el hilo de la cámara.
 */
class VisualOdometry(
    /** Distancia focal en píxeles para una imagen cuyo lado mayor mide [LADO]. */
    private val focal: Double,
    ladoMarcador: Double,
    gravedad: FloatArray?
) {
    private class Marcador(val rotacion: Rotacion, val posicion: DoubleArray)

    private class Solucion(val rotacion: Rotacion, val posicion: DoubleArray, val error: Double)

    private class Visto(val id: Int, val soluciones: List<Solucion>) {
        val mejor: Solucion get() = soluciones.first()
        val distancia: Double get() = norma(mejor.posicion)

        /** Un marcador visto casi de frente admite dos orientaciones parecidas. */
        val ambiguo: Boolean get() = soluciones.size > 1 && soluciones[1].error < 2 * mejor.error
    }

    private class Muestra(val id: Int, val t: Double, val v: DoubleArray)

    private val detector = ArucoDetector(
        Objdetect.getPredefinedDictionary(Objdetect.DICT_4X4_50), DetectorParameters()
    )
    private val esquinas = (ladoMarcador / 2).let { h ->
        MatOfPoint3f(Point3(-h, h, 0.0), Point3(h, h, 0.0), Point3(h, -h, 0.0), Point3(-h, -h, 0.0))
    }

    private var rotacion = Rotacion.desdeGravedad(gravedad)
    private val posicion = DoubleArray(3)
    private val marcadores = mutableMapOf<Int, Marcador>()
    private val ruta = mutableListOf(PuntoMapa(0f, 0f))

    /** Primer punto de la ruta posterior al último marcador visto. */
    private var inicioTramo = 0
    private var ultimoMarcador: Double? = null

    private var velocidad = VELOCIDAD_INICIAL
    private var velocidadMedida = false
    private val muestras = mutableListOf<Muestra>()

    private var anterior: Mat? = null
    private var puntosClave: Array<Point> = emptyArray()
    private var puntosActuales: Array<Point> = emptyArray()
    private var tiempoClave = 0.0
    private var tiempoAnterior = 0.0
    private var rotacionClave = rotacion
    private var nFrame = 0
    private var cx = 0.0
    private var cy = 0.0

    /** [gris]: imagen de 8 bits ya girada a vertical. [t]: segundos. */
    fun procesar(gris: Mat, t: Double): EstadoRecorrido {
        val escala = LADO / maxOf(gris.cols(), gris.rows())
        val chica = Mat()
        Imgproc.resize(gris, chica, Size(), escala, escala, Imgproc.INTER_AREA)
        cx = chica.cols() / 2.0
        cy = chica.rows() / 2.0

        // Con un marcador a la vista el avance lo da él; el giro sigue saliendo del flujo
        seguirFlujo(chica, t, anclado = desdeMarcador(t) < 0.5)

        // Los marcadores se buscan en la imagen completa, donde se ven más lejos
        if (nFrame++ % 3 == 0) {
            usarMarcadores(buscarMarcadores(gris, focal / escala), t)
        } else {
            agregarPunto()
        }

        return EstadoRecorrido(
            ruta = ruta.toList(),
            posicion = plano(posicion),
            marcadores = marcadores.mapValues { plano(it.value.posicion) }
        )
    }

    /** Segundos desde que se vio el último marcador. */
    private fun desdeMarcador(t: Double): Double = ultimoMarcador?.let { t - it } ?: 1e9

    private fun plano(p: DoubleArray) = PuntoMapa(p[0].toFloat(), p[2].toFloat())

    private fun agregarPunto() {
        val p = plano(posicion)
        val u = ruta[ruta.size - 1]
        if (hypot(p.x - u.x, p.z - u.z) > PASO_RUTA) ruta.add(p)
    }

    // ---------- Marcadores ----------

    private fun matrizCamara(f: Double, centroX: Double, centroY: Double): Mat {
        val k = Mat(3, 3, CvType.CV_64F)
        k.put(0, 0, f, 0.0, centroX, 0.0, f, centroY, 0.0, 0.0, 1.0)
        return k
    }

    private fun buscarMarcadores(gris: Mat, f: Double): List<Visto> {
        val cuadros = mutableListOf<Mat>()
        val ids = Mat()
        detector.detectMarkers(gris, cuadros, ids)
        if (ids.empty()) return emptyList()

        val k = matrizCamara(f, gris.cols() / 2.0, gris.rows() / 2.0)
        val vistos = mutableListOf<Visto>()
        for ((i, cuadro) in cuadros.withIndex()) {
            val p = Array(4) { j ->
                val c = cuadro.get(0, j)
                Point(c[0], c[1])
            }
            val ladoMenor = (0..3).minOf { j ->
                val q = p[(j + 1) % 4]
                hypot(p[j].x - q.x, p[j].y - q.y)
            }
            if (ladoMenor < LADO_MINIMO_PX) continue

            val giros = mutableListOf<Mat>()
            val traslados = mutableListOf<Mat>()
            val errores = Mat()
            Calib3d.solvePnPGeneric(
                esquinas, MatOfPoint2f(*p), k, MatOfDouble(), giros, traslados, false,
                Calib3d.SOLVEPNP_IPPE_SQUARE, Mat(), Mat(), errores
            )
            val soluciones = giros.indices.map { j ->
                val r = Mat()
                Calib3d.Rodrigues(giros[j], r)
                Solucion(Rotacion(aDoubles(r)), aDoubles(traslados[j]), errores.get(j, 0)[0])
            }.sortedBy { it.error }
            if (soluciones.isNotEmpty()) vistos.add(Visto(ids.get(i, 0)[0].toInt(), soluciones))
        }
        return vistos.sortedBy { it.distancia }
    }

    private fun usarMarcadores(vistos: List<Visto>, t: Double) {
        vistos.firstOrNull()?.let { medirVelocidad(it, t) }
        var anclado = false

        for (visto in vistos) {
            val conocido = marcadores[visto.id] ?: continue
            val reencuentro = desdeMarcador(t) > 1.0
            if (reencuentro) {
                if (visto.distancia > DISTANCIA_CONFIABLE) continue
                // De las dos orientaciones posibles, la más parecida a la que ya llevamos
                val camaraMundo = visto.soluciones
                    .map { conocido.rotacion * it.rotacion.traspuesta() }
                    .maxBy { (it.traspuesta() * rotacion).traza }
                val error = camaraMundo * rotacion.traspuesta()
                val giro = atan2(error.m[2], error.m[0])
                if (abs(giro) < 1.0) girar(Rotacion.giro(giro))
            }
            // La posición usa nuestra orientación: la del marcador es ruidosa a distancia
            val relativo = rotacion * visto.mejor.posicion
            val d = DoubleArray(3) { conocido.posicion[it] - relativo[it] - posicion[it] }
            if (reencuentro) repartirError(d)
            val ganancia = if (reencuentro) 1.0 else 0.5
            for (i in 0..2) posicion[i] = posicion[i] + ganancia * d[i]
            anclado = true
            break
        }

        for (visto in vistos) {
            if (visto.id in marcadores || visto.distancia > DISTANCIA_CONFIABLE || visto.ambiguo) continue
            val relativo = rotacion * visto.mejor.posicion
            marcadores[visto.id] = Marcador(
                rotacion * visto.mejor.rotacion,
                DoubleArray(3) { posicion[it] + relativo[it] }
            )
            anclado = true
        }

        agregarPunto()
        if (anclado) {
            ultimoMarcador = t
            inicioTramo = ruta.size
        }
    }

    private fun girar(g: Rotacion) {
        rotacion = g * rotacion
        rotacionClave = g * rotacionClave
    }

    /** Cierre de lazo: el error crece con el recorrido, así que se corrige en esa proporción. */
    private fun repartirError(d: DoubleArray) {
        val n = ruta.size - inicioTramo
        for (k in inicioTramo until ruta.size) {
            val f = (k - inicioTramo + 1).toDouble() / n
            ruta[k] = PuntoMapa((ruta[k].x + d[0] * f).toFloat(), (ruta[k].z + d[2] * f).toFloat())
        }
    }

    /** El desplazamiento respecto a un marcador, aunque sea desconocido, da la velocidad real. */
    private fun medirVelocidad(visto: Visto, t: Double) {
        val ultima = muestras.lastOrNull()
        if (ultima != null && (ultima.id != visto.id || t - ultima.t > 0.6)) muestras.clear()
        muestras.add(Muestra(visto.id, t, rotacion * visto.mejor.posicion))
        if (muestras.size < 6 || t - muestras[0].t < 1.0) return

        fun media(l: List<Muestra>, i: Int): Double = l.sumOf { it.v[i] } / l.size
        val ini = muestras.take(3)
        val fin = muestras.takeLast(3)
        val dt = (fin.sumOf { it.t } - ini.sumOf { it.t }) / 3
        val v = hypot(media(fin, 0) - media(ini, 0), media(fin, 2) - media(ini, 2)) / dt
        muestras.clear()
        if (v < 0.3 || v > 2.0) return
        if (velocidadMedida) {
            velocidad = 0.7 * velocidad + 0.3 * v
        } else {
            velocidadMedida = true
            reescalar(v / velocidad)
            velocidad = v
        }
    }

    /** Lo recorrido antes de la primera medición usaba una velocidad supuesta. */
    private fun reescalar(k: Double) {
        for (i in ruta.indices) {
            ruta[i] = PuntoMapa((ruta[i].x * k).toFloat(), (ruta[i].z * k).toFloat())
        }
        for (marcador in marcadores.values) {
            for (i in 0..2) marcador.posicion[i] = marcador.posicion[i] + (k - 1) * posicion[i]
        }
        for (i in 0..2) posicion[i] = posicion[i] * k
    }

    // ---------- Flujo óptico ----------

    private fun guardarAnterior(g: Mat) {
        if (anterior !== g) anterior?.release()
        anterior = g
    }

    private fun nuevaClave(g: Mat, t: Double) {
        val encontrados = MatOfPoint()
        Imgproc.goodFeaturesToTrack(g, encontrados, 300, 0.01, 12.0)
        puntosClave = encontrados.toArray()
        puntosActuales = puntosClave
        tiempoClave = t
        rotacionClave = rotacion
        guardarAnterior(g)
    }

    private fun seguirFlujo(g: Mat, t: Double, anclado: Boolean) {
        val previa = anterior
        // Tras una pausa larga (app en segundo plano) no se sabe qué pasó: se empieza de nuevo
        val pausa = t - tiempoAnterior > 0.7
        tiempoAnterior = t
        if (previa == null || pausa || puntosActuales.size < 12 || previa.size() != g.size()) {
            nuevaClave(g, t)
            return
        }
        val siguientes = MatOfPoint2f()
        val estado = MatOfByte()
        Video.calcOpticalFlowPyrLK(
            previa, g, MatOfPoint2f(*puntosActuales), siguientes, estado, MatOfFloat(),
            Size(21.0, 21.0), 3
        )
        val seguidos = estado.toArray()
        val nuevos = siguientes.toArray()
        val validos = seguidos.indices.filter { seguidos[it].toInt() == 1 }
        val claves = puntosClave
        puntosClave = Array(validos.size) { claves[validos[it]] }
        puntosActuales = Array(validos.size) { nuevos[validos[it]] }
        guardarAnterior(g)

        val n = validos.size
        if (n < 12) {
            nuevaClave(g, t)
            return
        }
        val dt = t - tiempoClave
        val movimiento = mediana(DoubleArray(n) {
            hypot(puntosActuales[it].x - puntosClave[it].x, puntosActuales[it].y - puntosClave[it].y)
        })
        // Con poco movimiento la geometría es imprecisa: se espera a acumular más
        if (movimiento < 15 && dt < 1 && n >= 60) return
        if (movimiento >= 2) estimarMovimiento(dt, anclado)
        nuevaClave(g, t)
    }

    private fun rayo(p: Point) = doubleArrayOf((p.x - cx) / focal, (p.y - cy) / focal, 1.0)

    private fun estimarMovimiento(dt: Double, anclado: Boolean) {
        val n = puntosClave.size
        val r1 = Array(n) { rayo(puntosClave[it]) }
        val r2 = Array(n) { rayo(puntosActuales[it]) }

        // Si un giro explica todo el flujo, la persona giró en el sitio
        val (giro, errorGiro) = ajustarGiro(r1, r2)
        if (errorGiro < 1.5) {
            rotacion = rotacionClave * giro.traspuesta()
            return
        }

        val mascara = Mat()
        val esencial = Calib3d.findEssentialMat(
            MatOfPoint2f(*puntosClave), MatOfPoint2f(*puntosActuales), matrizCamara(focal, cx, cy),
            Calib3d.RANSAC, 0.999, 1.0, 1000, mascara
        )
        if (esencial.rows() != 3 || esencial.cols() != 3) return
        val buenos = (0 until n).filter { mascara.get(it, 0)[0] > 0 }
        if (buenos.size < 15) return

        val ra = Mat()
        val rb = Mat()
        val tr = Mat()
        Calib3d.decomposeEssentialMat(esencial, ra, rb, tr)
        // Entre dos imágenes cercanas el giro real es el menor de los dos
        val r = listOf(Rotacion(aDoubles(ra)), Rotacion(aDoubles(rb))).maxBy { it.traza }
        val direccion = aDoubles(tr)

        // Sentido del avance: los puntos deben quedar delante de la cámara
        val delante = buenos.count {
            val girado = r * r1[it]
            punto(cruz(r2[it], girado), cruz(r2[it], direccion)) < 0
        }
        val signo = if (delante * 2 < buenos.size) -1.0 else 1.0

        rotacion = rotacionClave * r.traspuesta()
        if (anclado) return

        val residuo = mediana(DoubleArray(n) { errorPx(r * r1[it], r2[it]) })
        if (residuo <= 2) return
        val mundo = rotacion * direccion
        val largo = hypot(mundo[0], mundo[2])
        if (largo < 0.3) return
        val paso = signo * velocidad * dt / largo
        posicion[0] = posicion[0] - mundo[0] * paso
        posicion[2] = posicion[2] - mundo[2] * paso
    }

    private fun errorPx(a: DoubleArray, b: DoubleArray): Double =
        if (a[2] < 0.1) 1000.0 else hypot(a[0] / a[2] - b[0], a[1] / a[2] - b[1]) * focal

    /** Rotación que mejor lleva los rayos [a] a [b] (Kabsch con pesos robustos) y su error en px. */
    private fun ajustarGiro(a: Array<DoubleArray>, b: Array<DoubleArray>): Pair<Rotacion, Double> {
        val n = a.size
        val pesos = DoubleArray(n) { 1.0 }
        val errores = DoubleArray(n)
        var r = Rotacion.IDENTIDAD
        repeat(5) {
            val h = DoubleArray(9)
            for (i in 0 until n) {
                val w = pesos[i] / (norma(a[i]) * norma(b[i]))
                for (f in 0..2) for (c in 0..2) h[3 * f + c] = h[3 * f + c] + w * b[i][f] * a[i][c]
            }
            val mh = Mat(3, 3, CvType.CV_64F)
            mh.put(0, 0, *h)
            val u = Mat()
            val vt = Mat()
            Core.SVDecomp(mh, Mat(), u, vt)
            val signo = if (Core.determinant(u) * Core.determinant(vt) < 0) -1.0 else 1.0
            val d = Rotacion(doubleArrayOf(1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, signo))
            r = Rotacion(aDoubles(u)) * d * Rotacion(aDoubles(vt))
            for (i in 0 until n) {
                errores[i] = errorPx(r * a[i], b[i])
                pesos[i] = 1 / (1 + errores[i] * errores[i])
            }
        }
        return Pair(r, mediana(errores))
    }

    private fun aDoubles(m: Mat): DoubleArray {
        val v = DoubleArray((m.total() * m.channels()).toInt())
        m.get(0, 0, v)
        return v
    }

    companion object {
        /** Lado mayor de la imagen donde se sigue el flujo. */
        const val LADO = 640.0

        /** Lado del cuadrado negro de los marcadores impresos. */
        const val LADO_MARCADOR_M = 0.15

        private const val LADO_MINIMO_PX = 24.0
        private const val VELOCIDAD_INICIAL = 1.0
        private const val DISTANCIA_CONFIABLE = 3.2
        private const val PASO_RUTA = 0.25f
    }
}
