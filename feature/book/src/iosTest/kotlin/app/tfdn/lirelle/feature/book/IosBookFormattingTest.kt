package app.tfdn.lirelle.feature.book

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.datetime.LocalDate

class IosBookFormattingTest {

    @Test
    fun dateTextFormatsInstantForLocale() {
        val instant = Instant.parse("2026-03-04T12:00:00Z")
        val en = dateText(instant, "en_US")
        val fr = dateText(instant, "fr_FR")
        assertTrue(en.contains("2026"), "Expected year in '$en'")
        assertTrue(fr.contains("2026"), "Expected year in '$fr'")
    }

    @Test
    fun shortAndWeekdayDatesFormatLocalDate() {
        val date = LocalDate(2026, 3, 4)
        val short = formatShortDate(date, "en_US")
        val weekday = formatWeekdayShortDate(date, "en_US")
        assertTrue(short.contains("4"), "Expected day in '$short'")
        assertTrue(weekday.contains("4"), "Expected day in '$weekday'")
    }

    @Test
    fun shortTimeFormatsInstant() {
        val instant = Instant.parse("2026-03-04T14:30:00Z")
        val time = formatShortTime(instant, "en_US")
        assertTrue(time.isNotBlank())
    }

    @Test
    fun languageNameTranslatesKnownCodesAndPreservesUnknown() {
        assertEquals("French", languageName("fr", "en_US"))
        assertEquals("Anglais", languageName("en", "fr_FR"))
        assertEquals("Français", languageName("fr-FR", "fr_FR"))
        assertEquals("zz-unknown", languageName("zz-unknown", "en_US"))
        assertEquals("", languageName("", "en_US"))
    }
}
