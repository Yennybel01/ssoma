package com.tuapp.ssoma.recognition

import com.tuapp.ssoma.detection.PersonInfo

class TrabajadorConocido(
    val id: Int,
    val nombre: String,
    val codigo: String,
    val rostros: List<FloatArray>
)

/** Obtiene los descriptores del fotograma actual. Devuelve null si el recorte no sirve. */
interface ExtractorIdentidad {
    /** Descriptor corporal LMBN-n normalizado (L2). */
    fun cuerpo(persona: PersonInfo): FloatArray?

    /** Descriptor facial SFace normalizado (L2). */
    fun rostro(persona: PersonInfo): FloatArray?
}

sealed interface EventoIdentidad {
    data class NuevaPersona(val numero: Int) : EventoIdentidad
    data class Identificada(
        val numero: Int,
        val trabajador: TrabajadorConocido,
        val similitud: Float
    ) : EventoIdentidad
    /** [origen] era la misma persona que [destino]; [origen] deja de existir. */
    data class Fusion(val origen: Int, val destino: Int, val nombre: String) : EventoIdentidad
    /** El tracker saltó a otra persona. */
    data class CambioDePersona(val trackId: Int) : EventoIdentidad
}

/** Coseno entre descriptores ya normalizados. */
internal fun similitud(a: FloatArray, b: FloatArray): Float {
    if (a.size != b.size) return 0f
    var s = 0f
    for (i in a.indices) s += a[i] * b[i]
    return s
}

/** Mejor trabajador para un rostro, o null si ninguno supera el umbral con margen sobre el segundo. */
internal fun buscarTrabajador(
    rostro: FloatArray,
    trabajadores: List<TrabajadorConocido>,
    umbral: Float = UMBRAL_ROSTRO,
    margen: Float = 0.05f
): Pair<TrabajadorConocido, Float>? {
    val puntajes = trabajadores
        .filter { it.rostros.isNotEmpty() }
        .map { t -> t to t.rostros.maxOf { similitud(rostro, it) } }
        .sortedByDescending { it.second }
    val mejor = puntajes.firstOrNull() ?: return null
    if (mejor.second < umbral) return null
    val segundo = puntajes.getOrNull(1)?.second ?: -1f
    return if (mejor.second - segundo >= margen) mejor else null
}

/** OpenCV recomienda 0.363 para SFace; se sube un poco porque aquí un falso positivo acusa a alguien. */
const val UMBRAL_ROSTRO = 0.40f

/**
 * Une tracking, re-identificación y reconocimiento facial.
 *
 * track (tracker) -> persona (LMBN-n, estable en la ronda) -> trabajador (rostro, estable siempre)
 *
 * Para mantener la tasa de fotogramas ejecuta como máximo una inferencia corporal y una facial
 * por fotograma, repartiendo los turnos según cuánto lleva esperando cada persona.
 */
