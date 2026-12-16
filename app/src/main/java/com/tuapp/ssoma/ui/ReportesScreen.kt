package com.tuapp.ssoma.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tuapp.ssoma.Fechas
import com.tuapp.ssoma.database.RondaEntity
import com.tuapp.ssoma.database.esVideo
import com.tuapp.ssoma.detection.DetectionViewModel
import com.tuapp.ssoma.reporting.ReportManager
import com.tuapp.ssoma.ui.theme.Marino
import com.tuapp.ssoma.ui.theme.Rojo
import com.tuapp.ssoma.ui.theme.TintaSuave
import com.tuapp.ssoma.ui.theme.Verde

/** Rondas terminadas con su PDF. */
@Composable
fun ReportesScreen(viewModel: DetectionViewModel, onMapa: (Int) -> Unit) {
    val rondas by viewModel.rondas.collectAsState()
    val context = LocalContext.current

    Column(Modifier.fillMaxSize()) {
        BarraSuperior("Reportes")
        if (rondas.isEmpty()) {
            MensajeVacio("Al finalizar una ronda, su reporte en PDF aparecerá aquí.")
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(rondas, key = { it.id }) { ronda ->
                    TarjetaRonda(
                        ronda = ronda,
                        // En un video recién terminado el archivo puede tardar un momento más
                        conVideo = ronda.esVideo || viewModel.tieneVideo(ronda.id),
                        onAbrir = {
                            viewModel.conReporte(ronda.id) { ReportManager.abrir(context, it) }
                        },
                        onCompartir = {
                            viewModel.conReporte(ronda.id) { ReportManager.compartir(context, it) }
                        },
                        onMapa = { onMapa(ronda.id) },
                        onVerVideo = {
                            viewModel.conVideo(ronda.id) { ReportManager.abrir(context, it) }
                        },
                        onCompartirVideo = {
                            viewModel.conVideo(ronda.id) { ReportManager.compartir(context, it) }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun TarjetaRonda(
    ronda: RondaEntity,
    conVideo: Boolean,
    onAbrir: () -> Unit,
    onCompartir: () -> Unit,
    onMapa: () -> Unit,
    onVerVideo: () -> Unit,
    onCompartirVideo: () -> Unit
) {
    Tarjeta(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(if (ronda.esVideo) "Ronda ${ronda.id} · video" else "Ronda ${ronda.id}", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Text(
                listOf(
                    Fechas.fechaCorta(ronda.fechaInicio), Fechas.horaCorta(ronda.fechaInicio), ronda.lugar
                ).filter { it.isNotEmpty() }.joinToString(" · "),
                color = TintaSuave
            )
            Text(
                when (ronda.totalInfracciones) {
                    0 -> "Sin infracciones"
                    1 -> "1 infracción"
                    else -> "${ronda.totalInfracciones} infracciones"
                },
                color = if (ronda.totalInfracciones == 0) Verde else Rojo,
                fontWeight = FontWeight.Bold
            )
            Text("${ronda.totalPersonas} personas · ${Fechas.duracion(ronda.duracionSeg.toInt())}")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = onAbrir, modifier = Modifier.weight(1f)) { Text("Ver PDF") }
                if (!ronda.esVideo) {
                    IconButton(onClick = onMapa) {
                        Icon(Icons.Default.LocationOn, "Ver el mapa de la ronda ${ronda.id}", tint = Marino)
                    }
                }
                IconButton(onClick = onCompartir) {
                    Icon(Icons.Default.Share, "Compartir el PDF de la ronda ${ronda.id}", tint = Marino)
                }
            }
            if (conVideo) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = onVerVideo, modifier = Modifier.weight(1f)) {
                        Text("Ver video con cuadros")
                    }
                    IconButton(onClick = onCompartirVideo) {
                        Icon(Icons.Default.Share, "Compartir el video de la ronda ${ronda.id}", tint = Marino)
                    }
                }
            }
        }
    }
}
