package app.tfdn.lirelle.feature.book

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import app.tfdn.lirelle.core.designsystem.LirelleTheme
import app.tfdn.lirelle.core.downloads.model.DownloadFormat
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.library.model.BookDetail
import app.tfdn.lirelle.core.library.model.BookFile
import app.tfdn.lirelle.core.library.model.BookFileKind
import app.tfdn.lirelle.core.library.model.BookReading
import app.tfdn.lirelle.core.library.model.FileReading
import app.tfdn.lirelle.core.library.model.MediaProfile
import app.tfdn.lirelle.core.library.model.ReadState
import app.tfdn.lirelle.core.testing.sampleBookDetail
import app.tfdn.lirelle.core.ui.Loadable
import app.tfdn.lirelle.feature.book.download.BookDownloadUiState
import app.tfdn.lirelle.feature.book.download.DownloadSituation
import app.tfdn.lirelle.feature.book.download.FormatsPrimaryNoticeTag
import app.tfdn.lirelle.feature.book.download.FormatsSheetContent
import app.tfdn.lirelle.feature.book.download.FormatsSheetState
import app.tfdn.lirelle.feature.book.download.TextAndAudiobook
import com.google.common.truth.Truth.assertThat
import kotlin.time.Instant
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp")
class BookFormatsUiTest {

    @get:Rule
    val compose = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Suppress("LongParameterList")
    private fun file(
        id: String,
        format: String,
        primary: Boolean = false,
        kind: BookFileKind = BookFileKind.Text,
        size: Long = 1_500_000L,
        narrationSeconds: Long? = null,
    ) = BookFile(FileId(id), kind, format, size, primary, narrationSeconds, chapterCount = null)

    private fun epubAndMobi(readState: ReadState = ReadState.Reading) = sampleBookDetail().copy(
        media = MediaProfile.TextOnly,
        readState = readState,
        files = listOf(file("10", "EPUB", primary = true), file("20", "MOBI")),
    )

    private fun epubAndPdf() = sampleBookDetail().copy(
        media = MediaProfile.TextOnly,
        readState = ReadState.Reading,
        files = listOf(file("10", "EPUB", primary = true), file("30", "PDF", size = 9_400_000L)),
    )

    private fun readAlongAndPlain() = sampleBookDetail().copy(
        media = MediaProfile.ReadAlong,
        readState = ReadState.Reading,
        files = listOf(
            file("10", "EPUB", primary = true, kind = BookFileKind.ReadAlongEpub, narrationSeconds = 36_000L),
            file("11", "EPUB", primary = false, kind = BookFileKind.Text),
        ),
    )

    private fun reading(vararg entries: FileReading) = BookReading(
        progressPercent = entries.maxByOrNull { it.positionAt ?: Instant.DISTANT_PAST }?.progressPercent,
        lastReadAt = entries.mapNotNull { it.positionAt }.maxOrNull(),
        totalSeconds = 3_600L,
        sessionCount = 3,
        page = entries.maxByOrNull { it.positionAt ?: Instant.DISTANT_PAST }?.page,
        positionAt = entries.mapNotNull { it.positionAt }.maxOrNull(),
        files = entries.associateBy { it.fileId },
    )

