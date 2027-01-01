package app.tfdn.lirelle.feature.comics

import app.tfdn.lirelle.core.comics.ComicKey
import app.tfdn.lirelle.core.comics.DocumentFailure
import app.tfdn.lirelle.core.comics.OpeningProgress
import app.tfdn.lirelle.core.comics.PageCountResult
import app.tfdn.lirelle.core.comics.settings.Direction
import app.tfdn.lirelle.core.comics.settings.DirectionScope
import app.tfdn.lirelle.core.downloads.model.DownloadFormat
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.ids.SeriesId
import app.tfdn.lirelle.core.library.model.BookFile
import app.tfdn.lirelle.core.library.model.BookFileKind
import app.tfdn.lirelle.core.library.model.PageDirection
import app.tfdn.lirelle.core.library.model.PagedKind
import app.tfdn.lirelle.core.library.model.ReadingPosition
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.core.testing.InMemoryComicSettingsStore
import app.tfdn.lirelle.core.testing.MainDispatcherRule
import app.tfdn.lirelle.core.testing.samplePagedDetail
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

/** A book read by pages that is not a comic: how a PDF and a DjVu open, and what is said when one cannot. */
class ComicReaderPagedKindsTest {

    @get:Rule
    val main = MainDispatcherRule()

    private val pdf = samplePagedDetail("PDF")
    private val pdfFile = checkNotNull(pdf.pagedFile)

    @Test
    fun `a comic says it is one`() = runTest {
        val state = ComicHarness(this).reader().state.value

        assertThat(state.kind).isEqualTo(PagedKind.Comic)
    }

    @Test
    fun `a PDF opens as one, its pages asked with the book it is of`() = runTest {
        val harness = ComicHarness(this, detail = pdf)

        val state = harness.reader().state.value

        assertThat(state.phase).isEqualTo(ComicPhase.Ready)
        assertThat(state.kind).isEqualTo(PagedKind.Pdf)
        assertThat(harness.opener.opened)
            .containsExactly(ComicKey(pdfFile.id, pdfFile.contentVersion, PagedKind.Pdf, AlbumBook))
    }

    @Test
    fun `a DjVu opens as one`() = runTest {
        val djvu = samplePagedDetail("djvu")
        val file = checkNotNull(djvu.pagedFile)
        val harness = ComicHarness(this, detail = djvu)

        val state = harness.reader().state.value

        assertThat(state.phase).isEqualTo(ComicPhase.Ready)
        assertThat(state.kind).isEqualTo(PagedKind.Djvu)
        assertThat(harness.opener.opened)
            .containsExactly(ComicKey(file.id, file.contentVersion, PagedKind.Djvu, AlbumBook))
    }

    @Test
    fun `a PDF whose series is read vertically opens left to right, and stays so`() = runTest {
        val store = InMemoryComicSettingsStore(
            directions = mapOf(DirectionScope.Series(SeriesId("4")) to Direction.Vertical),
        )
        val reader = ComicHarness(this, detail = pdf, settings = store).reader()

        assertThat(reader.state.value.settings.direction).isEqualTo(Direction.LeftToRight)

        // The series's direction changes, in another album of it: the PDF's pages are still turned.
        store.setDirection(DirectionScope.Series(SeriesId("4")), Direction.RightToLeft)
        store.setDirection(DirectionScope.Series(SeriesId("4")), Direction.Vertical)

        assertThat(reader.state.value.settings.direction).isEqualTo(Direction.LeftToRight)
    }

    @Test
    fun `a DjVu whose server reads its series vertically opens left to right`() = runTest {
        val djvu = samplePagedDetail("djvu").copy(pageDirection = PageDirection.Vertical)

        val state = ComicHarness(this, detail = djvu).reader().state.value

        assertThat(state.settings.direction).isEqualTo(Direction.LeftToRight)
    }

    @Test
    fun `while a PDF is fetched the state says how far it is, and no longer once it is open`() = runTest {
        val harness = ComicHarness(this, detail = pdf)
        val fetched = CompletableDeferred<Unit>()
        harness.pages.countGate = fetched

        val reader = harness.reader()
        assertThat(reader.state.value.phase).isEqualTo(ComicPhase.Loading)
        assertThat(reader.state.value.kind).isEqualTo(PagedKind.Pdf)
        assertThat(reader.state.value.opening).isNull()

        harness.pages.opening.value = OpeningProgress(3_200_000, 9_400_000)
        assertThat(reader.state.value.opening).isEqualTo(OpeningProgress(3_200_000, 9_400_000))

        harness.pages.opening.value = OpeningProgress(6_000_000, null)
        assertThat(reader.state.value.opening).isEqualTo(OpeningProgress(6_000_000, null))

        fetched.complete(Unit)
        assertThat(reader.state.value.phase).isEqualTo(ComicPhase.Ready)
        assertThat(reader.state.value.opening).isNull()

        // What the pages say after the opening is not the reader's to show.
        harness.pages.opening.value = OpeningProgress(1, 2)
        assertThat(reader.state.value.opening).isNull()
    }

    @Test
    fun `a fetch that ends in a failure leaves no progress behind`() = runTest {
        val harness = ComicHarness(this, detail = pdf)
        val fetched = CompletableDeferred<Unit>()
        harness.pages.countGate = fetched
        harness.pages.countResult = PageCountResult.Unreadable(DocumentFailure.Damaged)
        val reader = harness.reader()
        harness.pages.opening.value = OpeningProgress(3_200_000, 9_400_000)

        fetched.complete(Unit)

        assertThat(reader.state.value.phase).isEqualTo(ComicPhase.Failed(ComicFailure.Damaged))
        assertThat(reader.state.value.opening).isNull()
    }

