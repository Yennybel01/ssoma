package com.tuapp.ssoma.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query

@Dao
interface InfractionDao {

    @Insert
    suspend fun insert(infraction: InfractionEntity): Long

    @Query("SELECT * FROM infracciones WHERE ronda_id = :rondaId ORDER BY id DESC")
    suspend fun getInfraccionesByRonda(rondaId: Int): List<InfractionEntity>

    @Query("SELECT COUNT(*) FROM infracciones WHERE ronda_id = :rondaId")
    suspend fun countInfraccionesByRonda(rondaId: Int): Int

    @Query("DELETE FROM infracciones WHERE ronda_id = :rondaId")
    suspend fun deleteInfraccionesByRonda(rondaId: Int)
}