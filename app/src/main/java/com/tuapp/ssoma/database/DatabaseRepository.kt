package com.tuapp.ssoma.database

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class DatabaseRepository(private val context: Context) {

    private val db = AppDatabase.getDatabase(context)
    private val infractionDao = db.infractionDao()
    private val rondaDao = db.rondaDao()

    private val scope = CoroutineScope(Dispatchers.IO)

    // ---------- Rondas ----------

    suspend fun crearRonda(fechaInicio: String, fuente: String): Long {
        val ronda = RondaEntity(
            fechaInicio = fechaInicio,
            fuente = fuente
        )
        return rondaDao.insert(ronda)
    }

    suspend fun finalizarRonda(rondaId: Int, fechaFin: String, duracionSeg: Float, totalInfracciones: Int) {
        rondaDao.updateRonda(rondaId, fechaFin, duracionSeg, totalInfracciones)
    }

    suspend fun getUltimaRonda(): RondaEntity? {
        return rondaDao.getUltimaRonda()
    }

    // ---------- Infracciones ----------

    suspend fun insertarInfracion(trackId: Int, tipo: String, regla: String,
                                   fechaHora: String, hora: String, rondaId: Int,
                                   bboxLeft: Float = 0f, bboxTop: Float = 0f,
                                   bboxRight: Float = 0f, bboxBottom: Float = 0f): Long {
        val inf = InfractionEntity(
            trackId = trackId,
            tipo = tipo,
            regla = regla,
            fechaHora = fechaHora,
            hora = hora,
            rondaId = rondaId,
            bboxLeft = bboxLeft,
            bboxTop = bboxTop,
            bboxRight = bboxRight,
            bboxBottom = bboxBottom
        )
        return infractionDao.insert(inf)
    }

    suspend fun getInfraccionesDeRonda(rondaId: Int): List<InfractionEntity> {
        return infractionDao.getInfraccionesByRonda(rondaId)
    }

    suspend fun contarInfraccionesDeRonda(rondaId: Int): Int {
        return infractionDao.countInfraccionesByRonda(rondaId)
    }

    // ---------- Métodos en background (para llamar desde UI) ----------

    fun crearRondaAsync(fechaInicio: String, fuente: String, callback: (Long) -> Unit) {
        scope.launch {
            val id = crearRonda(fechaInicio, fuente)
            withContext(Dispatchers.Main) { callback(id) }
        }
    }

    fun finalizarRondaAsync(rondaId: Int, fechaFin: String, duracionSeg: Float, totalInfracciones: Int, callback: () -> Unit) {
        scope.launch {
            finalizarRonda(rondaId, fechaFin, duracionSeg, totalInfracciones)
            withContext(Dispatchers.Main) { callback() }
        }
    }

    fun insertarInfracionAsync(trackId: Int, tipo: String, regla: String,
                                fechaHora: String, hora: String, rondaId: Int,
                                callback: (Long) -> Unit) {
        scope.launch {
            val id = infractionDao.insert(InfractionEntity(
                trackId = trackId,
                tipo = tipo,
                regla = regla,
                fechaHora = fechaHora,
                hora = hora,
                rondaId = rondaId
            ))
            withContext(Dispatchers.Main) { callback(id) }
        }
    }

    fun getInfraccionesDeRondaAsync(rondaId: Int, callback: (List<InfractionEntity>) -> Unit) {
        scope.launch {
            val infracciones = infractionDao.getInfraccionesByRonda(rondaId)
            withContext(Dispatchers.Main) { callback(infracciones) }
        }
    }

    fun contarInfraccionesDeRondaAsync(rondaId: Int, callback: (Int) -> Unit) {
        scope.launch {
            val count = infractionDao.countInfraccionesByRonda(rondaId)
            withContext(Dispatchers.Main) { callback(count) }
        }
    }
}