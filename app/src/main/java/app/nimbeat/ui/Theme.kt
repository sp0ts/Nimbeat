package app.nimbeat.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Paleta "Nocturno" (provisional hasta el sistema de diseño de la fase de interfaz).
object Nocturno {
    val Background = Color(0xFF100E16)
    val Surface = Color(0xFF1A1723)
    val SurfaceHigh = Color(0xFF251F31)
    val Primary = Color(0xFFB9A3E8)
    val Good = Color(0xFF8FD1A8)
    val Warn = Color(0xFFF0B86E)
    val Text = Color(0xFFECE8F4)
    val Muted = Color(0xFF9A92AB)
}

private val Scheme = darkColorScheme(
    primary = Nocturno.Primary, onPrimary = Color(0xFF14111B),
    secondary = Nocturno.Good, onSecondary = Color(0xFF0F1A13),
    background = Nocturno.Background, onBackground = Nocturno.Text,
    surface = Nocturno.Surface, onSurface = Nocturno.Text,
    surfaceVariant = Nocturno.SurfaceHigh, onSurfaceVariant = Nocturno.Muted,
    secondaryContainer = Color(0xFF3A3150), onSecondaryContainer = Nocturno.Text,
    error = Color(0xFFF2A0A0),
)

@Composable
fun NimbeatTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = Scheme, content = content)
