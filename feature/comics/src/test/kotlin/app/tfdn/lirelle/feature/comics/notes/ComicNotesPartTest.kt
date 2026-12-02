package app.tfdn.lirelle.feature.comics.notes

import app.tfdn.lirelle.core.comics.settings.ComicSettings
import app.tfdn.lirelle.core.comics.settings.Direction
import app.tfdn.lirelle.core.comics.settings.TwoPages
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.library.model.BookFile
import app.tfdn.lirelle.core.library.model.BookFileKind
import app.tfdn.lirelle.core.reader.marks.BookMarks
import app.tfdn.lirelle.core.reader.marks.HighlightColour
import app.tfdn.lirelle.core.testing.FakeMarks
import app.tfdn.lirelle.core.testing.InMemoryComicSettingsStore
import app.tfdn.lirelle.core.testing.MainDispatcherRule
import app.tfdn.lirelle.core.testing.sampleComicDetail
import app.tfdn.lirelle.core.testing.sampleHighlight
import app.tfdn.lirelle.core.testing.set
import app.tfdn.lirelle.feature.comics.AlbumBook
import app.tfdn.lirelle.feature.comics.AlbumFile
import app.tfdn.lirelle.feature.comics.ComicHarness
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ComicNotesPartTest {

    @get:Rule
    val main = MainDispatcherRule()

    @Test
    fun `page notes are offered on comics and DjVu when server supports them, hidden on PDF or unsupported servers`() =
        runTest {
            val supportedMarks = FakeMarks().apply { pageNotesSupported = true }
            val comic = ComicHarness(this, marks = supportedMarks).reader()
            runCurrent()
            assertThat(comic.state.value.notes.offered).isTrue()
            assertThat(comic.state.value.notes.canCreate).isTrue()
            assertThat(supportedMarks.calls).contains("refresh $AlbumBook $AlbumFile force=true")

            val djvuDetail = sampleComicDetail(AlbumBook.value).copy(
                files = listOf(
                    BookFile(
                        id = AlbumFile,
                        kind = BookFileKind.Text,
                        format = "DJVU",
                        sizeBytes = 10_000,
                        isPrimary = true,
                        narrationSeconds = null,
                        chapterCount = null,
                    ),
                ),
            )
            val djvuMarks = FakeMarks().apply { pageNotesSupported = true }
            val djvu = ComicHarness(this, detail = djvuDetail, marks = djvuMarks).reader()
            runCurrent()
            assertThat(djvu.state.value.notes.offered).isTrue()

            val pdfDetail = sampleComicDetail(AlbumBook.value).copy(
                files = listOf(
                    BookFile(
                        id = FileId("31"),
                        kind = BookFileKind.Text,
                        format = "PDF",
                        sizeBytes = 10_000,
                        isPrimary = true,
                        narrationSeconds = null,
                        chapterCount = null,
                    ),
                ),
            )
            val pdfMarks = FakeMarks().apply { pageNotesSupported = true }
            val pdf = ComicHarness(this, detail = pdfDetail, marks = pdfMarks).reader()
            runCurrent()
            assertThat(pdf.state.value.notes.offered).isFalse()

            val unsupportedMarks = FakeMarks().apply { pageNotesSupported = false }
            val older = ComicHarness(this, marks = unsupportedMarks).reader()
            runCurrent()
            assertThat(older.state.value.notes.offered).isFalse()
        }

    @Test
    fun `two-page spread editor respects LTR and RTL visual page order and saves note on chosen page`() = runTest {
        val marks = FakeMarks().apply { pageNotesSupported = true }
        val settings = InMemoryComicSettingsStore(
            ComicSettings(twoPages = TwoPages.Always),
            noticeSeen = true,
        )
        val harness = ComicHarness(this, settings = settings, marks = marks)
        val vm = harness.reader()
        vm.windowSize(1280, 800)
        runCurrent()
        // Spread 0 is cover page 0; go to spread containing pages 1 and 2.
        vm.goTo(1)
        runCurrent()

        vm.openNotesSheet()
        vm.startNewNote()
        val ltrEditor = checkNotNull(vm.state.value.notes.editor)
        assertThat(ltrEditor.spreadPages).containsExactly(1, 2).inOrder()
        assertThat(ltrEditor.page).isEqualTo(1)
        vm.closeNoteEditor()

        vm.setDirection(Direction.RightToLeft)
        runCurrent()
        vm.startNewNote()
        val rtlEditor = checkNotNull(vm.state.value.notes.editor)
        // RTL puts page 2 on the left button and page 1 on the right button, with page 1 selected first.
        assertThat(rtlEditor.spreadPages).containsExactly(2, 1).inOrder()
        assertThat(rtlEditor.page).isEqualTo(1)

        vm.selectNotePage(2)
        vm.setNoteColour(HighlightColour.Blue.hex)
        vm.editNoteText("Panel composition note")
        vm.saveNote()
        runCurrent()

        assertThat(vm.state.value.notes.editor).isNull()
        val saved = vm.state.value.notes.items.single()
        assertThat(saved.page).isEqualTo(2)
        assertThat(saved.note).isEqualTo("Panel composition note")
        assertThat(saved.color).isEqualTo(HighlightColour.Blue.hex)
    }

    @Test
    fun `editing, deleting with undo, discard prompt and jumping to a note update state cleanly`() = runTest {
        val marks = FakeMarks().apply {
            pageNotesSupported = true
            set(
                AlbumBook,
                BookMarks(
                    highlights = listOf(
                        sampleHighlight("h1", cfi = null, text = "", note = "Initial note").copy(page = 10),
                    ),
                ),
            )
        }
        val vm = ComicHarness(this, marks = marks).reader()
        runCurrent()

        vm.openNotesSheet()
        val note = vm.state.value.notes.items.single()
        vm.startEditNote(note.id)
        vm.editNoteText("Dirty draft")
        vm.closeNoteEditor()
        assertThat(vm.state.value.notes.editor?.confirmDiscard).isTrue()

        vm.keepEditingNote()
        assertThat(vm.state.value.notes.editor?.confirmDiscard).isFalse()

        vm.setNoteColour(HighlightColour.Green.hex)
        vm.saveNote()
        runCurrent()
        assertThat(vm.state.value.notes.items.single().note).isEqualTo("Dirty draft")
        assertThat(vm.state.value.notes.items.single().color).isEqualTo(HighlightColour.Green.hex)

        // Delete and undo
        vm.deleteNote(note.id)
        runCurrent()
        assertThat(vm.state.value.notes.items).isEmpty()
        assertThat(vm.state.value.notes.undoDelete).isEqualTo(note.id)

        vm.undoDeleteNote()
        runCurrent()
        assertThat(vm.state.value.notes.items).hasSize(1)

        // Jump to note closes sheet and lands on page 10
        vm.jumpToNote(10)
        runCurrent()
        assertThat(vm.state.value.notes.sheetOpen).isFalse()
        assertThat(vm.state.value.spread?.first).isEqualTo(10)
    }

    @Test
    fun `foreground retries capability lookup when initial check failed offline`() = runTest {
        val marks = FakeMarks().apply { pageNotesSupported = false }
        val vm = ComicHarness(this, marks = marks).reader()
        runCurrent()
        assertThat(vm.state.value.notes.offered).isFalse()
        assertThat(vm.state.value.notes.canCreate).isFalse()

        // Network returns and app-info now succeeds on foreground
        marks.pageNotesSupported = true
        vm.onForeground()
        runCurrent()

        assertThat(vm.state.value.notes.offered).isTrue()
        assertThat(vm.state.value.notes.canCreate).isTrue()
        assertThat(marks.calls).contains("refresh $AlbumBook $AlbumFile force=true")
    }
}
