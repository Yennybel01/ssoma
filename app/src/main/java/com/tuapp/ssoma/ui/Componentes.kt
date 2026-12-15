package com.tuapp.ssoma.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.tuapp.ssoma.R
import com.tuapp.ssoma.database.EstadoIncidencia
import com.tuapp.ssoma.database.IncidenciaDetalle
import com.tuapp.ssoma.ui.theme.Ambar
import com.tuapp.ssoma.ui.theme.Borde
import com.tuapp.ssoma.ui.theme.Marino
import com.tuapp.ssoma.ui.theme.Tinta
import com.tuapp.ssoma.ui.theme.TintaSuave
import com.tuapp.ssoma.ui.theme.VerdeClaro
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Barra azul con título centrado. Sin [onVolver] no muestra la flecha. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BarraSuperior(titulo: String, onVolver: (() -> Unit)? = null) {
    CenterAlignedTopAppBar(
        title = { Text(titulo, fontWeight = FontWeight.SemiBold, fontSize = 20.sp) },
        navigationIcon = {
            if (onVolver != null) {
                IconButton(onClick = onVolver) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = Marino,
            titleContentColor = Color.White,
            navigationIconContentColor = Color.White
        )
    )
}

/** Botón principal, alto y ancho para usarlo con guantes. */
@Composable
fun BotonGrande(
    texto: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = Marino,
    habilitado: Boolean = true,
    icono: (@Composable () -> Unit)? = null
) {
    Button(
        onClick = onClick,
        enabled = habilitado,
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = Color.White),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
    ) {
        if (icono != null) {
            icono()
            Spacer(Modifier.width(12.dp))
        }
        Text(texto, fontSize = 19.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun Tarjeta(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    contenido: @Composable () -> Unit
) {
    val forma = RoundedCornerShape(14.dp)
    val colores = CardDefaults.cardColors(containerColor = Color.White, contentColor = Tinta)
    val borde = BorderStroke(1.dp, Borde)
    if (onClick != null) {
        Card(onClick = onClick, modifier = modifier, shape = forma, colors = colores, border = borde) {
            contenido()
        }
    } else {
        Card(modifier = modifier, shape = forma, colors = colores, border = borde) { contenido() }
    }
}

@Composable
fun IconoRecurso(@DrawableRes id: Int, descripcion: String?, tinte: Color, modifier: Modifier = Modifier) {
    Icon(painterResource(id), contentDescription = descripcion, tint = tinte, modifier = modifier)
}

/** Ícono y texto en una línea. */
@Composable
fun Dato(texto: String, destacado: Boolean = false, icono: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) { icono() }
        Spacer(Modifier.width(10.dp))
        Text(
            texto,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (destacado) FontWeight.Bold else FontWeight.Normal
        )
    }
}

@Composable
fun EtiquetaEstado(estado: String) {
    val (texto, fondo) = when (estado) {
        EstadoIncidencia.REVISADA -> "Infracción confirmada" to VerdeClaro
        EstadoIncidencia.DESCARTADA -> "Descartada" to Borde
        else -> "Pendiente de revisión" to Ambar
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .background(fondo, RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        IconoRecurso(R.drawable.ic_reloj, null, Tinta, Modifier.size(18.dp))
        Text(texto, fontWeight = FontWeight.Bold, color = Tinta, fontSize = 15.sp)
    }
}

/** Foto de evidencia leída del almacenamiento de la app. */
@Composable
fun Evidencia(ruta: String, modifier: Modifier = Modifier) {
    val imagen by produceState<ImageBitmap?>(initialValue = null, ruta) {
        value = withContext(Dispatchers.IO) {
            if (ruta.isEmpty()) null else BitmapFactory.decodeFile(ruta)?.asImageBitmap()
        }
    }
    Box(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Borde),
        contentAlignment = Alignment.Center
    ) {
        val foto = imagen
        if (foto != null) {
            Image(
                bitmap = foto,
                contentDescription = "Foto de la incidencia",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            IconoRecurso(R.drawable.ic_camara, "Sin foto", TintaSuave)
        }
    }
}

/** Incidencia en una lista. */
@Composable
fun FilaIncidencia(incidencia: IncidenciaDetalle, onClick: () -> Unit) {
    val dato = incidencia.infraccion
    Tarjeta(Modifier.fillMaxWidth(), onClick = onClick) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Evidencia(dato.evidencia, Modifier.size(64.dp))
            Spacer(Modifier.width(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(incidencia.tipo, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text(incidencia.persona)
                Text(
                    listOf(dato.fechaHora, dato.ubicacion).filter { it.isNotEmpty() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TintaSuave
                )
            }
        }
    }
}

@Composable
fun MensajeVacio(texto: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(texto, textAlign = TextAlign.Center, color = TintaSuave, style = MaterialTheme.typography.bodyLarge)
    }
}

/** Estado del permiso de cámara y función para pedirlo. */
class PermisoCamara(val concedido: Boolean, val pedir: () -> Unit)

@Composable
fun rememberPermisoCamara(pedirAlEntrar: Boolean = true): PermisoCamara {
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
        if (pedirAlEntrar && !concedido) launcher.launch(Manifest.permission.CAMERA)
    }
    return PermisoCamara(concedido) { launcher.launch(Manifest.permission.CAMERA) }
}
