package com.tuapp.ssoma

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.tuapp.ssoma.database.esVideo
import com.tuapp.ssoma.detection.DetectionViewModel
import com.tuapp.ssoma.reporting.ReportManager
import com.tuapp.ssoma.ui.AjustesScreen
import com.tuapp.ssoma.ui.IncidenciaScreen
import com.tuapp.ssoma.ui.IncidenciasScreen
import com.tuapp.ssoma.ui.InicioScreen
import com.tuapp.ssoma.ui.MapaScreen
import com.tuapp.ssoma.ui.PerfilScreen
import com.tuapp.ssoma.ui.ReportesScreen
import com.tuapp.ssoma.ui.RondaScreen
import com.tuapp.ssoma.ui.TrabajadoresScreen
import com.tuapp.ssoma.ui.VideoScreen
import com.tuapp.ssoma.ui.theme.Azul
import com.tuapp.ssoma.ui.theme.SsomaTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // La barra superior es azul: los íconos del sistema van en blanco
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.Transparent.toArgb()),
            navigationBarStyle = SystemBarStyle.light(Color.White.toArgb(), Color.Black.toArgb())
        )

        setContent {
            SsomaTheme {
                SsomaApp()
            }
        }
    }
}

private enum class Seccion(val titulo: String) {
    INICIO("Inicio"), REPORTES("Reportes"), MAPA("Mapa"), PERFIL("Perfil")
}

/** Pantallas que se abren encima de las secciones o de la ronda en vivo. */
private sealed interface Destino {
    data object Incidencias : Destino
    data object Trabajadores : Destino
    data object Ajustes : Destino
    data class Incidencia(val id: Int) : Destino

    /** Sin [rondaId] muestra la ronda en curso. */
    data class Mapa(val rondaId: Int?) : Destino
}

@Composable
private fun SsomaApp() {
    val appContext = LocalContext.current.applicationContext
    val viewModel: DetectionViewModel = viewModel(
        factory = viewModelFactory { initializer { DetectionViewModel(appContext) } }
    )
    val rondaId by viewModel.rondaId.collectAsState()
    val video by viewModel.video.collectAsState()

    var seccion by remember { mutableStateOf(Seccion.INICIO) }
    var verRonda by remember { mutableStateOf(false) }
    var verVideo by remember { mutableStateOf(false) }
    var pila by remember { mutableStateOf(emptyList<Destino>()) }
    var confirmarFin by remember { mutableStateOf(false) }

    // Al terminar el video deja de existir y se vuelve solo a las secciones
    val videoVisible = video?.takeIf { verVideo }

    val abrir: (Destino) -> Unit = { pila = pila + it }
    val volver: () -> Unit = {
        if (pila.isNotEmpty()) {
            pila = pila.dropLast(1)
        } else if (verRonda) {
            verRonda = false
        } else if (videoVisible != null) {
            verVideo = false
        } else {
            seccion = Seccion.INICIO
        }
    }
    BackHandler(
        enabled = pila.isNotEmpty() || verRonda || videoVisible != null || seccion != Seccion.INICIO,
        onBack = volver
    )

    Box(Modifier.fillMaxSize()) {
        // La ronda sigue montada debajo de las demás pantallas: así la cámara no se detiene
        if (verRonda || (rondaId != null && video == null)) {
            val tapada = !verRonda || pila.isNotEmpty()
            Box(if (tapada) Modifier.clearAndSetSemantics { } else Modifier) {
                RondaScreen(
                    viewModel = viewModel,
                    onVolver = volver,
                    onIncidencia = { abrir(Destino.Incidencia(it)) },
                    onMapa = { abrir(Destino.Mapa(null)) },
                    onFinalizar = { confirmarFin = true }
                )
            }
        }

        if (videoVisible != null) {
            Box(if (pila.isNotEmpty()) Modifier.clearAndSetSemantics { } else Modifier) {
                VideoScreen(
                    viewModel = viewModel,
                    video = videoVisible,
                    onVolver = volver,
                    onIncidencia = { abrir(Destino.Incidencia(it)) },
                    onFinalizar = { confirmarFin = true }
                )
            }
        } else if (!verRonda) {
            Secciones(
                viewModel = viewModel,
                seccion = seccion,
                onSeccion = { seccion = it },
                onRonda = {
                    if (video != null) {
                        verVideo = true
                    } else {
                        viewModel.iniciarRonda()
                        verRonda = true
                    }
                },
                onVideo = {
                    viewModel.analizarVideo(it)
                    verVideo = true
                },
                onFinalizar = { confirmarFin = true },
                abrir = abrir
            )
        }

        pila.lastOrNull()?.let { destino ->
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Box(Modifier.navigationBarsPadding()) {
                    when (destino) {
                        Destino.Incidencias -> IncidenciasScreen(
                            viewModel, volver, onIncidencia = { abrir(Destino.Incidencia(it)) }
                        )
                        Destino.Trabajadores -> TrabajadoresScreen(
                            onVolver = volver, camaraLibre = rondaId == null
                        )
                        Destino.Ajustes -> AjustesScreen(viewModel, volver)
                        is Destino.Incidencia -> IncidenciaScreen(viewModel, destino.id, volver)
                        is Destino.Mapa -> MapaScreen(
                            viewModel = viewModel,
                            rondaId = destino.rondaId,
                            onVolver = volver,
                            onIncidencia = { abrir(Destino.Incidencia(it)) },
                            onFinalizar = { confirmarFin = true }
                        )
                    }
                }
            }
        }
    }

    if (confirmarFin) {
        AlertDialog(
            onDismissRequest = { confirmarFin = false },
            title = { Text("¿Finalizar la ronda?") },
            text = { Text("Se cerrará la inspección y se creará el reporte en PDF.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmarFin = false
                    viewModel.finalizarRonda()
                    pila = emptyList()
                    verRonda = false
                    verVideo = false
                    seccion = Seccion.INICIO
                }) { Text("Finalizar") }
            },
            dismissButton = {
                TextButton(onClick = { confirmarFin = false }) { Text("Seguir") }
            }
        )
    }
    Avisos(viewModel)
}

