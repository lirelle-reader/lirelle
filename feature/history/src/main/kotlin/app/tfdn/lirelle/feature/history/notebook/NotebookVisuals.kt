package app.tfdn.lirelle.feature.history.notebook

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import app.tfdn.lirelle.feature.history.R
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.time.Instant
import kotlin.time.toJavaInstant

private val HexRegex = Regex("^#?[0-9A-Fa-f]{6}$")
private const val OpaqueAlphaMask = 0xFF000000L
private const val HexRadix = 16
private const val DefaultYellowArgb = 0xFFFACC15L

internal val BuiltInHighlightHexes: List<String> = listOf(
    "#FACC15",
    "#4ADE80",
    "#38BDF8",
    "#F472B6",
)

/**
 * Pure Kotlin `#RRGGBB` parser (KMP / Compose Multiplatform friendly — no `android.graphics.Color`).
 */
internal fun parseHexColor(raw: String): Color {
    val trimmed = raw.trim()
    if (!HexRegex.matches(trimmed)) return Color(DefaultYellowArgb)
    val digits = trimmed.removePrefix("#")
    val rgb = digits.toLongOrNull(HexRadix) ?: return Color(DefaultYellowArgb)
    return Color(OpaqueAlphaMask or rgb)
}

/** Returns the default localized name for built-in highlight colours, or the uppercase hex code. */
@Composable
internal fun defaultColorLabel(hex: String): String = when (hex.uppercase(Locale.ROOT)) {
    "#FACC15" -> stringResource(R.string.notebook_color_yellow)
    "#4ADE80" -> stringResource(R.string.notebook_color_green)
    "#38BDF8" -> stringResource(R.string.notebook_color_blue)
    "#F472B6" -> stringResource(R.string.notebook_color_pink)
    else -> hex.uppercase(Locale.ROOT)
}

/** Resolves a custom synced name for [hex], falling back to [defaultColorLabel]. */
@Composable
internal fun resolvedColorLabel(hex: String, customNames: Map<String, String>): String {
    val upper = hex.uppercase(Locale.ROOT)
    val custom = customNames[upper]?.trim()
    return if (!custom.isNullOrEmpty()) custom else defaultColorLabel(upper)
}

internal fun formatNotebookDate(instant: Instant): String =
    DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
        .withLocale(Locale.getDefault())
        .withZone(ZoneId.systemDefault())
        .format(instant.toJavaInstant())
