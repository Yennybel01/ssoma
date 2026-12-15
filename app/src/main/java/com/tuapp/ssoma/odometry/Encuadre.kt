package com.tuapp.ssoma.odometry

/** Lleva los metros del recorrido a un dibujo de [ancho] x [alto]. Lo usan la pantalla y el PDF. */
class Encuadre(puntos: List<PuntoMapa>, private val ancho: Float, private val alto: Float, margen: Float) {
    private val minX = puntos.minOfOrNull { it.x } ?: 0f
    private val maxX = puntos.maxOfOrNull { it.x } ?: 0f
    private val minZ = puntos.minOfOrNull { it.z } ?: 0f
    private val maxZ = puntos.maxOfOrNull { it.z } ?: 0f

    /** Píxeles por metro. Al menos 6 m a la vista, para no ampliar el temblor al empezar. */
    val escala: Float = minOf(
        (ancho - 2 * margen) / maxOf(maxX - minX, 6f),
        (alto - 2 * margen) / maxOf(maxZ - minZ, 6f)
    ).coerceAtLeast(0.01f)

    fun x(p: PuntoMapa): Float = ancho / 2 + (p.x - (minX + maxX) / 2) * escala

    /** Adelante es hacia arriba. */
    fun y(p: PuntoMapa): Float = alto / 2 - (p.z - (minZ + maxZ) / 2) * escala

    /** Metros por cuadro para que cada uno mida al menos [minimo]. */
    fun pasoCuadricula(minimo: Float): Int =
        intArrayOf(1, 2, 5, 10, 20, 50, 100, 200).firstOrNull { it * escala >= minimo } ?: 500
}
