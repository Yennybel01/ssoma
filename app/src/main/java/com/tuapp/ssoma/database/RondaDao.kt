package com.tuapp.ssoma.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface RondaDao {

    @Insert
    suspend fun insert(ronda: RondaEntity): Long

    @Query("SELECT * FROM rondas WHERE id = :id")
    suspend fun getRondaById(id: Int): RondaEntity?

    @Query("SELECT * FROM rondas WHERE fecha_fin != '' ORDER BY id DESC")
    fun observarFinalizadas(): Flow<List<RondaEntity>>

    @Query("SELECT * FROM rondas WHERE fecha_fin = ''")
    suspend fun getAbiertas(): List<RondaEntity>

    @Query(
        "UPDATE rondas SET fecha_fin = :fechaFin, duracion_seg = :duracionSeg, " +
            "total_infracciones = :totalInfracciones, total_personas = :totalPersonas WHERE id = :id"
    )
    suspend fun finalizar(
        id: Int,
        fechaFin: String,
        duracionSeg: Float,
        totalInfracciones: Int,
        totalPersonas: Int
    )

    @Query("UPDATE rondas SET reporte_path = :path WHERE id = :id")
    suspend fun guardarReporte(id: Int, path: String)
}
