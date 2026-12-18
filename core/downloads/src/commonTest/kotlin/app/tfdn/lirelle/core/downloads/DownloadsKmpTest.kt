package app.tfdn.lirelle.core.downloads

import app.tfdn.lirelle.core.downloads.engine.Conditions
import app.tfdn.lirelle.core.downloads.engine.PartFile
import app.tfdn.lirelle.core.downloads.engine.Step
import app.tfdn.lirelle.core.downloads.engine.StepFiles
import app.tfdn.lirelle.core.downloads.engine.isKindOf
import app.tfdn.lirelle.core.downloads.engine.nextBook
import app.tfdn.lirelle.core.downloads.engine.steps
import app.tfdn.lirelle.core.downloads.engine.waitReason
import app.tfdn.lirelle.core.downloads.model.DownloadFormat
import app.tfdn.lirelle.core.downloads.model.DownloadedBook
import app.tfdn.lirelle.core.downloads.model.FileKind
import app.tfdn.lirelle.core.downloads.model.FileSource
import app.tfdn.lirelle.core.downloads.model.FormatRecord
import app.tfdn.lirelle.core.downloads.model.FormatState
import app.tfdn.lirelle.core.downloads.model.PlannedFile
import app.tfdn.lirelle.core.downloads.model.WaitReason
import app.tfdn.lirelle.core.downloads.store.DownloadFiles
import app.tfdn.lirelle.core.downloads.store.DownloadSettings
import app.tfdn.lirelle.core.downloads.store.StoredDownloads
import app.tfdn.lirelle.core.downloads.store.book
import app.tfdn.lirelle.core.downloads.store.stored
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.library.net.NetworkState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.serialization.json.Json
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem

class DownloadsKmpTest {

    @Test
    fun downloadFilesSharesEpubPathsAndStopsMakingFoldersAfterClose() {
        val fs = FakeFileSystem()
        val files = DownloadFiles("/downloads".toPath(), fs)
        val bookId = BookId("book-1")

        val textEpub = files.file(bookId, DownloadFormat.Text, "f1.epub")
        val narrationEpub = files.file(bookId, DownloadFormat.Narration, "f1.epub")
        assertEquals(textEpub, narrationEpub)

        val textDir = assertNotNull(textEpub.parent)
        assertTrue(files.folders.make(textDir))
        assertTrue(fs.exists(textDir))

        files.folders.close()
        val afterClose = files.file(BookId("book-2"), DownloadFormat.Audiobook, "01.mp3")
        val afterCloseDir = assertNotNull(afterClose.parent)
        assertFalse(files.folders.make(afterCloseDir))
        assertFalse(fs.exists(afterCloseDir))
    }

