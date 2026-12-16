package com.tuapp.ssoma.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tuapp.ssoma.Preferencias
import com.tuapp.ssoma.detection.DetectionViewModel
import com.tuapp.ssoma.reporting.ReportManager
import com.tuapp.ssoma.ui.theme.Marino
import com.tuapp.ssoma.ui.theme.TintaSuave

@Composable
fun PerfilScreen(
    viewModel: DetectionViewModel,
    onTrabajadores: () -> Unit,
    onMarcadores: () -> Unit
) {
    val datos by viewModel.datos.collectAsState()
    var supervisor by rememberSaveable { mutableStateOf(datos.supervisor) }
    var lugar by rememberSaveable { mutableStateOf(datos.lugar) }
    val sinCambios = Preferencias.Datos(supervisor.trim(), lugar.trim()) == datos

    Column(Modifier.fillMaxSize()) {
        BarraSuperior("Perfil")
        Column(
            Modifier
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            OutlinedTextField(
                value = supervisor,
                onValueChange = { supervisor = it },
                label = { Text("Su nombre") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = lugar,
                onValueChange = { lugar = it },
                label = { Text("Lugar de la inspección") },
                supportingText = { Text("Por ejemplo: Taller de la universidad. Sale en los reportes.") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            BotonGrande(
                if (sinCambios) "Guardado" else "Guardar",
                { viewModel.guardarDatos(supervisor, lugar) },
                habilitado = !sinCambios
            )
            Opcion(
                Icons.Default.Person, "Trabajadores",
                "Registrar rostros para reconocerlos en las rondas", onTrabajadores
            )
            Opcion(
                Icons.Default.LocationOn, "Marcadores de ubicación",
                "Carteles ArUco que corrigen el mapa", onMarcadores
            )
        }
    }
}

@Composable
private fun Opcion(icono: ImageVector, titulo: String, detalle: String, onClick: () -> Unit) {
    Tarjeta(Modifier.fillMaxWidth(), onClick) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icono, contentDescription = null, tint = Marino)
            Spacer(Modifier.width(14.dp))
            Column {
                Text(titulo, fontWeight = FontWeight.Bold)
                Text(detalle, style = MaterialTheme.typography.bodyMedium, color = TintaSuave)
            }
        }
    }
}

/** Marcadores ArUco: ponerles nombre e imprimirlos. */
@Composable
fun AjustesScreen(viewModel: DetectionViewModel, onVolver: () -> Unit) {
    val marcadores by viewModel.marcadores.collectAsState()
    val context = LocalContext.current
    var nombre by rememberSaveable { mutableStateOf("") }
    // El diccionario DICT_4X4_50 tiene los números del 0 al 49
    val libre = (0..49).firstOrNull { n -> marcadores.none { it.id == n } }

    Column(
        Modifier
            .fillMaxSize()
            .imePadding()
    ) {
        BarraSuperior("Marcadores de ubicación", onVolver)
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text(
                    "1. Agregue un marcador por cada lugar.\n" +
                        "2. Imprima las hojas al 100 %: el cuadrado negro debe medir 15 cm.\n" +
                        "3. Pegue cada hoja en su lugar, a la altura del pecho.\n\n" +
                        "En la ronda, acérquese a menos de 3 m con el marcador a la vista. La app sabrá " +
                        "dónde está y corregirá el mapa."
                )
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = nombre,
                        onValueChange = { nombre = it },
                        label = { Text("Lugar del marcador") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(10.dp))
                    Button(
                        onClick = {
                            if (libre != null) viewModel.guardarMarcador(libre, nombre)
                            nombre = ""
                        },
                        enabled = nombre.isNotBlank() && libre != null
                    ) { Text("Agregar") }
                }
            }
            items(marcadores, key = { it.id }) { marcador ->
                Tarjeta(Modifier.fillMaxWidth()) {
                    Row(
                        Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(marcador.nombre, fontWeight = FontWeight.Bold)
                            Text("Marcador ${marcador.id}", color = TintaSuave)
                        }
                        IconButton(onClick = { viewModel.eliminarMarcador(marcador.id) }) {
                            Icon(Icons.Default.Delete, "Eliminar ${marcador.nombre}", tint = TintaSuave)
                        }
                    }
                }
            }
            if (marcadores.isNotEmpty()) {
                item {
                    BotonGrande("Crear hojas para imprimir", {
                        viewModel.imprimirMarcadores { ReportManager.compartir(context, it) }
                    })
                }
            }
        }
    }
}