    @Suppress("LongParameterList")
    private fun showBook(
        book: BookDetail,
        bookReading: BookReading? = null,
        offline: Boolean = false,
        mayDownload: Boolean = true,
        onRead: (BookId, Boolean, FileId?) -> Unit = { _, _, _ -> },
        onReadComic: (BookId, Boolean, FileId?) -> Unit = { _, _, _ -> },
        fontScale: Float = 1f,
    ): () -> Unit {
        var state by mutableStateOf(
            BookUiState(
                book = Loadable.Ready(book),
                reading = bookReading,
                offline = offline,
                keptFormats = if (offline) setOf(DownloadFormat.Text) else emptySet(),
            ),
        )
        compose.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
                LirelleTheme {
                    BookContent(
                        state = state,
                        onBack = {},
                        onRetry = {},
                        onRefresh = {},
                        onOpenBook = {},
                        onOpenAuthor = {},
                        onOpenGenre = {},
                        onRead = onRead,
                        onListen = { _, _ -> },
                        onNarrate = {},
                        onReadComic = onReadComic,
                        download = BookDownloadUiState(allowed = mayDownload),
                        onOpenFormatSheet = { state = state.copy(formatSheetOpen = true) },
                        onCloseFormatSheet = { state = state.copy(formatSheetOpen = false) },
                        onSelectFormat = { fid ->
                            state = state.copy(selectedFileId = fid, formatSheetOpen = false)
                        },
                    )
                }
            }
        }
        return { state = state.copy(formatSheetOpen = true) }
    }

    @Test
    fun `single-format book and read-along with plain EPUB hide the selector pill`() {
        showBook(readAlongAndPlain())
        compose.onAllNodesWithTag(FormatPickerTag).fetchSemanticsNodes().let { assertThat(it).isEmpty() }
    }

    @Test
    fun `EPUB and MOBI book shows pill, defaults to most recently read, and switches active format`() {
        val t1 = Instant.parse("2026-12-01T10:00:00Z")
        val t2 = Instant.parse("2026-12-05T10:00:00Z")
        val readCalls = mutableListOf<Triple<BookId, Boolean, FileId?>>()
        showBook(
            book = epubAndMobi(),
            bookReading = reading(
                FileReading(FileId("10"), progressPercent = 38, positionAt = t2),
                FileReading(FileId("20"), progressPercent = 12, positionAt = t1),
            ),
            onRead = { id, fromStart, fid -> readCalls += Triple(id, fromStart, fid) },
        )

        // Most recently read (EPUB, 38%) is active.
        compose.onNodeWithTag(FormatPickerTag).assertIsDisplayed().assertTextContains("EPUB")
        compose.onNodeWithTag(MainActionTag).assertTextContains("38%", substring = true)

        // Open sheet and select MOBI.
        compose.onNodeWithTag(FormatPickerTag).performClick()
        compose.onNodeWithTag(FormatSheetTag).assertIsDisplayed()
        compose.onNodeWithTag(formatOptionTag(FileId("20"))).performClick()

        // Ring and pill switch to MOBI (12%).
        compose.onNodeWithTag(FormatPickerTag).assertTextContains("MOBI")
        compose.onNodeWithTag(MainActionTag).assertTextContains("12%", substring = true)
        compose.onNodeWithTag(ActiveFileTag, useUnmergedTree = true).assertExists()

        // Tapping Read opens MOBI.
        compose.onNodeWithTag(MainActionTag).performClick()
        assertThat(readCalls).containsExactly(Triple(sampleBookDetail().id, false, FileId("20")))
    }

    @Test
    fun `unopened secondary format on a Read book shows Start instead of Read again`() {
        showBook(
            book = epubAndMobi(readState = ReadState.Read),
            bookReading = reading(FileReading(FileId("10"), 100, positionAt = Instant.parse("2026-12-01T10:00:00Z"))),
        )

        compose.onNodeWithTag(FormatPickerTag).performClick()
        compose.onNodeWithTag(formatOptionTag(FileId("20"))).performClick()

        val spoken = compose.onNodeWithTag(MainActionTag)
            .fetchSemanticsNode().config[SemanticsProperties.ContentDescription].single()
        assertThat(spoken).contains(context.getString(R.string.status_start_spoken))
        assertThat(spoken).doesNotContain(context.getString(R.string.status_read_again_spoken))
        // Reading block must also reflect the unopened secondary file instead of showing book-level "Read".
        val book = epubAndMobi(readState = ReadState.Read)
        val primaryReading = reading(
            FileReading(FileId("10"), 100, positionAt = Instant.parse("2026-12-01T10:00:00Z")),
        )
        assertThat(effectiveReadState(book, book.files.first(), primaryReading.forFile(FileId("10"))))
            .isEqualTo(ReadState.Read)
        assertThat(effectiveReadState(book, book.files.last(), primaryReading.forFile(FileId("20"))))
            .isNull()
        assertThat(
            compose.onAllNodes(
                hasText(context.getString(R.string.read_state_read)) and hasAnyAncestor(hasTestTag("book-reading")),
                useUnmergedTree = true,
            ).fetchSemanticsNodes(),
        ).isEmpty()
    }

    @Test
    fun `resolveActiveTextFile revalidates selection and fallback when download permission is revoked`() {
        val readAlong = file("10", "EPUB", primary = true, kind = BookFileKind.ReadAlongEpub)
        val plain = file("11", "EPUB")
        val pdf = file("30", "PDF")
        val bookWithPlain = sampleBookDetail().copy(
            media = MediaProfile.ReadAlong,
            files = listOf(readAlong, plain),
            readerFileWithoutDownload = plain,
        )
        assertThat(
            resolveActiveTextFile(
                bookWithPlain,
                null,
                selectedFileId = readAlong.id,
                readAlongOpens = false,
                offline = false,
            )?.id,
        ).isEqualTo(plain.id)

        val bookWithPdfOnly = sampleBookDetail().copy(
            media = MediaProfile.ReadAlong,
            files = listOf(readAlong, pdf),
            readerFileWithoutDownload = null,
        )
        assertThat(
            resolveActiveTextFile(bookWithPdfOnly, null, selectedFileId = null, readAlongOpens = false, false)?.id,
        ).isEqualTo(pdf.id)
        assertThat(
            resolveActiveTextFile(bookWithPdfOnly, null, readAlong.id, readAlongOpens = false, false)?.id,
        ).isEqualTo(pdf.id)
    }

    @Test
    fun `switching to secondary PDF routes Read to onReadComic with PDF fileId`() {
        val comicCalls = mutableListOf<Triple<BookId, Boolean, FileId?>>()
        showBook(
            book = epubAndPdf(),
            bookReading = reading(
                FileReading(FileId("10"), 12, positionAt = Instant.parse("2026-12-01T10:00:00Z")),
                FileReading(FileId("30"), 7, page = 42, positionAt = Instant.parse("2026-12-05T10:00:00Z")),
            ),
            onReadComic = { id, fromStart, fid -> comicCalls += Triple(id, fromStart, fid) },
        )

        // Most recently read is the PDF (page 42, 7%).
        compose.onNodeWithTag(FormatPickerTag).assertTextContains("PDF")
        compose.onNodeWithTag(MainActionTag).performClick()
        assertThat(comicCalls).containsExactly(Triple(sampleBookDetail().id, false, FileId("30")))
    }

    @Test
    fun `clicking plain EPUB in Files block of a read-along book opens plain EPUB`() {
        val readCalls = mutableListOf<Triple<BookId, Boolean, FileId?>>()
        showBook(
            book = readAlongAndPlain(),
            onRead = { id, fromStart, fid -> readCalls += Triple(id, fromStart, fid) },
        )

        // Plain EPUB is index 1 (primary read-along EPUB is index 0).
        compose.onNodeWithTag(fileRowTag(1)).performScrollTo().performClick()
        assertThat(readCalls).containsExactly(Triple(sampleBookDetail().id, false, FileId("11")))
    }

    @Test
    fun `Read on automatic permission fallback passes null fileId so Opening preserves device copy`() {
        val readCalls = mutableListOf<Triple<BookId, Boolean, FileId?>>()
        val readAlong = readAlongAndPlain()
        val plain = readAlong.files.last()
        showBook(
            book = readAlong.copy(readerFileWithoutDownload = plain),
            mayDownload = false,
            onRead = { id, fromStart, fid -> readCalls += Triple(id, fromStart, fid) },
        )

        compose.onNodeWithTag(MainActionTag).performClick()
        assertThat(readCalls).containsExactly(Triple(sampleBookDetail().id, false, null))
    }

    @Test
    fun `offline mode hides format selector pill`() {
        showBook(book = epubAndMobi(), offline = true)
        assertThat(compose.onAllNodesWithTag(FormatPickerTag).fetchSemanticsNodes()).isEmpty()
    }

    @Test
    fun `formats sheet shows primary format notice when non-primary format is active`() {
        compose.setContent {
            LirelleTheme {
                FormatsSheetContent(
                    title = "Le Pion blanc des présages",
                    sheet = FormatsSheetState(
                        situation = DownloadSituation(offered = TextAndAudiobook.take(1)),
                        freeBytes = 10_000_000_000L,
                        waitsForWifi = false,
                        primaryFormatNotice = "EPUB",
                    ),
                    onCancel = {},
                    onApply = {},
                )
            }
        }

        val expected = context.getString(R.string.download_primary_format_only, "EPUB")
        compose.onNodeWithTag(FormatsPrimaryNoticeTag).assertIsDisplayed()
        compose.onNodeWithText(expected).assertIsDisplayed()
    }

    @Test
    fun `formats sheet hides primary format notice when primary format is active`() {
        compose.setContent {
            LirelleTheme {
                FormatsSheetContent(
                    title = "Le Pion blanc des présages",
                    sheet = FormatsSheetState(
                        situation = DownloadSituation(offered = TextAndAudiobook.take(1)),
                        freeBytes = 10_000_000_000L,
                        waitsForWifi = false,
                        primaryFormatNotice = null,
                    ),
                    onCancel = {},
                    onApply = {},
                )
            }
        }

        assertThat(compose.onAllNodesWithTag(FormatsPrimaryNoticeTag).fetchSemanticsNodes()).isEmpty()
    }

    @Test
    @Config(qualifiers = "fr-w360dp-h740dp")
    fun `French format picker and sheet render cleanly at font scale 2_0 on narrow screen`() {
        showBook(
            book = epubAndMobi(),
            bookReading = reading(FileReading(FileId("10"), 38, positionAt = Instant.parse("2026-12-05T10:00:00Z"))),
            fontScale = 2f,
        )

        compose.onNodeWithTag(FormatPickerTag).performScrollTo().assertIsDisplayed().performClick()
        compose.onNodeWithTag(FormatSheetTag).assertIsDisplayed()
        assertThat(compose.onAllNodesWithText("Format de lecture").fetchSemanticsNodes()).isNotEmpty()
    }
}
