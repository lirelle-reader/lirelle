package app.tfdn.lirelle.feature.comics

import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.core.testing.MainDispatcherRule
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ComicJournalTest {

    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    @Test
    fun `openJournal captures current percent and saves entry`() = runTest {
        val harness = ComicHarness(this)
        harness.journal.supported = true
        val viewModel = harness.reader()
        viewModel.windowSize(widthDp = 411, heightDp = 891)
        advanceUntilIdle()

        assertThat(viewModel.state.value.journalAvailable).isTrue()

        viewModel.openJournal()
        val editor = viewModel.state.value.journalEditor
        assertThat(editor).isNotNull()
        assertThat(editor!!.capturedPercent).isEqualTo(viewModel.state.value.percent.toDouble())
        assertThat(editor.quoteExpanded).isFalse()

        viewModel.updateJournalBody("Awesome double-page spread.")
        viewModel.saveJournal()
        advanceUntilIdle()

        assertThat(viewModel.state.value.journalEditor).isNull()
        assertThat(viewModel.state.value.journalSaved).isTrue()
        assertThat(harness.changes.version.value).isGreaterThan(0L)

        val entries = (harness.journal.list(AlbumBook) as ApiResult.Success).value
        assertThat(entries).hasSize(1)
        assertThat(entries.single().body).isEqualTo("Awesome double-page spread.")
    }

    @Test
    fun `hidden when offline and hides silently when routes lock on save`() = runTest {
        val harness = ComicHarness(this)
        harness.journal.supported = true
        val viewModel = harness.reader()
        viewModel.windowSize(widthDp = 411, heightDp = 891)
        advanceUntilIdle()

        assertThat(viewModel.state.value.journalAvailable).isTrue()

        harness.online.value = false
        advanceUntilIdle()
        assertThat(viewModel.state.value.journalAvailable).isFalse()

        harness.online.value = true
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
