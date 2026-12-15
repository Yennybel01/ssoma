package com.tuapp.ssoma.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.tuapp.ssoma.camera.CameraPreview
import com.tuapp.ssoma.detection.*
import com.tuapp.ssoma.reporting.ReportManager

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InspectorScreen(
    onTrabajadores: () -> Unit,
    onHistorial: () -> Unit,
    viewModel: DetectionViewModel = rememberDetectionViewModel()
) {
    var selectedInfraction by remember { mutableStateOf<ComplianceEvaluator.NewInfraction?>(null) }

    val detections by viewModel.detections.collectAsState()
    val persons by viewModel.persons.collectAsState()
    val infractions by viewModel.infractions.collectAsState()
    val frameSize by viewModel.frameSize.collectAsState()
    val rondaId by viewModel.rondaId.collectAsState()
    val ocupado by viewModel.ocupado.collectAsState()
    val reporteListo by viewModel.reporteListo.collectAsState()
    val mensaje by viewModel.mensaje.collectAsState()

    val context = LocalContext.current
    val hasCameraPermission = rememberPermisoCamara()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(text = "Inspector SSOMA") },
                actions = {
                    IconButton(onClick = onTrabajadores) {
                        Icon(Icons.Default.Person, contentDescription = "Trabajadores")
                    }
                    IconButton(onClick = onHistorial) {
                        Icon(Icons.AutoMirrored.Filled.List, contentDescription = "Historial de rondas")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary,
                    actionIconContentColor = MaterialTheme.colorScheme.onPrimary
                )
            )
        },
        bottomBar = {
            BarraRonda(
                rondaId = rondaId,
                ocupado = ocupado,
                habilitado = hasCameraPermission,
                onIniciar = { viewModel.iniciarRonda() },
                onFinalizar = { viewModel.finalizarRonda() }
            )
        }
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            if (hasCameraPermission) {
                CameraPreview(
                    modifier = Modifier.fillMaxSize(),
                    onFrameAvailable = { bitmap -> viewModel.processFrame(bitmap) }
                )
            } else {
                Text(
                    text = "Se necesita permiso de cámara",
                    modifier = Modifier.align(Alignment.Center)
                )
            }
            DetectionOverlay(
                persons = persons,
                detections = detections,
                frameSize = frameSize
            )
            InfractionPanel(
                modifier = Modifier.align(Alignment.TopEnd),
                infractions = infractions,
                onInfractionClick = { selectedInfraction = it }
            )
        }
    }

    selectedInfraction?.let { infraction ->
        AlertDialog(
            onDismissRequest = { selectedInfraction = null },
            title = { Text(text = "Infracción detectada") },
            text = {
                Column {
                    Text(text = "Tipo: ${infraction.type}")
                    Text(text = "Persona: ${infraction.nombre ?: "N.º ${infraction.personaId} (no identificada)"}")
                    Text(text = "Criterio: ${textoRegla(infraction.rule)}")
                }
            },
            confirmButton = {
                TextButton(onClick = { selectedInfraction = null }) {
                    Text(text = "Aceptar")
                }
            }
        )
    }

    reporteListo?.let { pdf ->
        AlertDialog(
            onDismissRequest = { viewModel.reporteVisto() },
            title = { Text("Reporte generado") },
            text = { Text("La ronda terminó y su PDF quedó guardado en el historial.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.reporteVisto()
                    ReportManager.abrir(context, pdf)
                }) { Text("Abrir") }
            },
            dismissButton = {
                TextButton(onClick = {
                    viewModel.reporteVisto()
                    ReportManager.compartir(context, pdf)
                }) { Text("Compartir") }
            }
        )
    }

    mensaje?.let { texto ->
        AlertDialog(
            onDismissRequest = { viewModel.mensajeVisto() },
            text = { Text(texto) },
            confirmButton = {
                TextButton(onClick = { viewModel.mensajeVisto() }) { Text("Aceptar") }
            }
        )
    }
}

@Composable
private fun BarraRonda(
    rondaId: Int?,
    ocupado: Boolean,
    habilitado: Boolean,
    onIniciar: () -> Unit,
    onFinalizar: () -> Unit
) {
    Surface(tonalElevation = 3.dp) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (rondaId != null) "Ronda $rondaId en curso" else "Sin ronda activa",
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f)
            )
            when {
                ocupado -> CircularProgressIndicator(modifier = Modifier.size(32.dp))
                rondaId != null -> Button(
                    onClick = onFinalizar,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) { Text("Finalizar ronda") }
                else -> Button(onClick = onIniciar, enabled = habilitado) { Text("Iniciar ronda") }
            }
        }
    }
}

