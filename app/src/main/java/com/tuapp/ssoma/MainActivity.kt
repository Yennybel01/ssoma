package com.tuapp.ssoma

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.tuapp.ssoma.ui.HistorialScreen
import com.tuapp.ssoma.ui.InspectorScreen
import com.tuapp.ssoma.ui.TrabajadoresScreen
import com.tuapp.ssoma.ui.theme.SsomaTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            SsomaTheme {
                SsomaApp()
            }
        }
    }
}

private enum class Pantalla { INSPECTOR, TRABAJADORES, HISTORIAL }

@Composable
private fun SsomaApp() {
    var pantalla by rememberSaveable { mutableStateOf(Pantalla.INSPECTOR) }
    val volver = { pantalla = Pantalla.INSPECTOR }

    when (pantalla) {
        Pantalla.INSPECTOR -> InspectorScreen(
            onTrabajadores = { pantalla = Pantalla.TRABAJADORES },
            onHistorial = { pantalla = Pantalla.HISTORIAL }
        )
        Pantalla.TRABAJADORES -> TrabajadoresScreen(onVolver = volver)
        Pantalla.HISTORIAL -> HistorialScreen(onVolver = volver)
    }
}
