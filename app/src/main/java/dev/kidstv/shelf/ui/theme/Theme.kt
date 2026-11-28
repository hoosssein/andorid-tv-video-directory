package dev.kidstv.shelf.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme

object ShelfColors {
    val Background = Color(0xFF10142A)
    val Surface = Color(0xFF1B2142)
    val SurfaceHigh = Color(0xFF262D57)
    val Ink = Color(0xFFF1F3FF)
    val Muted = Color(0xFFAAB2D9)
    val Accent = Color(0xFFFFC94D)
    val Good = Color(0xFF5FD08F)
    val Warn = Color(0xFFF0B066)

    /** Bright tile colors. A folder or video always gets the same color from its name. */
    private val tiles = listOf(
        Color(0xFF3B5BDB), Color(0xFFE8684A), Color(0xFF2F9E6E), Color(0xFF9C5BD9),
        Color(0xFFD9467A), Color(0xFF1F9BB5), Color(0xFFC98A1A),
    )

    fun tileFor(name: String): Color = tiles[(name.hashCode() and Int.MAX_VALUE) % tiles.size]
}

@Composable
fun ShelfTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = ShelfColors.Accent,
            onPrimary = ShelfColors.Background,
            background = ShelfColors.Background,
            onBackground = ShelfColors.Ink,
            surface = ShelfColors.Surface,
            onSurface = ShelfColors.Ink,
            surfaceVariant = ShelfColors.SurfaceHigh,
            onSurfaceVariant = ShelfColors.Muted,
        ),
        content = content,
    )
}
