package com.tuapp.ssoma.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface TrabajadorDao {

    @Insert
    suspend fun insert(trabajador: TrabajadorEntity): Long

    @Insert
    suspend fun insertRostros(rostros: List<RostroEntity>)

    @Query("SELECT * FROM trabajadores ORDER BY nombre")
    fun observarTodos(): Flow<List<TrabajadorEntity>>

    @Query("SELECT COUNT(*) FROM trabajadores WHERE codigo = :codigo")
    suspend fun contarPorCodigo(codigo: String): Int

    @Query("SELECT * FROM rostros")
    suspend fun getRostros(): List<RostroEntity>

    /** Los rostros se eliminan en cascada. */
    @Query("DELETE FROM trabajadores WHERE id = :id")
    suspend fun eliminar(id: Int)
}
