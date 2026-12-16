package com.tuapp.ssoma.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tuapp.ssoma.Fechas
import com.tuapp.ssoma.R
import com.tuapp.ssoma.detection.DetectionViewModel
import com.tuapp.ssoma.ui.theme.Marino
import com.tuapp.ssoma.ui.theme.Naranja
import com.tuapp.ssoma.ui.theme.Rojo
import com.tuapp.ssoma.ui.theme.RojoClaro
import com.tuapp.ssoma.ui.theme.TintaSuave
import com.tuapp.ssoma.ui.theme.Verde
import com.tuapp.ssoma.ui.theme.VerdeClaro
import java.util.Calendar

@Composable
fun InicioScreen(
    viewModel: DetectionViewModel,
    onRonda: () -> Unit,
    onVideo: (Uri) -> Unit,
    onUltimaRonda: (Int) -> Unit,
    onIncidencias: () -> Unit,
    onAjustes: () -> Unit
) {
    val rondaId by viewModel.rondaId.collectAsState()
    val ocupado by viewModel.ocupado.collectAsState()
    val rondas by viewModel.rondas.collectAsState()
    val pendientes by viewModel.pendientes.collectAsState()
    val datos by viewModel.datos.collectAsState()
    val camara = rememberPermisoCamara()
    val video by viewModel.video.collectAsState()
    val ultima = rondas.firstOrNull()
    val elegirVideo = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri -> if (uri != null) onVideo(uri) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
    ) {
        Cabecera(onAjustes)
        Column(
            Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                "${saludo()}, ${datos.supervisor.ifEmpty { "supervisor" }} 👷",
                fontSize = 23.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp)
            )

            BotonGrande(
                texto = when {
                    ocupado -> "Espere un momento…"
                    video != null -> "Ver análisis del video"
                    rondaId != null -> "Continuar ronda"
                    else -> "Iniciar ronda"
                },
                onClick = { if (camara.concedido || video != null) onRonda() else camara.pedir() },
                color = Naranja,
                habilitado = !ocupado,
                icono = { Icon(Icons.Default.PlayArrow, null, Modifier.size(34.dp)) }
            )
            if (rondaId == null) {
                BotonGrande(
                    texto = "Analizar un video",
                    onClick = {
                        elegirVideo.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                        )
                    },
                    habilitado = !ocupado,
                    icono = { IconoRecurso(R.drawable.ic_camara, null, Color.White) }
                )
            }

            Row(
                Modifier.height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Resumen(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    onClick = ultima?.let { ronda -> { onUltimaRonda(ronda.id) } },
                    icono = { IconoRecurso(R.drawable.ic_ronda, null, Marino, Modifier.size(38.dp)) }
                ) {
                    Text("Última ronda", fontWeight = FontWeight.Bold)
                    if (ultima == null) {
                        Text("Ninguna todavía", textAlign = TextAlign.Center)
                    } else {
                        Text(Fechas.fechaCorta(ultima.fechaInicio))
                        Text(Fechas.horaCorta(ultima.fechaInicio))
                    }
                }
                Resumen(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    onClick = onIncidencias,
                    icono = {
                        Icon(
                            Icons.Default.Warning, null, Modifier.size(38.dp),
                            tint = if (pendientes.isEmpty()) TintaSuave else Rojo
                        )
                    }
                ) {
                    Text("Incidencias abiertas", textAlign = TextAlign.Center)
                    Text(
                        "${pendientes.size}",
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (pendientes.isEmpty()) TintaSuave else Rojo
                    )
                }
            }

            EstadoCamara(camara)
        }
    }
}

@Composable
private fun Cabecera(onAjustes: () -> Unit) {
    Box(Modifier.fillMaxWidth().background(Marino)) {
        // Silueta de cerros al pie de la cabecera
        Canvas(Modifier.matchParentSize()) {
            val cerros = Path().apply {
                moveTo(0f, size.height)
                lineTo(0f, size.height * 0.86f)
                cubicTo(
                    size.width * 0.3f, size.height * 0.80f,
                    size.width * 0.45f, size.height * 0.62f,
                    size.width * 0.68f, size.height * 0.66f
                )
                cubicTo(
                    size.width * 0.82f, size.height * 0.68f,
                    size.width * 0.9f, size.height * 0.78f,
                    size.width, size.height * 0.74f
                )
                lineTo(size.width, size.height)
                close()
            }
            drawPath(cerros, Color(0xFF7FA3D6))
        }
        Row(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 56.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(painterResource(R.drawable.logo), contentDescription = null, Modifier.size(60.dp))
            Spacer(Modifier.width(14.dp))
            Text(
                "Inspector SSOMA",
                color = Color.White,
                fontSize = 23.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onAjustes) {
                Icon(Icons.Default.Settings, contentDescription = "Marcadores y ajustes", tint = Color.White)
            }
        }
    }
}

@Composable
private fun Resumen(
    modifier: Modifier,
    onClick: (() -> Unit)?,
    icono: @Composable () -> Unit,
    contenido: @Composable () -> Unit
) {
    Tarjeta(modifier, onClick) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            icono()
            contenido()
        }
    }
}

@Composable
private fun EstadoCamara(camara: PermisoCamara) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (camara.concedido) VerdeClaro else RojoClaro, RoundedCornerShape(14.dp))
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(14.dp)
                .background(if (camara.concedido) Verde else Rojo, CircleShape)
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                if (camara.concedido) "Cámara: lista" else "Cámara: sin permiso",
                fontWeight = FontWeight.Bold
            )
            Text(
                if (camara.concedido) "Permiso concedido" else "La app la necesita para inspeccionar",
                style = MaterialTheme.typography.bodyMedium
            )
        }
        if (camara.concedido) {
            IconoRecurso(R.drawable.ic_camara, null, Marino, Modifier.size(32.dp))
        } else {
            TextButton(onClick = camara.pedir) { Text("Permitir") }
        }
    }
}

private fun saludo(): String = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
    in 5..11 -> "Buenos días"
    in 12..18 -> "Buenas tardes"
    else -> "Buenas noches"
}
