package app.tfdn.lirelle.feature.book

import app.tfdn.lirelle.core.downloads.model.DownloadFormat
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.library.model.BookDetail
import app.tfdn.lirelle.core.library.model.BookFile
import app.tfdn.lirelle.core.library.model.BookFileKind
import app.tfdn.lirelle.core.library.model.CoverShape
import app.tfdn.lirelle.core.library.model.MediaProfile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FeatureBookKmpTest {

    @Test
    fun durationPartsSplitsHoursAndMinutes() {
        assertEquals(DurationParts(hours = 1, minutes = 2), durationParts(3_725))
        assertEquals(DurationParts(hours = 0, minutes = 0), durationParts(59))
        assertEquals(DurationParts(hours = 10, minutes = 0), durationParts(36_000))
    }

    @Test
    fun ratingTextFormatsAccordingToLocaleTag() {
        assertEquals("4,5", ratingText(4.5f, "fr-FR"))
        assertEquals("4.5", ratingText(4.5f, "en-US"))
        assertEquals("4", ratingText(4f, "en-US"))
    }

    @Test
    fun fileEntriesGroupsAudioByFormatAndPutsPrimaryFirst() {
        val entries = fileEntries(
            listOf(
                BookFile(
                    id = FileId("a1"),
                    kind = BookFileKind.Audio,
                    format = "MP3",
                    sizeBytes = 1_000L,
                    isPrimary = false,
                    narrationSeconds = 60L,
                    chapterCount = null,
                ),
                BookFile(
                    id = FileId("a2"),
                    kind = BookFileKind.Audio,
                    format = "MP3",
                    sizeBytes = 2_000L,
                    isPrimary = false,
                    narrationSeconds = 90L,
                    chapterCount = null,
                ),
                BookFile(
                    id = FileId("t1"),
                    kind = BookFileKind.Text,
                    format = "EPUB",
                    sizeBytes = 500L,
                    isPrimary = true,
                    narrationSeconds = null,
                    chapterCount = null,
                ),
            ),
        )
        assertEquals(2, entries.size)
        assertTrue(entries[0].isPrimary)
        assertEquals("EPUB", entries[0].format)
        assertEquals(2, entries[1].fileCount)
        assertEquals(3_000L, entries[1].sizeBytes)
        assertEquals(150L, entries[1].narrationSeconds)
    }

    @Test
    fun openingsRespectKeptFormatsWhenOffline() {
        val book = BookDetail(
            id = BookId("b1"),
            title = "Sample",
            subtitle = null,
            authors = emptyList(),
            series = null,
            coverUrl = null,
            coverShape = CoverShape.Portrait,
            media = MediaProfile.ReadAlong,
            description = null,
            genres = emptyList(),
            rating = null,
            pageCount = null,
            publishedYear = null,
            publisher = null,
            language = null,
            isbn = null,
            libraryName = "",
            addedAt = null,
            narrators = emptyList(),
            collections = emptyList(),
            files = listOf(
                BookFile(
                    id = FileId("t1"),
                    kind = BookFileKind.ReadAlongEpub,
                    format = "EPUB",
                    sizeBytes = null,
                    isPrimary = true,
                    narrationSeconds = null,
                    chapterCount = null,
                ),
                BookFile(
                    id = FileId("a1"),
                    kind = BookFileKind.Audio,
                    format = "M4B",
                    sizeBytes = null,
                    isPrimary = false,
                    narrationSeconds = null,
                    chapterCount = null,
                ),
            ),
            readState = null,
            startedAt = null,
        )
        val offlineTextOnly = Openings(book, kept = setOf(DownloadFormat.Text))
        assertTrue(offlineTextOnly.read)
        assertFalse(offlineTextOnly.narrate)
        assertFalse(offlineTextOnly.listen)

        val online = Openings(book, kept = null)
        assertTrue(online.read)
        assertTrue(online.narrate)
        assertTrue(online.listen)
    }
}