/** Pide el permiso de cámara al entrar y devuelve si está concedido. */
@Composable
fun rememberPermisoCamara(): Boolean {
    val context = LocalContext.current
    var concedido by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                    PackageManager.PERMISSION_GRANTED
        )
    }
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { concedido = it }
    LaunchedEffect(Unit) {
        if (!concedido) launcher.launch(Manifest.permission.CAMERA)
    }
    return concedido
}

@Composable
fun rememberDetectionViewModel(): DetectionViewModel {
    val appContext = LocalContext.current.applicationContext
    return viewModel(
        factory = viewModelFactory {
            initializer { DetectionViewModel(appContext) }
        }
    )
}

private fun textoRegla(regla: String) = when (regla) {
    ComplianceEvaluator.REGLA_EXPLICITA -> "detección directa"
    ComplianceEvaluator.REGLA_AUSENCIA -> "no se observa el EPP"
    else -> regla
}

@Composable
private fun DetectionOverlay(
    persons: List<PersonInfo>,
    detections: List<Detection>,
    frameSize: Pair<Int, Int>
) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val viewW = with(density) { maxWidth.toPx() }
        val viewH = with(density) { maxHeight.toPx() }
        val (frameW, frameH) = frameSize

        // PreviewView usa FIT_CENTER: la imagen se ajusta y se centra
        val scale = minOf(viewW / frameW, viewH / frameH)
        val offX = (viewW - frameW * scale) / 2f
        val offY = (viewH - frameH * scale) / 2f

        fun toScreen(b: BoundingBox) = BoundingBox(
            left = b.left * scale + offX,
            top = b.top * scale + offY,
            right = b.right * scale + offX,
            bottom = b.bottom * scale + offY
        )

        for (det in detections) {
            val color = when (det.label) {
                "helmet" -> Color.Green
                "vest" -> Color.Cyan
                "no_helmet", "no_vest" -> Color.Red
                else -> Color.Gray
            }
            DetectionBox(
                boundingBox = toScreen(det.boundingBox),
                label = "${det.label} (${(det.confidence * 100).toInt()}%)",
                color = color
            )
        }
        for (person in persons) {
            val color = if (person.infractions.isNotEmpty()) Color.Red else Color.Green
            DetectionBox(
                boundingBox = toScreen(person.boundingBox),
                label = person.nombre ?: person.personaId?.let { "Persona $it" } ?: "Identificando...",
                color = color,
                strokeWidth = 3.dp
            )
        }
    }
}

@Composable
private fun DetectionBox(
    boundingBox: BoundingBox,
    label: String,
    color: Color,
    strokeWidth: Dp = 2.dp
) {
    val density = LocalDensity.current
    val width = with(density) { (boundingBox.right - boundingBox.left).toDp() }
    val height = with(density) { (boundingBox.bottom - boundingBox.top).toDp() }

    Box(
        modifier = Modifier
            .offset { IntOffset(boundingBox.left.toInt(), boundingBox.top.toInt()) }
            .size(width, height)
            .border(BorderStroke(strokeWidth, color))
            .background(color.copy(alpha = 0.1f))
    ) {
        Text(
            text = label,
            modifier = Modifier.align(Alignment.TopStart),
            color = color,
            style = MaterialTheme.typography.bodySmall
        )
    }
}

@Composable
private fun InfractionPanel(
    modifier: Modifier = Modifier,
    infractions: List<ComplianceEvaluator.NewInfraction>,
    onInfractionClick: (ComplianceEvaluator.NewInfraction) -> Unit
) {
    if (infractions.isEmpty()) return

    Column(
        modifier = modifier
            .width(260.dp)
            .heightIn(max = 260.dp)
            .padding(8.dp)
            .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(8.dp))
            .padding(8.dp)
    ) {
        Text(
            text = "Infracciones (${infractions.size})",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        HorizontalDivider()
        LazyColumn {
            items(infractions) { infraction ->
                InfractionItem(
                    infraction = infraction,
                    onClick = { onInfractionClick(infraction) }
                )
            }
        }
    }
}

@Composable
private fun InfractionItem(
    infraction: ComplianceEvaluator.NewInfraction,
    onClick: () -> Unit
) {
    val color = when (infraction.type) {
        "sin casco" -> Color.Red
        "sin chaleco" -> Color(0xFFFF9800)
        else -> Color.Gray
    }

    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        colors = CardDefaults.cardColors(containerColor = color.copy(alpha = 0.1f))
    ) {
        Row(
            modifier = Modifier.padding(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(text = infraction.type, style = MaterialTheme.typography.bodyMedium, color = color)
                Text(
                    text = infraction.nombre ?: "Persona ${infraction.personaId}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = textoRegla(infraction.rule),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}