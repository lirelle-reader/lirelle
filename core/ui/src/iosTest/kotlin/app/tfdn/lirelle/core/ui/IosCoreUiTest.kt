package app.tfdn.lirelle.core.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import platform.Foundation.NSLocale
import platform.Foundation.NSTimeZone
import platform.Foundation.timeZoneWithName

class IosCoreUiTest {

    @Test
    fun `relativeTime returns justNow under one minute and formatted text beyond`() {
        val now = Instant.parse("2026-06-15T12:00:00Z")
        assertEquals("Just now", relativeTime(now - 30.seconds, now, justNow = "Just now"))
        assertEquals("Just now", relativeTime(now + 10.seconds, now, justNow = "Just now"))
        val twoHoursAgo = relativeTime(now - 2.hours, now, justNow = "Just now")
        assertTrue(twoHoursAgo.isNotBlank())
        assertFalse(twoHoursAgo == "Just now")
    }

    @Test
    fun `formatFileSize formats bytes using decimal units`() {
        val formatted = formatFileSize(412_000_000L)
        assertTrue(formatted.contains("412"))
    }

    @Test
    fun `formatDayLabel distinguishes today yesterday same year and other year`() {
        val utc = NSTimeZone.timeZoneWithName("UTC")!!
        val enUs = NSLocale("en_US")
        val words = DayWords(today = "today", yesterday = "yesterday")
        val now = Instant.parse("2026-06-15T12:00:00Z")

        assertEquals("today", formatDayLabel(Instant.parse("2026-06-15T08:00:00Z"), now, words, enUs, utc))
        assertEquals("yesterday", formatDayLabel(Instant.parse("2026-06-14T23:00:00Z"), now, words, enUs, utc))

        val earlierThisYear = formatDayLabel(Instant.parse("2026-03-04T10:00:00Z"), now, words, enUs, utc)
        assertTrue(earlierThisYear.contains("Mar"))
        assertFalse(earlierThisYear.contains("2026"))
        assertFalse(earlierThisYear.contains(' '))

        val lastYear = formatDayLabel(Instant.parse("2025-11-02T10:00:00Z"), now, words, enUs, utc)
        assertTrue(lastYear.contains("2025"))
        assertFalse(lastYear.contains(' '))
    }

    @Test
    fun `simpleTextOf strips html tags and unescapes entities`() {
        val result = simpleTextOf("<p>Hello &amp; <b>world</b></p><p>Next<br/>line &amp;lt;tag&amp;gt;</p>")
        assertEquals("Hello & world\n\nNext\nline &lt;tag&gt;", result.text)
    }
}
