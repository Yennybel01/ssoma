package com.tuapp.ssoma.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.tuapp.ssoma.Fechas
import com.tuapp.ssoma.detection.DetectionViewModel
import com.tuapp.ssoma.reporting.ReportManager

/** Rondas terminadas. Tocar una abre su PDF. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistorialScreen(
    onVolver: () -> Unit,
    viewModel: DetectionViewModel = rememberDetectionViewModel()
) {
    val rondas by viewModel.rondas.collectAsState()
    val context = LocalContext.current

    BackHandler(onBack = onVolver)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Historial de rondas") },
                navigationIcon = { BotonVolver(onVolver) }
            )
        }
    ) { padding ->
        if (rondas.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text("Aún no hay rondas terminadas.")
            }
        } else {
            LazyColumn(Modifier.fillMaxSize().padding(padding)) {
                items(rondas, key = { it.id }) { ronda ->
                    ListItem(
                        modifier = Modifier.clickable {
                            viewModel.conReporte(ronda.id) { ReportManager.abrir(context, it) }
                        },
                        headlineContent = { Text("Ronda ${ronda.id} - ${ronda.fechaInicio}") },
                        supportingContent = {
                            Text(
                                "${ronda.totalInfracciones} infracciones, ${ronda.totalPersonas} personas, " +
                                    Fechas.duracion(ronda.duracionSeg.toInt())
                            )
                        },
                        trailingContent = {
                            IconButton(onClick = {
                                viewModel.conReporte(ronda.id) { ReportManager.compartir(context, it) }
                            }) {
                                Icon(Icons.Default.Share, contentDescription = "Compartir PDF de la ronda ${ronda.id}")
                            }
                        }
                    )
                    HorizontalDivider()
                }
            }
        }
    }
}
