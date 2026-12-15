package com.tuapp.ssoma.database

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "infracciones")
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
    val bboxBottom: Float = 0f
)