package pl.bobrnikuj.tv.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val BobrBackground = Color(0xFF100B08)
val BobrSurface = Color(0xFF1D1511)
val BobrSurfaceHigh = Color(0xFF2A1F18)
val BobrAccent = Color(0xFFD08A50)
val BobrFocus = Color(0xFFF0B175)
val BobrTextPrimary = Color(0xFFF7F0E9)
val BobrTextSecondary = Color(0xFFC9B8A9)
val BobrError = Color(0xFFD96A5B)
val BobrProgress = Color(0xFFC98B54)
val BobrDarkText = Color(0xFF17110D)

private val BobrColorScheme = darkColorScheme(
    primary = BobrAccent,
    onPrimary = BobrBackground,
    secondary = BobrFocus,
    onSecondary = BobrBackground,
    background = BobrBackground,
    onBackground = BobrTextPrimary,
    surface = BobrSurface,
    onSurface = BobrTextPrimary,
    surfaceVariant = BobrSurfaceHigh,
    onSurfaceVariant = BobrTextSecondary,
    error = BobrError,
    onError = BobrBackground,
)

@Composable
fun BobrnikujTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = BobrColorScheme,
        content = content,
    )
}
