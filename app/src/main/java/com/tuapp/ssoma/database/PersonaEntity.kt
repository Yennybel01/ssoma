package com.tuapp.ssoma.database

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Persona vista en una ronda. `numero` lo asigna la re-identificación y se mantiene aunque
 * la persona salga de cámara y vuelva a entrar (el trackId, en cambio, sí cambia).
 */
@Entity(
    tableName = "personas",
    indices = [Index(value = ["ronda_id", "numero"], unique = true)]
)
data class PersonaEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Int = 0,

    @ColumnInfo(name = "ronda_id")
    val rondaId: Int,

    @ColumnInfo(name = "numero")
    val numero: Int,

    /** Trabajador reconocido por el rostro; null si no se reconoció. */
    @ColumnInfo(name = "trabajador_id")
    val trabajadorId: Int? = null,

    /** Copia del nombre y código: el reporte sigue siendo válido si se elimina al trabajador. */
    @ColumnInfo(name = "nombre", defaultValue = "")
    val nombre: String = "",

    @ColumnInfo(name = "codigo", defaultValue = "")
    val codigo: String = "",

    @ColumnInfo(name = "similitud_rostro", defaultValue = "0")
    val similitudRostro: Float = 0f,

    @ColumnInfo(name = "primera_vez")
    val primeraVez: String
)
