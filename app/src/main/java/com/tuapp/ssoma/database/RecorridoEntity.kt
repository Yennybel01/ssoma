package com.tuapp.ssoma.database

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/** Punto del camino estimado por la odometría, en metros desde el inicio de la ronda. */
@Entity(tableName = "puntos_recorrido", primaryKeys = ["ronda_id", "orden"])
data class PuntoRecorridoEntity(
    @ColumnInfo(name = "ronda_id")
    val rondaId: Int,

    @ColumnInfo(name = "orden")
    val orden: Int,

    /** Hacia la derecha de la dirección inicial. */
    @ColumnInfo(name = "x")
    val x: Float,

    /** Hacia adelante de la dirección inicial. */
    @ColumnInfo(name = "z")
    val z: Float
)

/** Marcador ArUco impreso y el lugar donde está pegado. */
@Entity(tableName = "marcadores")
data class MarcadorEntity(
    @PrimaryKey
    val id: Int,

    @ColumnInfo(name = "nombre")
    val nombre: String
)

@Dao
interface RecorridoDao {

    @Query("SELECT * FROM puntos_recorrido WHERE ronda_id = :rondaId ORDER BY orden")
    suspend fun getPuntos(rondaId: Int): List<PuntoRecorridoEntity>

    @Query("DELETE FROM puntos_recorrido WHERE ronda_id = :rondaId")
    suspend fun eliminarPuntos(rondaId: Int)

    @Insert
    suspend fun insertarPuntos(puntos: List<PuntoRecorridoEntity>)

    /** Se reemplaza entero porque al reconocer un marcador se corrigen los puntos anteriores. */
    @Transaction
    suspend fun reemplazar(rondaId: Int, puntos: List<PuntoRecorridoEntity>) {
        eliminarPuntos(rondaId)
        insertarPuntos(puntos)
    }

    @Query("SELECT * FROM marcadores ORDER BY id")
    fun observarMarcadores(): Flow<List<MarcadorEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun guardarMarcador(marcador: MarcadorEntity)

    @Query("DELETE FROM marcadores WHERE id = :id")
    suspend fun eliminarMarcador(id: Int)
}
