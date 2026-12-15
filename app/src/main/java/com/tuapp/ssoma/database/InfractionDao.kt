package com.tuapp.ssoma.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query

@Dao
interface InfractionDao {

    @Insert
    suspend fun insert(infraction: InfractionEntity): Long

    @Query("SELECT * FROM infracciones WHERE ronda_id = :rondaId ORDER BY id ASC")
    suspend fun getInfraccionesByRonda(rondaId: Int): List<InfractionEntity>

    @Query("SELECT COUNT(*) FROM infracciones WHERE ronda_id = :rondaId")
    suspend fun countInfraccionesByRonda(rondaId: Int): Int

    @Query("SELECT MAX(fecha_hora) FROM infracciones WHERE ronda_id = :rondaId")
    suspend fun ultimaFechaDeRonda(rondaId: Int): String?

    @Query("DELETE FROM infracciones WHERE ronda_id = :rondaId")
    suspend fun deleteInfraccionesByRonda(rondaId: Int)

    /** Infracciones de [origen] cuyo tipo ya existe en [destino] (quedarían duplicadas al fusionar). */
    @Query(
        "DELETE FROM infracciones WHERE ronda_id = :rondaId AND persona_id = :origen AND tipo IN " +
            "(SELECT tipo FROM infracciones WHERE ronda_id = :rondaId AND persona_id = :destino)"
    )
    suspend fun eliminarDuplicadas(rondaId: Int, origen: Int, destino: Int)

    @Query("UPDATE infracciones SET persona_id = :destino WHERE ronda_id = :rondaId AND persona_id = :origen")
    suspend fun reasignarPersona(rondaId: Int, origen: Int, destino: Int)
}
