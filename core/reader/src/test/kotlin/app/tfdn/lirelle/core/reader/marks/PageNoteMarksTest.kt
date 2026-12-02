package app.tfdn.lirelle.core.reader.marks

import app.tfdn.lirelle.core.library.model.NewHighlight
import app.tfdn.lirelle.core.reader.marks.MarkSamples.Book
import app.tfdn.lirelle.core.reader.marks.MarkSamples.ReadFile
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

/** Offline storage, outbox sync, editing, undo-delete and 404 remake for comic/DjVu page notes. */
@OptIn(ExperimentalCoroutinesApi::class)
class PageNoteMarksTest {

    @Test
    fun `page notes round-trip through store and outbox, sort by page, and support edit, delete and undo`() = runTest {
        val rig = FlusherRig()
        val flusher = rig.flusher(this)
        val refresher = MarksRefresher(rig.marks, rig.repository, rig.clocks.monotonic)
        val marks = DefaultMarks(rig.marks, rig.marks, refresher, flusher)

        val secondId = marks.addHighlight(
            Book,
            NewHighlight(null, ReadFile, "", HighlightColour.Blue.hex, "Page 12 note", null, page = 11),
        )
        val firstId = marks.addHighlight(
            Book,
            NewHighlight(null, ReadFile, "", HighlightColour.Yellow.hex, "Page 4 note", null, page = 3),
        )
        runCurrent()

        val afterAdd = rig.shown().highlights
        assertThat(afterAdd.map { it.page }).containsExactly(3, 11).inOrder()
        assertThat(afterAdd.map { it.cfi }).containsExactly(null, null)
        assertThat(rig.repository.highlightList.map { it.page }).containsExactly(11, 3)

        // Edit note and colour, then verify synced values.
        marks.setNote(Book, secondId, "Updated page 12 note")
        marks.recolour(Book, secondId, HighlightColour.Pink.hex)
        runCurrent()
        val updated = rig.shown().highlights.first { it.id == secondId }
        assertThat(updated.note).isEqualTo("Updated page 12 note")
        assertThat(updated.color).isEqualTo(HighlightColour.Pink.hex)
        assertThat(rig.repository.highlightList.first { it.page == 11 }.note).isEqualTo("Updated page 12 note")

        // Delete and undo restores the page note cleanly.
        marks.deleteHighlight(Book, firstId)
        runCurrent()
        assertThat(rig.shown().highlights.map { it.id }).containsExactly(secondId)
        marks.undoDeleteHighlight(Book, firstId)
        runCurrent()
        assertThat(rig.shown().highlights.map { it.page }).containsExactly(3, 11).inOrder()
    }

    @Test
    fun `two distinct notes on the same page are not treated as duplicates on retry`() = runTest {
        val rig = FlusherRig()
        val flusher = rig.flusher(this)
        val refresher = MarksRefresher(rig.marks, rig.repository, rig.clocks.monotonic)
        val marks = DefaultMarks(rig.marks, rig.marks, refresher, flusher)

        marks.addHighlight(
            Book,
            NewHighlight(null, ReadFile, "", HighlightColour.Yellow.hex, "First note on p.5", null, page = 4),
        )
        marks.addHighlight(
            Book,
            NewHighlight(null, ReadFile, "", HighlightColour.Green.hex, "Second note on p.5", null, page = 4),
        )
        runCurrent()

        assertThat(rig.repository.highlightList).hasSize(2)
        assertThat(rig.shown().highlights.map { it.note }).containsExactly("First note on p.5", "Second note on p.5")
    }

    @Test
    fun `editing a page note deleted elsewhere remakes it on the server with its page index`() = runTest {
        val rig = FlusherRig()
        val flusher = rig.flusher(this)
        val refresher = MarksRefresher(rig.marks, rig.repository, rig.clocks.monotonic)
        val marks = DefaultMarks(rig.marks, rig.marks, refresher, flusher)

        val id = marks.addHighlight(
            Book,
            NewHighlight(null, ReadFile, "", HighlightColour.Yellow.hex, "Initial note", null, page = 7),
        )
        runCurrent()
        // Delete on the server side directly so the next PATCH gets 404.
        rig.repository.highlightList.clear()

        marks.setNote(Book, id, "Recovered note")
        runCurrent()

        assertThat(rig.repository.highlightList).hasSize(1)
        assertThat(rig.repository.highlightList.single().page).isEqualTo(7)
        assertThat(rig.repository.highlightList.single().note).isEqualTo("Recovered note")
    }
}
