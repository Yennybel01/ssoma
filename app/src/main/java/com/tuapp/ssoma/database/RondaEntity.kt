package com.tuapp.ssoma.database

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/** Comienzo de [RondaEntity.fuente] cuando se analizó un video guardado. */
const val FUENTE_VIDEO = "Video"

/** El video no tiene recorrido: no se conocen la cámara ni la inclinación con que se grabó. */
val RondaEntity.esVideo: Boolean get() = fuente.startsWith(FUENTE_VIDEO)

@Entity(tableName = "rondas")
data class RondaEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Int = 0,

    @ColumnInfo(name = "fecha_inicio")
    val fechaInicio: String = "",

    /** Vacío mientras la ronda está abierta. */
    @ColumnInfo(name = "fecha_fin")
    val fechaFin: String = "",

    @ColumnInfo(name = "duracion_seg")
    val duracionSeg: Float = 0f,

    @ColumnInfo(name = "total_infracciones")
    val totalInfracciones: Int = 0,

    @ColumnInfo(name = "fuente")
    val fuente: String = "",

    @ColumnInfo(name = "total_personas", defaultValue = "0")
    val totalPersonas: Int = 0,

    @ColumnInfo(name = "reporte_path", defaultValue = "")
    val reportePath: String = "",

    @ColumnInfo(name = "lugar", defaultValue = "")
    val lugar: String = "",

    @ColumnInfo(name = "supervisor", defaultValue = "")
    val supervisor: String = "",

    @ColumnInfo(name = "distancia_m", defaultValue = "0")
    val distanciaM: Float = 0f
)
