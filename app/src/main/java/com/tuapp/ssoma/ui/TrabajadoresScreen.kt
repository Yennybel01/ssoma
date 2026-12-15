package com.tuapp.ssoma.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.tuapp.ssoma.camera.CameraPreview
import com.tuapp.ssoma.database.TrabajadorEntity
import com.tuapp.ssoma.recognition.RegistroViewModel

@Composable
fun TrabajadoresScreen(onVolver: () -> Unit) {
    val appContext = LocalContext.current.applicationContext
    val viewModel: RegistroViewModel = viewModel(
        factory = viewModelFactory { initializer { RegistroViewModel(appContext) } }
    )
    var registrando by rememberSaveable { mutableStateOf(false) }

    BackHandler { if (registrando) registrando = false else onVolver() }

    if (registrando) {
        RegistroTrabajador(viewModel, onVolver = { registrando = false })
    } else {
        ListaTrabajadores(viewModel, onVolver = onVolver, onAgregar = { registrando = true })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ListaTrabajadores(
    viewModel: RegistroViewModel,
    onVolver: () -> Unit,
    onAgregar: () -> Unit
) {
    val trabajadores by viewModel.trabajadores.collectAsState()
    var porEliminar by remember { mutableStateOf<TrabajadorEntity?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Trabajadores") },
                navigationIcon = { BotonVolver(onVolver) }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = onAgregar) {
                Icon(Icons.Default.Add, contentDescription = "Registrar trabajador")
            }
        }
    ) { padding ->
        if (trabajadores.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text("Registre trabajadores para reconocerlos por el rostro.")
            }
        } else {
            LazyColumn(Modifier.fillMaxSize().padding(padding)) {
                items(trabajadores, key = { it.id }) { t ->
                    ListItem(
                        headlineContent = { Text(t.nombre) },
                        supportingContent = {
                            Text(listOf(t.codigo, t.cargo).filter { it.isNotEmpty() }.joinToString(" - "))
                        },
                        trailingContent = {
                            IconButton(onClick = { porEliminar = t }) {
                                Icon(Icons.Default.Delete, contentDescription = "Eliminar a ${t.nombre}")
                            }
                        }
                    )
                    HorizontalDivider()
                }
            }
        }
    }

    porEliminar?.let { t ->
        AlertDialog(
            onDismissRequest = { porEliminar = null },
            title = { Text("Eliminar trabajador") },
            text = { Text("Se borrarán los datos y el rostro registrado de ${t.nombre}. Los reportes anteriores no cambian.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.eliminar(t.id)
                    porEliminar = null
                }) { Text("Eliminar") }
            },
            dismissButton = {
                TextButton(onClick = { porEliminar = null }) { Text("Cancelar") }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RegistroTrabajador(viewModel: RegistroViewModel, onVolver: () -> Unit) {
    val captura by viewModel.captura.collectAsState()
    val error by viewModel.error.collectAsState()
    val permiso = rememberPermisoCamara()

    var nombre by rememberSaveable { mutableStateOf("") }
    var codigo by rememberSaveable { mutableStateOf("") }
    var cargo by rememberSaveable { mutableStateOf("") }
    var consiente by rememberSaveable { mutableStateOf(false) }
    var frontal by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) { viewModel.reiniciarCaptura() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Registrar trabajador") },
                navigationIcon = { BotonVolver(onVolver) }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedTextField(
                value = nombre,
                onValueChange = { nombre = it },
                label = { Text("Nombre completo") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = codigo,
                onValueChange = { codigo = it },
                label = { Text("DNI o código") },
                singleLine = true,
                isError = error != null,
                supportingText = error?.let { { Text(it) } },
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = cargo,
                onValueChange = { cargo = it },
                label = { Text("Cargo (opcional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = consiente, onCheckedChange = { consiente = it })
                Text(
                    "El trabajador autoriza guardar los datos de su rostro para identificarlo en las rondas.",
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            // La cámara no analiza el rostro hasta tener la autorización
            if (!consiente) {
                Text("Marque la autorización para capturar el rostro.")
            } else if (!permiso) {
                Text("Se necesita permiso de cámara")
            } else {
                if (!captura.completa) {
                    Box(Modifier.fillMaxWidth().aspectRatio(3f / 4f)) {
                        CameraPreview(
                            frontal = frontal,
                            onFrameAvailable = { viewModel.procesarFotograma(it) }
                        )
                    }
                }
                LinearProgressIndicator(
                    progress = { captura.muestras / RegistroViewModel.MUESTRAS.toFloat() },
                    modifier = Modifier.fillMaxWidth()
                )
                Text("${captura.aviso} (${captura.muestras}/${RegistroViewModel.MUESTRAS})")
                captura.parecidoA?.let {
                    Text(
                        "Este rostro se parece al de $it, que ya está registrado.",
                        color = MaterialTheme.colorScheme.error
                    )
                }
                Row {
                    TextButton(onClick = { viewModel.reiniciarCaptura() }) { Text("Repetir captura") }
                    if (!captura.completa) {
                        TextButton(onClick = { frontal = !frontal }) { Text("Cambiar cámara") }
                    }
                }
            }

            Button(
                onClick = { viewModel.guardar(nombre, codigo, cargo, onVolver) },
                enabled = consiente && captura.completa && nombre.isNotBlank() && codigo.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) { Text("Guardar trabajador") }
        }
    }
}

@Composable
fun BotonVolver(onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
    }
}
