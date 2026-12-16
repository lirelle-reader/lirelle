package app.tfdn.lirelle.feature.player

import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.library.ReadingChanges
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.core.testing.FakeBookJournalRepository
import app.tfdn.lirelle.feature.player.controller.PlayerUiState
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerJournalTest {

    private fun sampleState(
        journalAvailable: Boolean = true,
        bookTimeMs: Long = 5_820_000L,
        totalMs: Long = 10_000_000L,
    ) = PlayerUiState(
        bookId = BookId("42"),
        title = "Exit Strategy",
        chapterTitle = "Chapter 4",
        bookTimeMs = bookTimeMs,
        totalMs = totalMs,
        bookPercent = 58.2,
        journalAvailable = journalAvailable,
    )

    @Test
    fun `openJournal captures chapter seconds and percent and saves entry`() = runTest {
        val repo = FakeBookJournalRepository(supported = true)
        val changes = ReadingChanges()
        val ui = sampleState()
        val part = PlayerJournalPart(repo, changes, this) { ui }
        part.refreshSupport()
        advanceUntilIdle()

        assertThat(part.state.value.supported).isTrue()

        part.openJournal()
        val editor = part.state.value.editor
        assertThat(editor).isNotNull()
        assertThat(editor!!.capturedChapter).isEqualTo("Chapter 4")
        assertThat(editor.capturedSeconds).isWithin(0.01).of(5820.0)
        assertThat(editor.capturedPercent).isWithin(0.01).of(58.2)
        assertThat(editor.quoteExpanded).isFalse()

        part.updateJournalBody("Great narration in this scene.")
        part.saveJournal()
        advanceUntilIdle()

        assertThat(part.state.value.editor).isNull()
        assertThat(part.state.value.saved).isTrue()
        assertThat(changes.version.value).isGreaterThan(0L)

        val entries = (repo.list(BookId("42")) as ApiResult.Success).value
        assertThat(entries).hasSize(1)
        val saved = entries.single()
        assertThat(saved.body).isEqualTo("Great narration in this scene.")
        assertThat(saved.chapterTitle).isEqualTo("Chapter 4")
        assertThat(saved.positionSeconds).isWithin(0.01).of(5820.0)
        assertThat(saved.positionPercent).isWithin(0.01).of(58.2)
    }

    @Test
    fun `hides silently when server locks journal routes on save`() = runTest {
        val repo = FakeBookJournalRepository(supported = true)
        val changes = ReadingChanges()
        val ui = sampleState()
        val part = PlayerJournalPart(repo, changes, this) { ui }
        part.refreshSupport()
        advanceUntilIdle()

        part.openJournal()
        part.updateJournalBody("Locked test")
        repo.supported = false
        repo.nextError = ApiError.Unexpected
        part.saveJournal()
        advanceUntilIdle()

        assertThat(part.state.value.supported).isFalse()
        assertThat(part.state.value.editor).isNull()
    }

    @Test
    fun `openJournal is no-op when unavailable`() = runTest {
        val repo = FakeBookJournalRepository(supported = false)
        val changes = ReadingChanges()
        val ui = sampleState(journalAvailable = false)
        val part = PlayerJournalPart(repo, changes, this) { ui }
        part.openJournal()

        assertThat(part.state.value.editor).isNull()
    }

    @Test
    fun `saveJournal targets the book captured when editor opened even if playback switches books`() = runTest {
        val repo = FakeBookJournalRepository(supported = true)
        val changes = ReadingChanges()
        var ui = sampleState()
        val part = PlayerJournalPart(repo, changes, this) { ui }
        part.refreshSupport()
        advanceUntilIdle()

        part.openJournal()
        part.updateJournalBody("Note for Exit Strategy")
        ui = ui.copy(bookId = BookId("99"), title = "Next Book")
        part.saveJournal()
        advanceUntilIdle()

        val firstEntries = (repo.list(BookId("42")) as ApiResult.Success).value
        val secondEntries = (repo.list(BookId("99")) as ApiResult.Success).value
        assertThat(firstEntries).hasSize(1)
        assertThat(secondEntries).isEmpty()
    }
}
