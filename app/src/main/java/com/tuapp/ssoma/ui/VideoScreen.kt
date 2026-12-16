package com.tuapp.ssoma.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tuapp.ssoma.Fechas
import com.tuapp.ssoma.R
import com.tuapp.ssoma.detection.DetectionViewModel
import com.tuapp.ssoma.detection.EstadoVideo
import com.tuapp.ssoma.ui.theme.Marino
import com.tuapp.ssoma.ui.theme.Rojo
import com.tuapp.ssoma.ui.theme.Tinta

/** Avance del análisis de un video guardado. Al llegar al final la ronda se cierra sola. */
@Composable
fun VideoScreen(
    viewModel: DetectionViewModel,
    video: EstadoVideo,
    onVolver: () -> Unit,
    onIncidencia: (Int) -> Unit,
    onFinalizar: () -> Unit
) {
    val incidencias by viewModel.incidencias.collectAsState()
    val ultima = incidencias.lastOrNull()
    val imagen = remember(video.fotograma) { video.fotograma.asImageBitmap() }

    val vista = LocalView.current
    DisposableEffect(vista) {
        vista.keepScreenOn = true
        onDispose { vista.keepScreenOn = false }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Color.White)
    ) {
        BarraSuperior("Análisis de video", onVolver)

        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(Color.Black)
                .clipToBounds()
        ) {
            Image(
                bitmap = imagen,
                contentDescription = "Fotograma analizado",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
            CajasPersonas(viewModel)
        }

        Column(
            Modifier
                .navigationBarsPadding()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            LinearProgressIndicator(
                progress = { video.avance },
                modifier = Modifier.fillMaxWidth(),
                color = Marino
            )
            Text(
                "Analizado ${Fechas.duracion((video.posicionMs / 1000).toInt())} de " +
                    "${Fechas.duracion((video.duracionMs / 1000).toInt())} · " +
                    if (incidencias.size == 1) "1 incidencia" else "${incidencias.size} incidencias",
                color = Tinta,
                fontWeight = FontWeight.Bold
            )
            if (ultima != null) {
                Tarjeta(Modifier.fillMaxWidth(), onClick = { onIncidencia(ultima.infraccion.id) }) {
                    AvisoInfraccion(ultima.tipo, ultima.persona)
                }
            } else {
                Text("Las infracciones del video aparecerán aquí.", color = Tinta)
            }
            BotonGrande(
                "Terminar ahora", onFinalizar, color = Rojo,
                icono = { IconoRecurso(R.drawable.ic_bandera, null, Color.White) }
            )
        }
    }
}
