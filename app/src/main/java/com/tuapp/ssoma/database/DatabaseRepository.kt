package com.tuapp.ssoma.database

import android.content.Context
import android.util.Log
import androidx.room.withTransaction
import com.tuapp.ssoma.recognition.TrabajadorConocido
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.math.hypot

class DatabaseRepository private constructor(context: Context) {

    private val db = AppDatabase.getDatabase(context)
    private val infractionDao = db.infractionDao()
    private val rondaDao = db.rondaDao()
    private val personaDao = db.personaDao()
    private val trabajadorDao = db.trabajadorDao()
    private val recorridoDao = db.recorridoDao()

    /**
     * Las escrituras que llegan desde el hilo de la cámara se ejecutan una por una y en orden:
     * así una fusión de personas nunca se adelanta al insert que la precede, y finalizar una
     * ronda espera a que se guarden todas sus infracciones.
     */
    private val cola = Channel<suspend () -> Unit>(Channel.UNLIMITED)

    init {
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            for (tarea in cola) {
                try {
                    tarea()
                } catch (e: Exception) {
                    Log.e(TAG, "Error al escribir en la base de datos", e)
                }
            }
        }
    }

    /** Espera a que termine todo lo encolado hasta este momento. */
    private suspend fun vaciarCola() {
        val listo = CompletableDeferred<Unit>()
        cola.send { listo.complete(Unit) }
        listo.await()
    }

    // ---------- Rondas ----------

    val rondasFinalizadas: Flow<List<RondaEntity>> = rondaDao.observarFinalizadas()

    suspend fun crearRonda(ronda: RondaEntity): Int = rondaDao.insert(ronda).toInt()

    /** Cierra la ronda calculando los totales desde la base de datos y la devuelve actualizada. */
    suspend fun finalizarRonda(rondaId: Int, fechaFin: String, duracionSeg: Float): RondaEntity? {
        vaciarCola()
        val distancia = recorridoDao.getPuntos(rondaId)
            .zipWithNext { a, b -> hypot(b.x - a.x, b.z - a.z) }
            .sum()
        rondaDao.finalizar(
            id = rondaId,
            fechaFin = fechaFin,
            duracionSeg = duracionSeg,
            totalInfracciones = infractionDao.countInfraccionesByRonda(rondaId),
            totalPersonas = personaDao.contar(rondaId),
            distanciaM = distancia
        )
        return rondaDao.getRondaById(rondaId)
    }

    suspend fun getRonda(rondaId: Int): RondaEntity? = rondaDao.getRondaById(rondaId)

    suspend fun getRondasAbiertas(): List<RondaEntity> = rondaDao.getAbiertas()

    suspend fun guardarReporte(rondaId: Int, path: String) = rondaDao.guardarReporte(rondaId, path)

    // ---------- Infracciones ----------

    suspend fun getInfraccionesDeRonda(rondaId: Int): List<InfractionEntity> =
        infractionDao.getInfraccionesByRonda(rondaId)

    suspend fun ultimaInfraccion(rondaId: Int): String? = infractionDao.ultimaFechaDeRonda(rondaId)

    fun guardarInfraccion(infraccion: InfractionEntity) {
        cola.trySend { infractionDao.insert(infraccion) }
    }

    val incidenciasPendientes: Flow<List<IncidenciaDetalle>> = infractionDao.observarPendientes()

    fun incidencia(id: Int): Flow<IncidenciaDetalle?> = infractionDao.observarDetalle(id)

    fun incidenciasDeRonda(rondaId: Int): Flow<List<IncidenciaDetalle>> =
        infractionDao.observarDeRonda(rondaId)

    suspend fun cambiarEstado(infraccionId: Int, estado: String) {
        infractionDao.cambiarEstado(infraccionId, estado)
        rondaDao.actualizarPorInfraccion(infraccionId)
    }

    // ---------- Recorrido (odometría) ----------

    suspend fun getRecorrido(rondaId: Int): List<PuntoRecorridoEntity> = recorridoDao.getPuntos(rondaId)

    fun guardarRecorrido(rondaId: Int, puntos: List<PuntoRecorridoEntity>) {
        cola.trySend { recorridoDao.reemplazar(rondaId, puntos) }
    }

    val marcadores: Flow<List<MarcadorEntity>> = recorridoDao.observarMarcadores()

    suspend fun guardarMarcador(marcador: MarcadorEntity) = recorridoDao.guardarMarcador(marcador)

    suspend fun eliminarMarcador(id: Int) = recorridoDao.eliminarMarcador(id)

    // ---------- Personas (re-identificación) ----------

    suspend fun getPersonasDeRonda(rondaId: Int): List<PersonaEntity> = personaDao.getByRonda(rondaId)

    fun guardarPersona(persona: PersonaEntity) {
        cola.trySend { personaDao.insert(persona) }
    }

    fun identificarPersona(rondaId: Int, numero: Int, trabajador: TrabajadorConocido, similitud: Float) {
        cola.trySend {
            personaDao.identificar(
                rondaId, numero, trabajador.id, trabajador.nombre, trabajador.codigo, similitud
            )
        }
    }

    /** [origen] resultó ser la misma persona que [destino]. */
    fun fusionarPersonas(rondaId: Int, origen: Int, destino: Int) {
        cola.trySend {
            db.withTransaction {
                infractionDao.eliminarDuplicadas(rondaId, origen, destino)
                infractionDao.reasignarPersona(rondaId, origen, destino)
                personaDao.eliminar(rondaId, origen)
            }
        }
    }

    // ---------- Trabajadores (reconocimiento facial) ----------

    val trabajadores: Flow<List<TrabajadorEntity>> = trabajadorDao.observarTodos()

    /** Trabajadores con sus descriptores faciales; se emite de nuevo al registrar o eliminar. */
    val trabajadoresConocidos: Flow<List<TrabajadorConocido>> = trabajadores.map { lista ->
        val rostros = trabajadorDao.getRostros().groupBy { it.trabajadorId }
        lista.map { t ->
            TrabajadorConocido(
                id = t.id,
                nombre = t.nombre,
                codigo = t.codigo,
                rostros = rostros[t.id].orEmpty().map { it.embedding.aFloats() }
            )
        }
    }

    suspend fun existeCodigo(codigo: String): Boolean = trabajadorDao.contarPorCodigo(codigo) > 0

    suspend fun registrarTrabajador(trabajador: TrabajadorEntity, rostros: List<FloatArray>) {
        db.withTransaction {
            val id = trabajadorDao.insert(trabajador).toInt()
            trabajadorDao.insertRostros(
                rostros.map { RostroEntity(trabajadorId = id, embedding = it.aBytes()) }
            )
        }
    }

    suspend fun eliminarTrabajador(id: Int) = trabajadorDao.eliminar(id)

    companion object {
        private const val TAG = "DatabaseRepository"

        @Volatile private var instance: DatabaseRepository? = null

        fun getInstance(context: Context): DatabaseRepository =
            instance ?: synchronized(this) {
                instance ?: DatabaseRepository(context.applicationContext).also { instance = it }
            }
    }
}
