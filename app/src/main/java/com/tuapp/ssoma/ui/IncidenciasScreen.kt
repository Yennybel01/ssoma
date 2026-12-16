package com.tuapp.ssoma.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tuapp.ssoma.Fechas
import com.tuapp.ssoma.R
import com.tuapp.ssoma.database.EstadoIncidencia
import com.tuapp.ssoma.database.IncidenciaDetalle
import com.tuapp.ssoma.detection.ComplianceEvaluator
import com.tuapp.ssoma.detection.DetectionViewModel
import com.tuapp.ssoma.ui.theme.Marino
import com.tuapp.ssoma.ui.theme.Rojo
import com.tuapp.ssoma.ui.theme.TintaSuave
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Incidencias de todas las rondas que faltan revisar. */
@Composable
fun IncidenciasScreen(
    viewModel: DetectionViewModel,
    onVolver: () -> Unit,
    onIncidencia: (Int) -> Unit
) {
    val pendientes by viewModel.pendientes.collectAsState()

    Column(Modifier.fillMaxSize()) {
        BarraSuperior("Incidencias abiertas", onVolver)
        if (pendientes.isEmpty()) {
            MensajeVacio("No hay incidencias por revisar.")
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(pendientes, key = { it.infraccion.id }) { incidencia ->
                    FilaIncidencia(incidencia) { onIncidencia(incidencia.infraccion.id) }
                }
            }
        }
    }
}

/** Detalle de una incidencia, donde el supervisor confirma o descarta la detección. */
@Composable
fun IncidenciaScreen(viewModel: DetectionViewModel, id: Int, onVolver: () -> Unit) {
    // null mientras carga; lista vacía si ya no existe
    val flujo: Flow<List<IncidenciaDetalle>?> = remember(id) {
        viewModel.incidencia(id).map { listOfNotNull(it) }
    }
    val resultado by flujo.collectAsState(initial = null)
    val incidencia = resultado?.firstOrNull()

    Column(Modifier.fillMaxSize()) {
        BarraSuperior("Detalle de incidencia", onVolver)
        if (incidencia != null) {
            Detalle(incidencia) { viewModel.cambiarEstado(id, it) }
        } else if (resultado != null) {
            MensajeVacio("Esta incidencia ya no existe: se unió con otra de la misma persona.")
        }
    }
}

@Composable
private fun Detalle(incidencia: IncidenciaDetalle, onEstado: (String) -> Unit) {
    val dato = incidencia.infraccion
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Tarjeta(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Evidencia(
                    dato.evidencia,
                    Modifier
                        .fillMaxWidth()
                        .height(300.dp)
                )
                Dato("Evidencia fotográfica") {
                    IconoRecurso(R.drawable.ic_camara, null, Marino, Modifier.size(22.dp))
                }
            }
        }
        EtiquetaEstado(dato.estado)
        Tarjeta(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Dato(incidencia.persona, destacado = true) {
                    Icon(Icons.Default.Person, null, tint = Marino)
                }
                incidencia.codigo?.takeIf { it.isNotEmpty() }?.let { codigo ->
                    Text("DNI o código: $codigo", Modifier.padding(start = 34.dp), color = TintaSuave)
                }
                Dato("Tipo: ${incidencia.tipo}") { Icon(Icons.Default.Warning, null, tint = Rojo) }
                Dato("${Fechas.fechaCorta(dato.fechaHora)}, ${Fechas.horaCorta(dato.fechaHora)}") {
                    IconoRecurso(R.drawable.ic_reloj, null, Marino, Modifier.size(22.dp))
                }
                Dato("Ubicación estimada: ${dato.ubicacion.ifEmpty { "sin datos" }}") {
                    Icon(Icons.Default.LocationOn, null, tint = Marino)
                }
                Text(
                    "Criterio: ${textoRegla(dato.regla)}. Ronda ${dato.rondaId}.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TintaSuave
                )
            }
        }
        if (dato.estado == EstadoIncidencia.PENDIENTE) {
            BotonGrande("Confirmar infracción", { onEstado(EstadoIncidencia.REVISADA) })
            BotonSecundario("Descartar: la app se equivocó") { onEstado(EstadoIncidencia.DESCARTADA) }
        } else {
            BotonSecundario("Volver a dejar pendiente") { onEstado(EstadoIncidencia.PENDIENTE) }
        }
    }
}

@Composable
private fun BotonSecundario(texto: String, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
    ) { Text(texto) }
}

private fun textoRegla(regla: String) = when (regla) {
    ComplianceEvaluator.REGLA_EXPLICITA -> "detección directa"
    ComplianceEvaluator.REGLA_AUSENCIA -> "no se observa el EPP"
    else -> regla
}
