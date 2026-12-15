package com.tuapp.ssoma.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query

@Dao
interface RondaDao {

    @Insert
    suspend fun insert(ronda: RondaEntity): Long

    @Query("SELECT * FROM rondas ORDER BY id DESC LIMIT 1")
    suspend fun getUltimaRonda(): RondaEntity?

    @Query("SELECT * FROM rondas WHERE id = :id")
    suspend fun getRondaById(id: Int): RondaEntity?

    @Query("UPDATE rondas SET fecha_fin = :fechaFin, duracion_seg = :duracionSeg, total_infracciones = :totalInfracciones WHERE id = :id")
    suspend fun updateRonda(id: Int, fechaFin: String, duracionSeg: Float, totalInfracciones: Int)
}