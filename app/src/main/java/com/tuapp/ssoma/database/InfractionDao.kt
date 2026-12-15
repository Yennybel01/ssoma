package com.tuapp.ssoma.database

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/** Infracción con los datos de la persona, lista para mostrar. */
data class IncidenciaDetalle(
    @Embedded val infraccion: InfractionEntity,
    @ColumnInfo(name = "persona_nombre") val nombre: String?,
    @ColumnInfo(name = "persona_codigo") val codigo: String?
) {
    val persona: String
        get() = nombre?.takeIf { it.isNotEmpty() } ?: "Trabajador ID %02d".format(infraccion.personaId)

    val tipo: String
        get() = infraccion.tipo.replaceFirstChar { it.uppercase() }
}

@Dao
interface InfractionDao {

    @Insert
    suspend fun insert(infraction: InfractionEntity): Long

    @Query("SELECT * FROM infracciones WHERE ronda_id = :rondaId ORDER BY id ASC")
    suspend fun getInfraccionesByRonda(rondaId: Int): List<InfractionEntity>

    @Query(
        "SELECT i.*, p.nombre AS persona_nombre, p.codigo AS persona_codigo FROM infracciones i " +
            "LEFT JOIN personas p ON p.ronda_id = i.ronda_id AND p.numero = i.persona_id WHERE i.id = :id"
    )
    fun observarDetalle(id: Int): Flow<IncidenciaDetalle?>

    @Query(
        "SELECT i.*, p.nombre AS persona_nombre, p.codigo AS persona_codigo FROM infracciones i " +
            "LEFT JOIN personas p ON p.ronda_id = i.ronda_id AND p.numero = i.persona_id " +
            "WHERE i.ronda_id = :rondaId AND i.estado != 'descartada' ORDER BY i.id"
    )
    fun observarDeRonda(rondaId: Int): Flow<List<IncidenciaDetalle>>

    @Query(
        "SELECT i.*, p.nombre AS persona_nombre, p.codigo AS persona_codigo FROM infracciones i " +
            "LEFT JOIN personas p ON p.ronda_id = i.ronda_id AND p.numero = i.persona_id " +
            "WHERE i.estado = 'pendiente' ORDER BY i.id DESC"
    )
    fun observarPendientes(): Flow<List<IncidenciaDetalle>>

    @Query("UPDATE infracciones SET estado = :estado WHERE id = :id")
    suspend fun cambiarEstado(id: Int, estado: String)

    @Query("SELECT COUNT(*) FROM infracciones WHERE ronda_id = :rondaId AND estado != 'descartada'")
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
