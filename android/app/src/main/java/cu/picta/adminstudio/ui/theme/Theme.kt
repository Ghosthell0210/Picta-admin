package cu.picta.adminstudio.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val PictaNavy = Color(0xFF05071F)
val PictaSurface = Color(0xFF0B0F2E)
val PictaCard = Color(0xFF13183D)
val PictaCardAlt = Color(0xFF1B214F)
val PictaOrange = Color(0xFFF97316)
val PictaAmber = Color(0xFFFBBF24)
val PictaGreen = Color(0xFF22C55E)
val PictaRed = Color(0xFFEF4444)
val PictaTextPrimary = Color(0xFFF8FAFC)
val PictaTextMuted = Color(0xFF94A3B8)

private val PictaDarkScheme = darkColorScheme(
    primary = PictaOrange,
    onPrimary = Color.White,
    secondary = PictaAmber,
    onSecondary = PictaNavy,
    background = PictaNavy,
    onBackground = PictaTextPrimary,
    surface = PictaSurface,
    onSurface = PictaTextPrimary,
    surfaceVariant = PictaCard,
    onSurfaceVariant = PictaTextMuted,
    error = PictaRed,
    onError = Color.White
)

@Composable
fun PictaAdminTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = PictaDarkScheme,
        content = content
    )
}
