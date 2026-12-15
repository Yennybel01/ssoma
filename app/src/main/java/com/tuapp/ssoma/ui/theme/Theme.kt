package com.tuapp.ssoma.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Solo tema claro: se usa en campo, a plena luz
private val Colores = lightColorScheme(
    primary = Marino,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE6F8),
    onPrimaryContainer = Tinta,
    secondary = Azul,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDCE6F8),
    onSecondaryContainer = Tinta,
    tertiary = Naranja,
    onTertiary = Color.White,
    background = Fondo,
    onBackground = Tinta,
    surface = Color.White,
    onSurface = Tinta,
    surfaceVariant = Fondo,
    onSurfaceVariant = TintaSuave,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Fondo,
    outline = Color(0xFF8A94AB),
    outlineVariant = Borde,
    error = Rojo,
    onError = Color.White
)

@Composable
fun SsomaTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Colores, typography = Typography, content = content)
}