class IdentityManager(
    private val umbralReId: Float = 0.65f,
    private val margenReId: Float = 0.05f,
    private val umbralCambio: Float = 0.45f,
    private val umbralOtraPersona: Float = 0.30f,
    private val intentosReId: Int = 3,
    private val maxFotogramasSinIdentidad: Int = 20,
    private val refrescoReId: Int = 10,
    private val intervaloRostro: Int = 4,
    private val votosRostro: Int = 2,
    private val maxPrototipos: Int = 6
) {
    private class Persona(val numero: Int) {
        val prototipos = mutableListOf<FloatArray>()
        var trabajador: TrabajadorConocido? = null

        fun parecido(e: FloatArray): Float = prototipos.maxOfOrNull { similitud(it, e) } ?: 0f
    }

    private class EstadoTrack(val trackId: Int) {
        var persona: Persona? = null
        var fotogramas = 0
        var ultimoReId = -1000
        var ultimoRostro = -1000
        val pendientes = mutableListOf<FloatArray>()
        var alertasCambio = 0
        /** Estuvo tapada: al reaparecer podría ser otra persona, así que se revisa pronto. */
        var revisarPronto = false
        val votos = mutableMapOf<Int, Int>()
        var rostrosAjenos = 0
        /** El rostro se verificó en este mismo track, no heredado por la ropa. */
        var rostroConfirmado = false
        /** El rostro lo unió a una persona que vestía distinto: hay que aprender su ropa actual. */
        var aprenderRopa = false

        fun soltar() {
            persona = null
            fotogramas = 0
            pendientes.clear()
            alertasCambio = 0
            revisarPronto = false
            votos.clear()
            rostrosAjenos = 0
            rostroConfirmado = false
            aprenderRopa = false
        }
    }

    private val personas = mutableMapOf<Int, Persona>()
    private val estados = mutableMapOf<Int, EstadoTrack>()
    private var trabajadores: List<TrabajadorConocido> = emptyList()
    private var siguienteNumero = 1
    private var nFrame = 0

    fun actualizarTrabajadores(lista: List<TrabajadorConocido>) {
        trabajadores = lista
    }

    /** Devuelve las personas con su identidad y los cambios que hay que guardar. */
    fun procesar(
        visibles: List<PersonInfo>,
        idsVivos: Set<Int>,
        extractor: ExtractorIdentidad
    ): Pair<List<PersonInfo>, List<EventoIdentidad>> {
        nFrame++
        estados.keys.retainAll(idsVivos)
        val eventos = mutableListOf<EventoIdentidad>()
        val pares = visibles.map { it to estados.getOrPut(it.trackId) { EstadoTrack(it.trackId) } }
        pares.forEach { it.second.fotogramas++ }

        pasoCuerpo(pares, extractor, eventos)
        pasoRostro(pares, extractor, eventos)

        // Nunca se pudo recortar bien: recibe número igual, para no perder sus infracciones
        for ((_, estado) in pares) {
            if (estado.persona == null && estado.fotogramas >= maxFotogramasSinIdentidad) {
                crearPersona(estado, eventos)
            }
        }

        val resultado = pares.map { (info, estado) ->
            info.copy(
                personaId = estado.persona?.numero,
                nombre = estado.persona?.trabajador?.nombre
            )
        }
        return resultado to eventos
    }

    // ---------- Re-identificación corporal ----------

    private fun pasoCuerpo(
        pares: List<Pair<PersonInfo, EstadoTrack>>,
        extractor: ExtractorIdentidad,
        eventos: MutableList<EventoIdentidad>
    ) {
        // 1 o más: ya le toca. Quien no tiene identidad espera un solo fotograma
        fun urgencia(e: EstadoTrack): Float {
            val espera = when {
                e.persona == null -> 1
                e.alertasCambio > 0 || e.revisarPronto -> 3
                else -> refrescoReId
            }
            return (nFrame - e.ultimoReId) / espera.toFloat()
        }

        val candidatos = pares.map { Triple(it.first, it.second, urgencia(it.second)) }
            .filter { it.third >= 1f }
            .sortedByDescending { it.third }

        // Descartar un recorte no cuesta: se sigue con el siguiente hasta usar el turno
        for ((info, estado, _) in candidatos) {
            val descriptor = extractor.cuerpo(info)
            if (descriptor == null) {
                estado.revisarPronto = true
                continue
            }
            estado.ultimoReId = nFrame
            estado.revisarPronto = false
            usarDescriptor(estado, descriptor, eventos)
            return
        }
    }

    private fun usarDescriptor(
        estado: EstadoTrack,
        descriptor: FloatArray,
        eventos: MutableList<EventoIdentidad>
    ) {
        val persona = estado.persona

        if (persona != null) {
            verificarContinuidad(estado, persona, descriptor, eventos)
            return
        }

        estado.pendientes += descriptor
        val coincidencia = buscarPersona(descriptor, estado)
        if (coincidencia != null) {
            estado.persona = coincidencia
            estado.pendientes.forEach { aprender(coincidencia, it) }
            estado.pendientes.clear()
        } else if (estado.pendientes.size >= intentosReId) {
            crearPersona(estado, eventos)
        }
    }

    private fun verificarContinuidad(
        estado: EstadoTrack,
        persona: Persona,
        descriptor: FloatArray,
        eventos: MutableList<EventoIdentidad>
    ) {
        if (estado.aprenderRopa) {
            estado.aprenderRopa = false
            guardar(persona, descriptor)
            return
        }
        val parecido = persona.parecido(descriptor)
        if (persona.prototipos.isEmpty() || parecido >= umbralCambio) {
            estado.alertasCambio = 0
            aprender(persona, descriptor)
            return
        }
        // Una medida baja puede ser una oclusión; dos seguidas, o una muy baja, son un cruce de IDs
        estado.alertasCambio += if (parecido < umbralOtraPersona) 2 else 1
        if (estado.alertasCambio >= 2) {
            estado.soltar()
            eventos += EventoIdentidad.CambioDePersona(estado.trackId)
        }
    }

    /** Busca entre las personas que ahora mismo no están en otro track vivo. */
    private fun buscarPersona(descriptor: FloatArray, estado: EstadoTrack): Persona? {
        val ocupadas = personasDeOtros(estado)
        val puntajes = personas.values
            .filter { it.numero !in ocupadas }
            .map { it to it.parecido(descriptor) }
            .sortedByDescending { it.second }
        val mejor = puntajes.firstOrNull() ?: return null
        val segundo = puntajes.getOrNull(1)?.second ?: -1f
        return mejor.first.takeIf {
            mejor.second >= umbralReId && mejor.second - segundo >= margenReId
        }
    }

    private fun personasDeOtros(estado: EstadoTrack): Set<Int> =
        estados.values.filter { it !== estado }.mapNotNullTo(mutableSetOf()) { it.persona?.numero }

    /** Guarda vistas distintas (frente, espalda, perfil) y evita acumular copias casi iguales. */
    private fun aprender(persona: Persona, descriptor: FloatArray) {
        if (persona.prototipos.isNotEmpty() && persona.parecido(descriptor) !in 0.60f..0.85f) return
        guardar(persona, descriptor)
    }

    private fun guardar(persona: Persona, descriptor: FloatArray) {
        if (persona.prototipos.size >= maxPrototipos) persona.prototipos.removeAt(1)
        persona.prototipos += descriptor
    }

    private fun crearPersona(estado: EstadoTrack, eventos: MutableList<EventoIdentidad>): Persona {
        val persona = Persona(siguienteNumero++)
        personas[persona.numero] = persona
        estado.pendientes.forEach { aprender(persona, it) }
        estado.pendientes.clear()
        estado.persona = persona
        eventos += EventoIdentidad.NuevaPersona(persona.numero)
        return persona
    }

    // ---------- Reconocimiento facial ----------

    private fun pasoRostro(
        pares: List<Pair<PersonInfo, EstadoTrack>>,
        extractor: ExtractorIdentidad,
        eventos: MutableList<EventoIdentidad>
    ) {
        if (trabajadores.isEmpty()) return
        val (info, estado) = pares
            .filter { (_, e) ->
                e.persona != null && !e.rostroConfirmado && nFrame - e.ultimoRostro >= intervaloRostro
            }
            .minByOrNull { it.second.ultimoRostro }
            ?: return

        estado.ultimoRostro = nFrame
        val rostro = extractor.rostro(info) ?: return
        val persona = estado.persona ?: return
        val encontrado = buscarTrabajador(rostro, trabajadores)

        if (encontrado == null) {
            // La ropa coincidió con un trabajador, pero la cara claramente no es la suya
            val heredado = persona.trabajador ?: return
            val parecido = heredado.rostros.maxOfOrNull { similitud(it, rostro) } ?: 0f
            if (parecido < 0.25f && ++estado.rostrosAjenos >= 3) separar(estado, eventos)
            return
        }

        val (trabajador, puntaje) = encontrado
        val votos = (estado.votos[trabajador.id] ?: 0) + 1
        estado.votos.keys.retainAll(setOf(trabajador.id)) // los votos deben ser seguidos
        estado.votos[trabajador.id] = votos
        if (votos >= votosRostro) confirmar(estado, trabajador, puntaje, eventos)
    }

    private fun confirmar(
        estado: EstadoTrack,
        trabajador: TrabajadorConocido,
        puntaje: Float,
        eventos: MutableList<EventoIdentidad>
    ) {
        var actual = estado.persona ?: return
        if (actual.trabajador?.id == trabajador.id) {
            estado.rostroConfirmado = true
            return
        }

        val existente = personas.values.firstOrNull { it.trabajador?.id == trabajador.id }
        if (existente != null && existente.numero in personasDeOtros(estado)) {
            // Ese trabajador ya está en pantalla en otro track: no puede estar dos veces
            estado.votos.clear()
            return
        }

        if (actual.trabajador != null) {
            // La ropa lo asoció a otro trabajador; el rostro manda
            separar(estado, eventos, existente)
            actual = estado.persona ?: return
        } else if (existente != null) {
            personas.remove(actual.numero)
            estado.persona = existente
            eventos += EventoIdentidad.Fusion(actual.numero, existente.numero, trabajador.nombre)
        }

        estado.rostroConfirmado = true
        if (existente != null) {
            estado.aprenderRopa = true
        } else {
            actual.trabajador = trabajador
            eventos += EventoIdentidad.Identificada(actual.numero, trabajador, puntaje)
        }
    }

    /** Quita al track la persona que heredó por la ropa y le da otra ([destino] o una nueva). */
    private fun separar(
        estado: EstadoTrack,
        eventos: MutableList<EventoIdentidad>,
        destino: Persona? = null
    ) {
        estado.soltar()
        eventos += EventoIdentidad.CambioDePersona(estado.trackId)
        if (destino != null) estado.persona = destino else crearPersona(estado, eventos)
    }

    fun reset() {
        personas.clear()
        estados.clear()
        siguienteNumero = 1
        nFrame = 0
    }
}