@Composable
private fun Secciones(
    viewModel: DetectionViewModel,
    seccion: Seccion,
    onSeccion: (Seccion) -> Unit,
    onRonda: () -> Unit,
    onVideo: (Uri) -> Unit,
    onFinalizar: () -> Unit,
    abrir: (Destino) -> Unit
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            NavigationBar(containerColor = Color.White) {
                for (s in Seccion.entries) {
                    NavigationBarItem(
                        selected = s == seccion,
                        onClick = { onSeccion(s) },
                        icon = { IconoSeccion(s) },
                        label = { Text(s.titulo) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Azul,
                            selectedTextColor = Azul
                        )
                    )
                }
            }
        }
    ) { margen ->
        Box(Modifier.padding(margen)) {
            when (seccion) {
                Seccion.INICIO -> InicioScreen(
                    viewModel = viewModel,
                    onRonda = onRonda,
                    onVideo = onVideo,
                    onUltimaRonda = { abrir(Destino.Mapa(it)) },
                    onIncidencias = { abrir(Destino.Incidencias) },
                    onAjustes = { abrir(Destino.Ajustes) }
                )
                Seccion.REPORTES -> ReportesScreen(viewModel, onMapa = { abrir(Destino.Mapa(it)) })
                Seccion.MAPA -> MapaScreen(
                    viewModel = viewModel,
                    rondaId = null,
                    onVolver = null,
                    onIncidencia = { abrir(Destino.Incidencia(it)) },
                    onFinalizar = onFinalizar
                )
                Seccion.PERFIL -> PerfilScreen(
                    viewModel,
                    onTrabajadores = { abrir(Destino.Trabajadores) },
                    onMarcadores = { abrir(Destino.Ajustes) }
                )
            }
        }
    }
}

@Composable
private fun IconoSeccion(seccion: Seccion) {
    when (seccion) {
        Seccion.INICIO -> Icon(Icons.Default.Home, contentDescription = null)
        Seccion.REPORTES -> Icon(painterResource(R.drawable.ic_reportes), contentDescription = null)
        Seccion.MAPA -> Icon(Icons.Default.LocationOn, contentDescription = null)
        Seccion.PERFIL -> Icon(Icons.Default.Person, contentDescription = null)
    }
}

/** Reporte listo y mensajes de error, sobre cualquier pantalla. */
@Composable
private fun Avisos(viewModel: DetectionViewModel) {
    val reporteListo by viewModel.reporteListo.collectAsState()
    val mensaje by viewModel.mensaje.collectAsState()
    val rondas by viewModel.rondas.collectAsState()
    val context = LocalContext.current

    reporteListo?.let { pdf ->
        AlertDialog(
            onDismissRequest = { viewModel.reporteVisto() },
            title = { Text("Reporte listo") },
            text = {
                Text(
                    if (rondas.firstOrNull()?.esVideo == true) {
                        "El análisis terminó. El PDF y el video con los cuadros quedaron guardados en Reportes."
                    } else {
                        "La ronda terminó. Su PDF quedó guardado en Reportes."
                    }
                )
            },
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