    @Test
    fun fileChecksDetectPdfAndPictureHeadersWithOkio() {
        val fs = FakeFileSystem()
        val root = "/checks".toPath()
        fs.createDirectories(root)

        val pdf = root / "doc.pdf"
        fs.write(pdf) { writeUtf8("%PDF-1.7\n") }
        assertTrue(FileKind.Pdf.isKindOf(pdf, fs))

        val notPdf = root / "err.pdf"
        fs.write(notPdf) { writeUtf8("<html>error</html>") }
        assertFalse(FileKind.Pdf.isKindOf(notPdf, fs))

        val png = root / "page.png"
        fs.write(png) { write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00)) }
        assertTrue(FileKind.Page.isKindOf(png, fs))

        val webp = root / "page.webp"
        fs.write(webp) { writeUtf8("RIFF0000WEBP") }
        assertTrue(FileKind.Page.isKindOf(webp, fs))

        val html = root / "page.html"
        fs.write(html) { writeUtf8("<html>404</html>") }
        assertFalse(FileKind.Page.isKindOf(html, fs))
    }

    @Test
    fun partFileResumesMatchingVersionAndCompletesAtomically() {
        val fs = FakeFileSystem()
        val files = DownloadFiles("/downloads".toPath(), fs)
        val bookId = BookId("book-1")
        val planned = PlannedFile(
            name = "01.mp3",
            source = FileSource.AudioAsset("a1"),
            version = "etag-1",
            expectedBytes = 5,
            resumable = true,
            kind = FileKind.Audio,
        )
        val target = files.file(bookId, DownloadFormat.Audiobook, planned.name)
        val part = files.part(bookId, DownloadFormat.Audiobook, planned.name)
        val partFile = PartFile(target, part, fs)

        partFile.begin("etag-1", files.folders)
        fs.write(part) { writeUtf8("hello") }
        assertEquals(5L, partFile.resumableBytes(planned))

        partFile.complete()
        assertTrue(fs.exists(target))
        assertFalse(fs.exists(part))
        assertEquals("hello", fs.read(target) { readUtf8() })
    }

    @Test
    fun queueRulesOrderStepsAndRespectNetworkConditions() {
        val t1 = Instant.fromEpochMilliseconds(1_000L)
        val t2 = Instant.fromEpochMilliseconds(2_000L)
        val bookA = DownloadedBook(
            bookId = BookId("a"),
            formats = listOf(
                FormatRecord(
                    format = DownloadFormat.Text,
                    state = FormatState.Queued,
                    files = emptyList(),
                    fileId = null,
                    version = null,
                    askedAt = t2,
                ),
                FormatRecord(
                    format = DownloadFormat.Narration,
                    state = FormatState.Queued,
                    files = emptyList(),
                    fileId = null,
                    version = null,
                    askedAt = t2,
                ),
            ),
            downloadedAt = t2,
            lastOpenedAt = null,
        )
        val bookB = DownloadedBook(
            bookId = BookId("b"),
            formats = listOf(
                FormatRecord(
                    format = DownloadFormat.Audiobook,
                    state = FormatState.Queued,
                    files = emptyList(),
                    fileId = null,
                    version = null,
                    askedAt = t1,
                    anyNetwork = true,
                ),
            ),
            downloadedAt = t1,
            lastOpenedAt = null,
        )

        assertEquals(
            listOf(
                Step(DownloadFormat.Text, StepFiles.All),
                Step(DownloadFormat.Narration, StepFiles.EpubOnly),
                Step(DownloadFormat.Narration, StepFiles.All),
            ),
            steps(bookA),
        )

        val metered = Conditions(NetworkState(online = true, unmetered = false), allowMetered = false)
        assertEquals(WaitReason.UnmeteredOnly, waitReason(bookA.formats.first(), metered))
        assertNull(waitReason(bookB.formats.first(), metered))
        assertEquals(bookB.bookId, nextBook(listOf(bookA, bookB), metered)?.bookId)
    }

    @Test
    fun storedDownloadsRoundTripsThroughJson() {
        val at = Instant.fromEpochMilliseconds(1_700_000_000_000L)
        val book = DownloadedBook(
            bookId = BookId("book-42"),
            formats = listOf(
                FormatRecord(
                    format = DownloadFormat.Text,
                    state = FormatState.Complete(bytes = 4_096L),
                    files = listOf(
                        PlannedFile(
                            name = "f1.epub",
                            source = FileSource.Whole(FileId("f1")),
                            version = "v2",
                            expectedBytes = 4_096L,
                            resumable = true,
                            kind = FileKind.Epub,
                        ),
                    ),
                    fileId = FileId("f1"),
                    version = "v2",
                    askedAt = at,
                ),
            ),
            downloadedAt = at,
            lastOpenedAt = null,
        )

        val json = Json { ignoreUnknownKeys = true }
        val encoded = json.encodeToString(StoredDownloads.serializer(), StoredDownloads(listOf(book.stored())))
        val decoded = json.decodeFromString(StoredDownloads.serializer(), encoded)

        assertEquals(listOf(book), decoded.books.map { it.book() })
        assertEquals(
            DownloadSettings(allowMetered = false, seriesFormats = setOf(DownloadFormat.Text)),
            DownloadSettings(),
        )
    }
}
