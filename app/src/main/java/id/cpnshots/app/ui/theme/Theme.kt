package id.cpnshots.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val NavyPrimary = Color(0xFF0D47A1)
val BlueSecondary = Color(0xFF1565C0)
val AmberAccent = Color(0xFFFFB300)
val SurfaceBg = Color(0xFFF5F7FB)
val CardBg = Color(0xFFFFFFFF)
val SuccessGreen = Color(0xFF2E7D32)
val ErrorRed = Color(0xFFC62828)
val TextDark = Color(0xFF1A202C)
val TextMuted = Color(0xFF5A6577)

private val LightColorScheme = lightColorScheme(
    primary = NavyPrimary,
    onPrimary = Color.White,
    secondary = BlueSecondary,
    onSecondary = Color.White,
    tertiary = AmberAccent,
    background = SurfaceBg,
    surface = CardBg,
    onBackground = TextDark,
    onSurface = TextDark
)

@Composable
fun CPNSHotsTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LightColorScheme,
        content = content
    )
}
