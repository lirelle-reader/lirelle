package app.tfdn.lirelle.wear.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.MaterialTheme

private val LirelleWearColors = ColorScheme(
    primary = Color(0xFFF2B544),
    onPrimary = Color(0xFF1B1E2E),
    primaryContainer = Color(0xFF1F2A55),
    onPrimaryContainer = Color(0xFFF5F2EA),
    secondary = Color(0xFFA8B5E0),
    onSecondary = Color(0xFF121626),
    secondaryContainer = Color(0xFF161A2B),
    onSecondaryContainer = Color(0xFFF5F2EA),
    background = Color(0xFF000000),
    onBackground = Color(0xFFF5F2EA),
    surfaceContainer = Color(0xFF161A2B),
    surfaceContainerLow = Color(0xFF111422),
    surfaceContainerHigh = Color(0xFF1E243B),
    onSurface = Color(0xFFF5F2EA),
    onSurfaceVariant = Color(0xFFA4ABC2),
)

@Composable
fun LirelleWearTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LirelleWearColors,
        content = content,
    )
}
