package com.tuapp.ssoma.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tuapp.ssoma.R
import com.tuapp.ssoma.camera.CameraPreview
import com.tuapp.ssoma.detection.Detection
import com.tuapp.ssoma.detection.DetectionViewModel
import com.tuapp.ssoma.detection.PersonInfo
import com.tuapp.ssoma.ui.theme.Marino
import com.tuapp.ssoma.ui.theme.Naranja
import com.tuapp.ssoma.ui.theme.Rojo
import com.tuapp.ssoma.ui.theme.RojoClaro
import com.tuapp.ssoma.ui.theme.Tinta
import com.tuapp.ssoma.ui.theme.Verde

/** Cámara con las personas detectadas y la última infracción. */
@Composable
fun RondaScreen(
    viewModel: DetectionViewModel,
    onVolver: () -> Unit,
    onIncidencia: (Int) -> Unit,
    onMapa: () -> Unit,
    onFinalizar: () -> Unit
) {
    val rondaId by viewModel.rondaId.collectAsState()
    val fps by viewModel.fps.collectAsState()
    val grabando by viewModel.grabando.collectAsState()
    val incidencias by viewModel.incidencias.collectAsState()
    val camara = rememberPermisoCamara()
    val ultima = incidencias.lastOrNull()

    // Con la pantalla apagada la cámara se detiene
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
        BarraSuperior("Ronda en vivo", onVolver)

        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(Color.Black)
                .clipToBounds()
        ) {
            if (camara.concedido) {
                CameraPreview(
                    modifier = Modifier.fillMaxSize(),
                    onImage = { viewModel.procesarImagen(it) },
                    onFrameAvailable = { viewModel.processFrame(it) }
                )
                CajasPersonas(viewModel)
            } else {
                BotonGrande(
                    "Permitir cámara", camara.pedir,
                    Modifier
                        .align(Alignment.Center)
                        .padding(32.dp)
                )
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(10.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Distintivo {
                    if (grabando) {
                        Box(
                            Modifier
                                .size(12.dp)
                                .background(Color(0xFFFF4D4D), CircleShape)
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                    TextoDistintivo(
                        when {
                            rondaId == null -> "Iniciando"
                            grabando -> "REC · Ronda $rondaId"
                            else -> "Ronda $rondaId"
                        }
                    )
                }
                Distintivo { TextoDistintivo(if (fps > 0) "$fps FPS" else "Cargando") }
            }
        }

        Column(
            Modifier
                .navigationBarsPadding()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (ultima != null) {
                AvisoInfraccion("Infracción: ${ultima.tipo.lowercase()}", ultima.persona)
                BotonGrande(
                    "Ver incidencia", { onIncidencia(ultima.infraccion.id) },
                    icono = { Icon(Icons.Default.Search, null, Modifier.size(28.dp)) }
                )
            } else {
                Text(
                    "Apunte la cámara a los trabajadores. Las infracciones aparecerán aquí.",
                    color = Tinta
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BotonGrande(
                    "Mapa", onMapa, Modifier.weight(1f),
                    icono = { Icon(Icons.Default.LocationOn, null) }
                )
                BotonGrande(
                    "Finalizar", onFinalizar, Modifier.weight(1f), color = Rojo,
                    habilitado = rondaId != null,
                    icono = { IconoRecurso(R.drawable.ic_bandera, null, Color.White) }
                )
            }
        }
    }

    if (rondaId == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = Color.White)
        }
    }
}

@Composable
private fun Distintivo(contenido: @Composable () -> Unit) {
    Row(
        Modifier
            .background(Color(0xCC14213D), RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) { contenido() }
}

@Composable
private fun TextoDistintivo(texto: String) {
    Text(texto, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
}

@Composable
internal fun AvisoInfraccion(titulo: String, persona: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(RojoClaro, RoundedCornerShape(12.dp))
            .padding(14.dp)
            // El lector de pantalla anuncia cada infracción nueva
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Default.Warning, null, Modifier.size(40.dp), tint = Rojo)
        Spacer(Modifier.width(14.dp))
        Column {
            Text(titulo, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Tinta)
            Text(persona, color = Tinta)
        }
    }
}

