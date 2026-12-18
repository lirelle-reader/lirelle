package app.tfdn.lirelle.core.audio

import app.tfdn.lirelle.core.audio.narration.decodeStoredReadAlong
import app.tfdn.lirelle.core.audio.narration.encodeGzip
import app.tfdn.lirelle.core.audio.narration.playlist
import app.tfdn.lirelle.core.audio.narration.spineEntries
import app.tfdn.lirelle.core.audio.narration.storedReadAlong
import app.tfdn.lirelle.core.audio.settings.MaxSkipSeconds
import app.tfdn.lirelle.core.audio.settings.MaxSpeed
import app.tfdn.lirelle.core.audio.settings.MinSkipSeconds
import app.tfdn.lirelle.core.audio.settings.MinSpeed
import app.tfdn.lirelle.core.audio.settings.PlayerSettings
import app.tfdn.lirelle.core.audio.settings.toValidSpeed
import app.tfdn.lirelle.core.audio.timer.ResumeRewind
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.library.model.OverlayItem
import app.tfdn.lirelle.core.library.model.OverlayResource
import app.tfdn.lirelle.core.library.model.OverlaySection
import app.tfdn.lirelle.core.library.model.ReadAlongPlaylist
import app.tfdn.lirelle.core.library.model.SpineEntry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import okio.IOException

class AudioKmpTest {

    @Test
    fun playerSettingsNormalizesBoundsAndSpeedStep() {
        val raw = PlayerSettings(backSeconds = 1, forwardSeconds = 120, lastSpeed = 1.23f)
        val normalized = raw.normalized()

        assertEquals(MinSkipSeconds, normalized.backSeconds)
        assertEquals(MaxSkipSeconds, normalized.forwardSeconds)
        assertEquals(1.25f, normalized.lastSpeed)
        assertEquals(MinSpeed, 0.1f.toValidSpeed())
        assertEquals(MaxSpeed, 5.0f.toValidSpeed())
        assertEquals(1.0f, Float.NaN.toValidSpeed())
    }

    @Test
    fun resumeRewindClampsAtStartAndRespectsEnabledFlag() {
        assertEquals(8_000L, ResumeRewind.resumeAt(positionMs = 10_000L, pausedForMs = 60_000L, enabled = true))
        assertEquals(0L, ResumeRewind.resumeAt(positionMs = 1_000L, pausedForMs = 60_000L, enabled = true))
        assertEquals(10_000L, ResumeRewind.resumeAt(positionMs = 10_000L, pausedForMs = 3_600_000L, enabled = false))
    }

    @Test
    fun storedReadAlongRoundTripsThroughPlatformGzip() {
        val bookId = BookId("book-1")
        val fileId = FileId("file-1")
        val playlist = ReadAlongPlaylist(
            bookId = bookId,
            fileId = fileId,
            durationMs = 12_500L,
            items = listOf(
                OverlayItem(0, "ch1.xhtml", "s1", "a1.mp3", 0L, 4_000L),
                OverlayItem(0, "ch1.xhtml", "s2", "a1.mp3", 4_000L, null),
            ),
            sections = listOf(OverlaySection(0, "ch1.xhtml", "Chapter 1")),
            resources = listOf(OverlayResource("a1.mp3", "audio/mpeg", 42_000L)),
        )
        val spine = listOf(SpineEntry(0, "ch1.xhtml", 2_048L))

        val encoded = storedReadAlong(fileId, "v1", playlist, spine).encodeGzip()
        val decoded = decodeStoredReadAlong(encoded)

        assertEquals(bookId, decoded.bookId)
        assertEquals(fileId, decoded.fileId)
        assertEquals("v1", decoded.contentVersion)
        assertEquals(playlist, assertNotNull(decoded.playlist()))
        assertEquals(spine, decoded.spineEntries())
    }

    @Test
    fun corruptGzipInputThrowsIoException() {
        assertFailsWith<IOException> {
            decodeStoredReadAlong(byteArrayOf(0x00, 0x01, 0x02, 0x03))
        }
        assertFailsWith<IOException> {
            decodeStoredReadAlong(byteArrayOf())
        }
    }
}
