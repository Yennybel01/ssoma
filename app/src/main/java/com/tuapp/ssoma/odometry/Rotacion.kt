package com.tuapp.ssoma.odometry

import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Matriz 3x3 por filas. */
internal class Rotacion(val m: DoubleArray) {

    operator fun times(o: Rotacion): Rotacion = Rotacion(DoubleArray(9) { k ->
        val f = k / 3
        val c = k % 3
        m[3 * f] * o.m[c] + m[3 * f + 1] * o.m[3 + c] + m[3 * f + 2] * o.m[6 + c]
    })

    operator fun times(v: DoubleArray): DoubleArray = DoubleArray(3) { f ->
        m[3 * f] * v[0] + m[3 * f + 1] * v[1] + m[3 * f + 2] * v[2]
    }

    fun traspuesta(): Rotacion = Rotacion(DoubleArray(9) { m[3 * (it % 3) + it / 3] })

    val traza: Double get() = m[0] + m[4] + m[8]

    companion object {
        val IDENTIDAD = Rotacion(doubleArrayOf(1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0))

        /** Giro alrededor del eje vertical. */
        fun giro(a: Double): Rotacion = Rotacion(
            doubleArrayOf(cos(a), 0.0, sin(a), 0.0, 1.0, 0.0, -sin(a), 0.0, cos(a))
        )

        /**
         * Orientación inicial de la cámara a partir del sensor de gravedad, para que el plano del
         * mapa sea horizontal aunque el celular esté inclinado.
         * Cámara: x derecha, y abajo, z adelante. Dispositivo: x derecha, y arriba, z hacia el usuario.
         */
        fun desdeGravedad(g: FloatArray?): Rotacion {
            if (g == null || g.size < 3) return IDENTIDAD
            val n = sqrt((g[0] * g[0] + g[1] * g[1] + g[2] * g[2]).toDouble())
            if (n < 1.0) return IDENTIDAD
            val y = doubleArrayOf(-g[0] / n, g[1] / n, g[2] / n) // hacia abajo, en ejes de cámara
            val z = doubleArrayOf(-y[2] * y[0], -y[2] * y[1], 1 - y[2] * y[2])
            val nz = norma(z)
            if (nz < 0.2) return IDENTIDAD // apunta casi al piso o al techo
            for (i in 0..2) z[i] = z[i] / nz
            return Rotacion(cruz(y, z) + y + z)
        }
    }
}

internal fun norma(v: DoubleArray): Double = sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2])

internal fun punto(a: DoubleArray, b: DoubleArray): Double = a[0] * b[0] + a[1] * b[1] + a[2] * b[2]

internal fun cruz(a: DoubleArray, b: DoubleArray): DoubleArray = doubleArrayOf(
    a[1] * b[2] - a[2] * b[1],
    a[2] * b[0] - a[0] * b[2],
    a[0] * b[1] - a[1] * b[0]
)

internal fun mediana(v: DoubleArray): Double = if (v.isEmpty()) 0.0 else v.sortedArray()[v.size / 2]
