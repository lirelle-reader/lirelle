package app.tfdn.lirelle.feature.history

import androidx.compose.ui.graphics.Color
import app.tfdn.lirelle.feature.history.notebook.parseHexColor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate
import kotlinx.datetime.Month
import kotlinx.datetime.YearMonth

class FeatureHistoryKmpTest {

    @Test
    fun formatMonthYearIncludesYearAndMonthName() {
        val en = formatMonthYear(YearMonth(2026, Month.JANUARY), "en-US")
        assertTrue(en.contains("2026"), "Expected year in '$en'")
        assertTrue(en.startsWith("Jan"), "Expected capitalized month in '$en'")

        val fr = formatMonthYear(YearMonth(2026, Month.JANUARY), "fr-FR")
        assertTrue(fr.contains("2026"), "Expected year in '$fr'")
        assertTrue(fr.startsWith("Janv"), "Expected capitalized French month in '$fr'")
    }

    @Test
    fun formatMediumAndLongDatesIncludeYear() {
        val date = LocalDate(2026, Month.MARCH, 15)
        val medium = formatMediumDate(date, "en-US")
        val long = formatLongDate(date, "en-US")
        assertTrue(medium.contains("2026") && medium.contains("15"), "Unexpected medium date: '$medium'")
        assertTrue(long.contains("2026") && long.contains("15"), "Unexpected long date: '$long'")
    }

    @Test
    fun formatOneDecimalKeepsSingleFractionDigit() {
        assertEquals("4.0", formatOneDecimal(4.0, "en-US"))
        assertEquals("4.5", formatOneDecimal(4.5, "en-US"))
        assertEquals("4,5", formatOneDecimal(4.5, "fr-FR"))
    }

    @Test
    fun formatMonthSymbolsReturnNonBlankText() {
        val short = formatMonthShort(1, "en-US")
        val full = formatMonthFullStandalone(1, "en-US")
        val narrow = formatMonthNarrowStandalone(1, "en-US")
        assertTrue(short.isNotBlank() && !short.endsWith("."), "Unexpected short month: '$short'")
        assertTrue(full.equals("January", ignoreCase = true), "Unexpected full month: '$full'")
        assertEquals("J", narrow)
    }

    @Test
    fun formatIntegerCountFormatsZeroAndPositiveValues() {
        assertEquals(listOf(0), formatIntegerCount(0).mapNotNull { it.digitToIntOrNull() })
        assertEquals(listOf(1, 2, 3, 4), formatIntegerCount(1234).mapNotNull { it.digitToIntOrNull() })
    }

    @Test
    fun parseHexColorParsesValidHexAndFallsBackOnInvalid() {
        assertEquals(Color(0xFF38BDF8L), parseHexColor("#38BDF8"))
        assertEquals(Color(0xFF4ADE80L), parseHexColor("4ade80"))
        assertEquals(Color(0xFFFACC15L), parseHexColor("not-a-color"))
    }
}