@Composable
internal fun CajasPersonas(viewModel: DetectionViewModel) {
    val personas by viewModel.persons.collectAsState()
    val epp by viewModel.epp.collectAsState()
    val frameSize by viewModel.frameSize.collectAsState()

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val ancho = constraints.maxWidth.toFloat()
        val alto = constraints.maxHeight.toFloat()
        val (frameW, frameH) = frameSize
        // PreviewView usa FIT_CENTER: la imagen se ajusta y se centra
        val escala = minOf(ancho / frameW, alto / frameH)
        val offX = (ancho - frameW * escala) / 2f
        val offY = (alto - frameH * escala) / 2f

        for (objeto in epp) {
            val b = objeto.boundingBox
            CajaEpp(
                objeto,
                x = b.left * escala + offX,
                y = b.top * escala + offY,
                ancho = b.width * escala,
                alto = b.height * escala
            )
        }
        for (persona in personas) {
            val b = persona.boundingBox
            CajaPersona(
                persona,
                x = b.left * escala + offX,
                y = b.top * escala + offY,
                ancho = b.width * escala,
                alto = b.height * escala
            )
        }
    }
}

/**
 * Texto y color de un casco o chaleco. Lo que falta va en naranja y no en rojo, porque una sola
 * imagen todavía no es una infracción.
 */
internal fun etiquetaEpp(objeto: Detection): Pair<String, Color> {
    val (nombre, color) = when (objeto.label) {
        "helmet" -> "Casco" to Verde
        "no_helmet" -> "Sin casco" to Naranja
        "vest" -> "Chaleco" to Verde
        "no_vest" -> "Sin chaleco" to Naranja
        else -> objeto.label to Marino
    }
    return "$nombre ${(objeto.confidence * 100).toInt()}%" to color
}

@Composable
private fun CajaEpp(objeto: Detection, x: Float, y: Float, ancho: Float, alto: Float) {
    val (texto, color) = etiquetaEpp(objeto)
    val densidad = LocalDensity.current
    Box(
        Modifier
            .offset { IntOffset(x.toInt(), y.toInt()) }
            .size(with(densidad) { ancho.toDp() }, with(densidad) { alto.toDp() })
            .border(2.dp, color)
    )
    // Debajo de la caja, para no tapar el nombre de la persona
    Text(
        text = texto,
        color = Color.White,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        modifier = Modifier
            .offset { IntOffset(x.toInt(), (y + alto).toInt()) }
            .background(color, RoundedCornerShape(4.dp))
            .padding(horizontal = 5.dp, vertical = 1.dp)
    )
}

/** Texto y color de una persona, iguales en la pantalla y en el video con resultados. */
internal fun etiquetaPersona(persona: PersonInfo): Pair<String, Color> {
    val (estado, color) = when {
        persona.infractions.size > 1 -> "SIN CASCO NI CHALECO" to Rojo
        persona.infractions.isNotEmpty() -> persona.infractions.first().uppercase() to Rojo
        persona.helmetStatus == "yes" && persona.vestStatus == "yes" -> "EPP completo" to Verde
        else -> "Verificando" to Marino
    }
    val quien = persona.nombre ?: persona.personaId?.let { "ID %02d".format(it) }
    return listOfNotNull(quien, estado).joinToString(" · ") to color
}

@Composable
private fun CajaPersona(persona: PersonInfo, x: Float, y: Float, ancho: Float, alto: Float) {
    val (texto, color) = etiquetaPersona(persona)
    val densidad = LocalDensity.current
    val altoEtiqueta = with(densidad) { 28.dp.toPx() }

    Box(
        Modifier
            .offset { IntOffset(x.toInt(), y.toInt()) }
            .size(with(densidad) { ancho.toDp() }, with(densidad) { alto.toDp() })
            .border(3.dp, color)
    )
    // Encima de la caja o, si no hay espacio, dentro
    Text(
        text = texto,
        color = Color.White,
        fontSize = 14.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .offset { IntOffset(x.toInt(), (if (y > altoEtiqueta) y - altoEtiqueta else y).toInt()) }
            .background(color, RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp)
    )
}
