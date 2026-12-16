package com.tuapp.ssoma.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tuapp.ssoma.Fechas
import com.tuapp.ssoma.R
import com.tuapp.ssoma.database.IncidenciaDetalle
import com.tuapp.ssoma.database.esVideo
import com.tuapp.ssoma.detection.DetectionViewModel
import com.tuapp.ssoma.odometry.Encuadre
import com.tuapp.ssoma.odometry.PuntoMapa
import com.tuapp.ssoma.ui.theme.Azul
import com.tuapp.ssoma.ui.theme.Borde
import com.tuapp.ssoma.ui.theme.Marino
import com.tuapp.ssoma.ui.theme.Naranja
import com.tuapp.ssoma.ui.theme.Rojo
import com.tuapp.ssoma.ui.theme.Tinta
import com.tuapp.ssoma.ui.theme.TintaSuave
import com.tuapp.ssoma.ui.theme.Verde
import kotlinx.coroutines.flow.first
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Recorrido de la ronda en curso, de [rondaId] si se indica, o de la última terminada. */
@Composable
fun MapaScreen(
    viewModel: DetectionViewModel,
    rondaId: Int?,
    onVolver: (() -> Unit)?,
    onIncidencia: (Int) -> Unit,
    onFinalizar: () -> Unit
) {
    val activa by viewModel.rondaId.collectAsState()
    val rondas by viewModel.rondas.collectAsState()
    val video by viewModel.video.collectAsState()
    val mostrada = rondaId ?: activa ?: rondas.firstOrNull()?.id

    Column(Modifier.fillMaxSize()) {
        BarraSuperior("Mapa de recorrido", onVolver)
        if (mostrada == null) {
            MensajeVacio("Aquí verá el camino recorrido y dónde ocurrió cada incidencia. Inicie una ronda para empezar.")
        } else {
            val enCurso = mostrada == activa
            val esVideo = if (enCurso) video != null else rondas.any { it.id == mostrada && it.esVideo }
            ContenidoMapa(viewModel, mostrada, enCurso, esVideo, onIncidencia, onFinalizar)
        }
    }
}

@Composable
private fun ContenidoMapa(
    viewModel: DetectionViewModel,
    mostrada: Int,
    enCurso: Boolean,
    esVideo: Boolean,
    onIncidencia: (Int) -> Unit,
    onFinalizar: () -> Unit
) {
    val incidencias by remember(mostrada) { viewModel.incidenciasDeRonda(mostrada) }
        .collectAsState(initial = emptyList())
    val vivo by viewModel.recorrido.collectAsState()
    val marcadores by viewModel.marcadores.collectAsState()
    val guardado by produceState(emptyList<PuntoMapa>(), mostrada, enCurso) {
        if (!enCurso) {
            // Al finalizar, los últimos puntos se guardan junto con el cierre de la ronda
            viewModel.ocupado.first { !it }
            value = viewModel.recorridoDeRonda(mostrada)
        }
    }
    val ruta = if (enCurso) vivo.ruta else guardado
    val carteles = if (!enCurso) emptyList() else vivo.marcadores.map { (id, p) ->
        p to (marcadores.firstOrNull { it.id == id }?.nombre ?: "Marcador $id")
    }
    var elegidaId by remember(mostrada) { mutableStateOf<Int?>(null) }
    val elegida = incidencias.firstOrNull { it.infraccion.id == elegidaId } ?: incidencias.lastOrNull()

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (!esVideo) {
            Tarjeta(Modifier.fillMaxWidth()) {
                Plano(ruta, incidencias, elegida, carteles, enCurso) { elegidaId = it }
            }
        }
        Text(
            if (esVideo) {
                "Ronda $mostrada · ${incidencias.size} incidencias en el video"
            } else {
                "Ronda $mostrada · ${distancia(ruta)} m recorridos · ${incidencias.size} incidencias"
            },
            fontWeight = FontWeight.Bold
        )

        if (elegida != null) {
            Tarjeta(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val numero = incidencias.indexOf(elegida) + 1
                    Dato("Incidencia #%02d · %s".format(numero, elegida.tipo), destacado = true) {
                        Icon(Icons.Default.Warning, null, tint = Rojo)
                    }
                    Dato(Fechas.horaCorta(elegida.infraccion.fechaHora)) {
                        IconoRecurso(R.drawable.ic_reloj, null, Marino, Modifier.size(22.dp))
                    }
                    Dato(elegida.infraccion.ubicacion.ifEmpty { "Sin ubicación" }) {
                        Icon(Icons.Default.LocationOn, null, tint = TintaSuave)
                    }
                    OutlinedButton(
                        onClick = { onIncidencia(elegida.infraccion.id) },
                        modifier = Modifier.align(Alignment.End)
                    ) { Text("Ver detalle", fontWeight = FontWeight.Bold) }
                }
            }
        }

        if (enCurso) {
            BotonGrande(
                "Finalizar ronda", onFinalizar,
                icono = { IconoRecurso(R.drawable.ic_bandera, null, Color.White) }
            )
        }
        Text(
            if (esVideo) {
                "Los videos guardados no tienen mapa: el recorrido solo se calcula con la cámara en vivo."
            } else {
                "Posiciones aproximadas, calculadas con la cámara. Los marcadores ArUco las corrigen."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = TintaSuave
        )
    }
}

private fun distancia(ruta: List<PuntoMapa>): Int =
    ruta.zipWithNext { a, b -> hypot(b.x - a.x, b.z - a.z) }.sum().roundToInt()

