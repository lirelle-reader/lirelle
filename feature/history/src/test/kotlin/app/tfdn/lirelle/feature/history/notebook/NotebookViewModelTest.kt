package app.tfdn.lirelle.feature.history.notebook

import app.tfdn.lirelle.core.library.model.NotebookEntryKind
import app.tfdn.lirelle.core.library.model.NotebookSort
import app.tfdn.lirelle.core.testing.FakeNotebookRepository
import app.tfdn.lirelle.core.testing.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NotebookViewModelTest {

    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    @Test
    fun `loads entries, overview, and custom color names on init and filters by kind and book`() = runTest {
        val repo = FakeNotebookRepository()
        val viewModel = NotebookViewModel(repo)
        advanceUntilIdle()

        val initial = viewModel.state.value
        assertTrue(initial.supported)
        assertEquals(4, initial.entries.size)
        assertEquals("Quotes", initial.colorNames["#FACC15"])

        viewModel.selectKind(NotebookEntryKind.Highlight)
        advanceUntilIdle()
        assertEquals(2, viewModel.state.value.entries.size)

        viewModel.selectTab(NotebookTab.Books)
        advanceUntilIdle()
        assertEquals(2, viewModel.state.value.books.size)

        val exitBook = viewModel.state.value.books.first().book
        viewModel.filterByBook(exitBook)
        advanceUntilIdle()
        assertEquals(NotebookTab.Entries, viewModel.state.value.activeTab)
        assertEquals("Exit Strategy", viewModel.state.value.activeBookTitle)
        assertEquals(1, viewModel.state.value.entries.size)

        viewModel.clearBookFilter()
        advanceUntilIdle()
        assertNull(viewModel.state.value.activeBookTitle)
    }

    @Test
    fun `loads review deck, shuffles, steps, and loads on-this-day`() = runTest {
        val repo = FakeNotebookRepository()
        val viewModel = NotebookViewModel(repo)
        advanceUntilIdle()

        viewModel.selectTab(NotebookTab.Review)
        advanceUntilIdle()
        assertEquals(2, viewModel.state.value.reviewDeck?.items?.size)
        assertEquals(0, viewModel.state.value.reviewIndex)

        viewModel.stepReview(1)
        assertEquals(1, viewModel.state.value.reviewIndex)

        viewModel.shuffleReview()
        advanceUntilIdle()
        assertTrue(viewModel.state.value.reviewShuffled)
        assertEquals(0, viewModel.state.value.reviewIndex)

        viewModel.selectTab(NotebookTab.OnThisDay)
        advanceUntilIdle()
        assertEquals(1, viewModel.state.value.onThisDay?.years?.size)
    }

    @Test
    fun `saves custom annotation color names and updates sort`() = runTest {
        val repo = FakeNotebookRepository()
        val viewModel = NotebookViewModel(repo)
        advanceUntilIdle()

        viewModel.openColorEditor()
        assertTrue(viewModel.state.value.colorEditorOpen)

        viewModel.saveColorNames(mapOf("#FACC15" to "Key Quotes", "#4ADE80" to ""))
        advanceUntilIdle()
        assertFalse(viewModel.state.value.colorEditorOpen)
        assertEquals(mapOf("#FACC15" to "Key Quotes"), viewModel.state.value.colorNames)
        assertEquals(mapOf("#FACC15" to "Key Quotes"), repo.lastSavedColorNames)

        viewModel.selectSort(NotebookSort.Oldest)
        advanceUntilIdle()
        assertEquals(NotebookSort.Oldest, repo.lastFilter?.sort)
    }
}
