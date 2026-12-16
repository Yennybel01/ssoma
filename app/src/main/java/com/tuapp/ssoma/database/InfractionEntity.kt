package com.tuapp.ssoma.database

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

object EstadoIncidencia {
    const val PENDIENTE = "pendiente"
    const val REVISADA = "revisada"

    /** La detección se equivocó: no cuenta como infracción. */
    const val DESCARTADA = "descartada"
}

@Entity(tableName = "infracciones", indices = [Index("ronda_id")])
data class InfractionEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Int = 0,

    @ColumnInfo(name = "track_id")
    val trackId: Int,

    @ColumnInfo(name = "tipo")
    val tipo: String,

    @ColumnInfo(name = "regla")
    val regla: String,

    @ColumnInfo(name = "fecha_hora")
    val fechaHora: String,

    @ColumnInfo(name = "hora")
    val hora: String,

    @ColumnInfo(name = "ronda_id")
    val rondaId: Int = 0,

    @ColumnInfo(name = "bbox_left")
    val bboxLeft: Float = 0f,

    @ColumnInfo(name = "bbox_top")
    val bboxTop: Float = 0f,

    @ColumnInfo(name = "bbox_right")
    val bboxRight: Float = 0f,

    @ColumnInfo(name = "bbox_bottom")
    val bboxBottom: Float = 0f,

    /** Número de persona dentro de la ronda (PersonaEntity.numero). 0 = sin identidad. */
    @ColumnInfo(name = "persona_id", defaultValue = "0")
    val personaId: Int = 0,

    /** Ruta del recorte JPG guardado como evidencia; vacío si no hay. */
    @ColumnInfo(name = "evidencia", defaultValue = "")
    val evidencia: String = "",

    /** Ver [EstadoIncidencia]. */
    @ColumnInfo(name = "estado", defaultValue = "pendiente")
    val estado: String = EstadoIncidencia.PENDIENTE,

    /** Nombre del marcador ArUco más cercano o, si no hay, el lugar de la ronda. */
    @ColumnInfo(name = "ubicacion", defaultValue = "")
    val ubicacion: String = "",

    /** Posición en el recorrido (PuntoRecorridoEntity.orden); -1 si no se conoce. */
    @ColumnInfo(name = "punto", defaultValue = "-1")
    val punto: Int = -1
)