    @Test
    fun `a PDF protected by a password says so, and is not tried again`() = runTest {
        val harness = ComicHarness(this, detail = pdf)
        harness.pages.countResult = PageCountResult.Unreadable(DocumentFailure.Protected)

        val state = harness.reader().state.value

        assertThat(state.phase).isEqualTo(ComicPhase.Failed(ComicFailure.Protected))
        assertThat(state.kind).isEqualTo(PagedKind.Pdf)
    }

    @Test
    fun `a damaged copy kept on the device is said as one a new try cannot help`() = runTest {
        val harness = ComicHarness(this, detail = pdf)
        harness.pages.countResult = PageCountResult.Unreadable(DocumentFailure.KeptDamaged)

        val state = harness.reader().state.value

        assertThat(state.phase).isEqualTo(ComicPhase.Failed(ComicFailure.KeptDamaged))
    }

    @Test
    fun `a damaged document says so, and is fetched again with the retry`() = runTest {
        val harness = ComicHarness(this, detail = pdf)
        harness.pages.countResult = PageCountResult.Unreadable(DocumentFailure.Damaged)
        val reader = harness.reader()
        assertThat(reader.state.value.phase).isEqualTo(ComicPhase.Failed(ComicFailure.Damaged))

        harness.pages.countResult = PageCountResult.Known(Pages)
        reader.retryOpening()

        assertThat(reader.state.value.phase).isEqualTo(ComicPhase.Ready)
        assertThat(harness.pages.countAsked).isEqualTo(2)
        assertThat(harness.opener.opened).hasSize(1)
    }

    @Test
    fun `a page to draw sharper is asked of the pages, with the size the zoom needs`() = runTest {
        val harness = ComicHarness(this, detail = pdf)
        val reader = harness.reader()

        reader.sharpenPage(3, 2400)

        assertThat(harness.pages.calls).contains("sharpen 3 2400")
    }

    @Test
    fun `a secondary PDF on a primary-EPUB book opens as Pdf with its own fileId and progress`() = runTest {
        val epubPrimary = BookFile(
            id = FileId("10"),
            kind = BookFileKind.Text,
            format = "EPUB",
            sizeBytes = 1_500_000,
            isPrimary = true,
            narrationSeconds = null,
            chapterCount = null,
            contentVersion = "epub-1",
        )
        val secondaryPdf = BookFile(
            id = FileId("20"),
            kind = BookFileKind.Text,
            format = "PDF",
            sizeBytes = 9_400_000,
            isPrimary = false,
            narrationSeconds = null,
            chapterCount = null,
            contentVersion = "pdf-2",
        )
        val mixed = pdf.copy(files = listOf(epubPrimary, secondaryPdf))
        assertThat(mixed.pagedFile).isNull()
        assertThat(mixed.pagedKind).isNull()

        val harness = ComicHarness(this, detail = mixed)
        harness.downloads.has(AlbumBook, DownloadFormat.Text)
        harness.repository.positionResult = ApiResult.Success(
            ReadingPosition(secondaryPdf.id, null, 25.0, updatedAt = harness.clocks.now, page = 12),
        )

        val reader = harness.reader(fileId = secondaryPdf.id)
        val state = reader.state.value

        assertThat(state.phase).isEqualTo(ComicPhase.Ready)
        assertThat(state.kind).isEqualTo(PagedKind.Pdf)
        assertThat(state.spreadIndex).isEqualTo(11)
        assertThat(harness.opener.opened)
            .containsExactly(ComicKey(secondaryPdf.id, secondaryPdf.contentVersion, PagedKind.Pdf, AlbumBook))

        // End panel must not offer to delete the kept primary EPUB while reading the secondary PDF.
        reader.goTo(Pages - 1)
        reader.next()
        assertThat(reader.state.value.endPanel).isNotNull()
        assertThat(reader.state.value.endPanel?.device).isNull()
    }

    @Test
    fun `a secondary CBZ on a primary-EPUB book opens as Comic with its own fileId`() = runTest {
        val epubPrimary = BookFile(
            id = FileId("10"),
            kind = BookFileKind.Text,
            format = "EPUB",
            sizeBytes = 1_500_000,
            isPrimary = true,
            narrationSeconds = null,
            chapterCount = null,
            contentVersion = "epub-1",
        )
        val secondaryCbz = BookFile(
            id = FileId("30"),
            kind = BookFileKind.Text,
            format = "CBZ",
            sizeBytes = 42_000_000,
            isPrimary = false,
            narrationSeconds = null,
            chapterCount = null,
            contentVersion = "cbz-3",
        )
        val mixed = pdf.copy(files = listOf(epubPrimary, secondaryCbz))
        val harness = ComicHarness(this, detail = mixed)

        val reader = harness.reader(fileId = secondaryCbz.id)
        val state = reader.state.value

        assertThat(state.phase).isEqualTo(ComicPhase.Ready)
        assertThat(state.kind).isEqualTo(PagedKind.Comic)
        assertThat(harness.opener.opened)
            .containsExactly(ComicKey(secondaryCbz.id, secondaryCbz.contentVersion, PagedKind.Comic, AlbumBook))
    }

    @Test
    fun `an invalid explicit fileId on a paged reader fails with NoComic`() = runTest {
        val harness = ComicHarness(this, detail = pdf)

        val state = harness.reader(fileId = FileId("999")).state.value

        assertThat(state.phase).isEqualTo(ComicPhase.Failed(ComicFailure.NoComic))
    }
}
