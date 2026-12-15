package com.tuapp.ssoma.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface PersonaDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(persona: PersonaEntity): Long

    @Query("SELECT * FROM personas WHERE ronda_id = :rondaId ORDER BY numero")
    suspend fun getByRonda(rondaId: Int): List<PersonaEntity>

    @Query("SELECT COUNT(*) FROM personas WHERE ronda_id = :rondaId")
    suspend fun contar(rondaId: Int): Int

    @Query(
        "UPDATE personas SET trabajador_id = :trabajadorId, nombre = :nombre, codigo = :codigo, " +
            "similitud_rostro = :similitud WHERE ronda_id = :rondaId AND numero = :numero"
    )
    suspend fun identificar(
        rondaId: Int,
        numero: Int,
        trabajadorId: Int,
        nombre: String,
        codigo: String,
        similitud: Float
    )

    @Query("DELETE FROM personas WHERE ronda_id = :rondaId AND numero = :numero")
    suspend fun eliminar(rondaId: Int, numero: Int)
}
