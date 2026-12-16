package app.tfdn.lirelle.feature.reader

import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.library.net.NetworkState
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.core.testing.MainDispatcherRule
import app.tfdn.lirelle.feature.reader.bridge.PageBounds
import app.tfdn.lirelle.feature.reader.bridge.PageMessage
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class ReaderJournalTest {

    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun `bottom bar quick action captures chapter percent and cfi and saves`() = runTest {
        val harness = ReaderHarness(this, temp.newFolder())
        harness.journal.supported = true
        val viewModel = harness.reading(sectionLabels = listOf("Chapter 1", "Chapter 2"))
        advanceUntilIdle()

        assertThat(viewModel.state.value.journalAvailable).isTrue()

        viewModel.openJournal()
        val editor = viewModel.state.value.journalEditor
        assertThat(editor).isNotNull()
        assertThat(editor!!.capturedChapter).isEqualTo("One")
        assertThat(editor.capturedPercent).isWithin(0.01).of(10.0)
        assertThat(editor.capturedCfi).isEqualTo(StartCfi)
        assertThat(editor.quoteExpanded).isFalse()

        viewModel.updateJournalBody("Loved this opening.")
        viewModel.saveJournal()
        advanceUntilIdle()

        assertThat(viewModel.state.value.journalEditor).isNull()
        assertThat(viewModel.state.value.journalSaved).isTrue()
        val entries = (harness.journal.list(BookId("12")) as ApiResult.Success).value
        assertThat(entries).hasSize(1)
        val saved = entries.single()
        assertThat(saved.body).isEqualTo("Loved this opening.")
        assertThat(saved.chapterTitle).isEqualTo("One")
        assertThat(saved.cfi).isEqualTo(StartCfi)
        assertThat(harness.changes.version.value).isGreaterThan(0L)
    }

    @Test
    fun `selection journal action pre-fills quote expanded and uses selection cfi`() = runTest {
        val harness = ReaderHarness(this, temp.newFolder())
        harness.journal.supported = true
        val viewModel = harness.reading(sectionLabels = listOf("Chapter 1", "Chapter 2"))
        advanceUntilIdle()

        val selectionCfi = "epubcfi(/6/6!/4/2,/1:0,/1:18)"
        harness.engine.emit(
            PageMessage.Selection(
                cfi = selectionCfi,
                text = "A memorable quote.",
                truncated = false,
                sectionIndex = 1,
                bounds = PageBounds(0.1, 0.2, 0.8, 0.3),
                highlightIds = emptyList(),
                exactId = null,
            ),
        )
        advanceUntilIdle()

        viewModel.journalOnSelection()
        val editor = viewModel.state.value.journalEditor
        assertThat(editor).isNotNull()
        assertThat(editor!!.quote).isEqualTo("A memorable quote.")
        assertThat(editor.quoteExpanded).isTrue()
        assertThat(editor.capturedCfi).isEqualTo(selectionCfi)
        assertThat(editor.capturedChapter).isEqualTo("Chapter 2")
        assertThat(viewModel.state.value.selection).isNull()
    }

    @Test
    fun `hidden when offline or unsupported and hides silently on locked error`() = runTest {
        val harness = ReaderHarness(this, temp.newFolder())
        harness.journal.supported = true
        val viewModel = harness.reading()
        advanceUntilIdle()
        assertThat(viewModel.state.value.journalAvailable).isTrue()

        harness.network.value = NetworkState(online = false, unmetered = false, localNetwork = false)
        advanceUntilIdle()
        assertThat(viewModel.state.value.journalAvailable).isFalse()

        harness.network.value = NetworkState(online = true, unmetered = true, localNetwork = true)
        advanceUntilIdle()
        assertThat(viewModel.state.value.journalAvailable).isTrue()

        viewModel.openJournal()
        viewModel.updateJournalBody("Test")
        harness.journal.supported = false
        harness.journal.nextError = ApiError.Unexpected
        viewModel.saveJournal()
        advanceUntilIdle()

        assertThat(viewModel.state.value.journalAvailable).isFalse()
        assertThat(viewModel.state.value.journalEditor).isNull()
    }
}
