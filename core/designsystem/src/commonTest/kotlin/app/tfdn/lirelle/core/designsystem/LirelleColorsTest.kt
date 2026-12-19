package app.tfdn.lirelle.core.designsystem

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertTrue

class LirelleColorsTest {

    /** Relative luminance, as WCAG 2 defines it. */
    private fun luminance(color: Color): Double {
        fun linear(channel: Float): Double {
            val value = channel.toDouble()
            return if (value <= 0.04045) value / 12.92 else ((value + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * linear(color.red) + 0.7152 * linear(color.green) + 0.0722 * linear(color.blue)
    }

    /** Contrast ratio between two colours, as WCAG 2 defines it. */
    private fun contrast(first: Color, second: Color): Double {
        val a = luminance(first)
        val b = luminance(second)
        return (max(a, b) + 0.05) / (min(a, b) + 0.05)
    }

    private fun assertSelectedDestinationStandsOut(colors: ColorScheme) {
        // The selected destination is a secondaryContainer pill laid on the navigation bar
        // (surfaceContainer) or on the rail (surface): it must be told from both.
        assertTrue(contrast(colors.secondaryContainer, colors.surfaceContainer) >= 1.5)
        assertTrue(contrast(colors.secondaryContainer, colors.surface) >= 1.5)
        // Its icon is drawn on the pill.
        assertTrue(contrast(colors.onSecondaryContainer, colors.secondaryContainer) >= 7.0)
    }

    @Test
    fun `the selected destination stands out in the light theme`() {
        assertSelectedDestinationStandsOut(LirelleLightColors)
    }

    @Test
    fun `the selected destination stands out in the dark theme`() {
        assertSelectedDestinationStandsOut(LirelleDarkColors)
    }

    @Test
    fun `the contrast ratio is the one of WCAG`() {
        assertTrue(abs(contrast(Color.Black, Color.White) - 21.0) <= 0.001)
        assertTrue(abs(contrast(Color.White, Color.White) - 1.0) <= 0.001)
    }
}