@Composable
private fun Plano(
    ruta: List<PuntoMapa>,
    incidencias: List<IncidenciaDetalle>,
    elegida: IncidenciaDetalle?,
    carteles: List<Pair<PuntoMapa, String>>,
    enCurso: Boolean,
    onElegir: (Int) -> Unit
) {
    val medidor = rememberTextMeasurer()
    val puntos = incidencias.mapNotNull { i -> ruta.getOrNull(i.infraccion.punto)?.let { i to it } }
    val contenido = ruta + carteles.map { it.first }
    val actual = rememberUpdatedState(contenido to puntos)

    Box(
        Modifier
            .fillMaxWidth()
            .height(320.dp)
    ) {
        Canvas(
            Modifier
                .fillMaxSize()
                .semantics {
                    contentDescription =
                        "Plano del recorrido: ${distancia(ruta)} metros y ${incidencias.size} incidencias"
                }
                .pointerInput(Unit) {
                    detectTapGestures { toque ->
                        val (todos, marcas) = actual.value
                        val e = Encuadre(todos, size.width.toFloat(), size.height.toFloat(), 36.dp.toPx())
                        marcas.map { (i, p) -> i to hypot(e.x(p) - toque.x, e.y(p) - toque.y) }
                            .minByOrNull { it.second }
                            ?.takeIf { it.second < 32.dp.toPx() }
                            ?.let { onElegir(it.first.infraccion.id) }
                    }
                }
        ) {
            val e = Encuadre(contenido, size.width, size.height, 36.dp.toPx())
            fun pos(p: PuntoMapa) = Offset(e.x(p), e.y(p))

            val metros = e.pasoCuadricula(36.dp.toPx())
            cuadricula(metros * e.escala)

            if (ruta.size > 1) {
                val camino = Path().apply {
                    ruta.forEachIndexed { i, p ->
                        if (i == 0) moveTo(e.x(p), e.y(p)) else lineTo(e.x(p), e.y(p))
                    }
                }
                drawPath(
                    camino, Azul,
                    style = Stroke(4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }

            for ((p, nombre) in carteles) {
                val lado = 14.dp.toPx()
                val o = pos(p)
                drawRect(Tinta, Offset(o.x - lado / 2, o.y - lado / 2), Size(lado, lado))
                drawRect(Naranja, Offset(o.x - lado / 4, o.y - lado / 4), Size(lado / 2, lado / 2))
                val texto = medidor.measure(nombre, TextStyle(color = Tinta, fontSize = 12.sp))
                drawText(
                    texto,
                    topLeft = Offset(
                        (o.x - texto.size.width / 2f)
                            .coerceIn(0f, maxOf(0f, size.width - texto.size.width)),
                        o.y + lado / 2
                    )
                )
            }

            if (ruta.isNotEmpty()) {
                inicio(pos(ruta.first()))
                if (enCurso) posicionActual(pos(ruta.last())) else if (ruta.size > 1) meta(pos(ruta.last()))
            }
            for ((i, p) in puntos) alerta(pos(p), grande = i.infraccion.id == elegida?.infraccion?.id)

            val escala = medidor.measure("Cuadro: $metros m", TextStyle(color = TintaSuave, fontSize = 12.sp))
            drawText(
                escala,
                topLeft = Offset(
                    size.width - escala.size.width - 8.dp.toPx(),
                    size.height - escala.size.height - 6.dp.toPx()
                )
            )
        }
    }
}

private fun DrawScope.cuadricula(paso: Float) {
    var x = size.width / 2 % paso
    while (x < size.width) {
        drawLine(Borde, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
        x += paso
    }
    var y = size.height / 2 % paso
    while (y < size.height) {
        drawLine(Borde, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
        y += paso
    }
}

private fun DrawScope.inicio(o: Offset) {
    drawCircle(Verde, 13.dp.toPx(), o)
    val r = 6.dp.toPx()
    val flecha = Path().apply {
        moveTo(o.x - r * 0.6f, o.y - r)
        lineTo(o.x + r, o.y)
        lineTo(o.x - r * 0.6f, o.y + r)
        close()
    }
    drawPath(flecha, Color.White)
}

private fun DrawScope.posicionActual(o: Offset) {
    drawCircle(Azul.copy(alpha = 0.25f), 16.dp.toPx(), o)
    drawCircle(Color.White, 9.dp.toPx(), o)
    drawCircle(Azul, 6.dp.toPx(), o)
}

private fun DrawScope.meta(o: Offset) {
    drawCircle(Color.White, 7.dp.toPx(), o)
    drawCircle(Azul, 7.dp.toPx(), o, style = Stroke(3.dp.toPx()))
    // Bandera a cuadros
    val c = 5.dp.toPx()
    val alto = 28.dp.toPx()
    drawLine(Tinta, Offset(o.x, o.y - 7.dp.toPx()), Offset(o.x, o.y - alto), 2.dp.toPx())
    for (f in 0..2) for (k in 0..3) {
        drawRect(
            if ((f + k) % 2 == 0) Tinta else Color.White,
            Offset(o.x + k * c, o.y - alto + f * c), Size(c, c)
        )
    }
}

private fun DrawScope.alerta(o: Offset, grande: Boolean) {
    val r = (if (grande) 14 else 10).dp.toPx()
    drawCircle(Color.White, r + 2.dp.toPx(), o)
    drawCircle(Rojo, r, o)
    drawLine(
        Color.White, Offset(o.x, o.y - r * 0.5f), Offset(o.x, o.y + r * 0.1f),
        r * 0.24f, cap = StrokeCap.Round
    )
    drawCircle(Color.White, r * 0.14f, Offset(o.x, o.y + r * 0.5f))
}
