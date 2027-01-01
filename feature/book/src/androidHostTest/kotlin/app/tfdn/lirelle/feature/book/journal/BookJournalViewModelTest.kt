package app.tfdn.lirelle.feature.book.journal

import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.library.model.BookJournalEntry
import app.tfdn.lirelle.core.library.model.BookReading
import app.tfdn.lirelle.core.library.model.PlaybackState
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.testing.FakeBookJournalRepository
import com.google.common.truth.Truth.assertThat
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BookJournalViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val bookId = BookId("bo:42")
    private val entry = BookJournalEntry(
        clientId = "11111111-2222-4333-8444-555555555555",
        bookId = bookId,
        body = "First reflection",
        quote = "Memorable quote",
        positionPercent = 42.0,
        createdAt = Instant.parse("2026-12-14T20:00:00Z"),
        updatedAt = Instant.parse("2026-12-14T20:00:00Z"),
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `unsupported server keeps journal hidden`() = runTest(dispatcher) {
        val repo = FakeBookJournalRepository(supported = false, initial = listOf(entry))
        val vm = BookJournalViewModel(bookId.value, repo)

        vm.loadIfNeeded()
        advanceUntilIdle()

        assertThat(vm.state.value.supported).isFalse()
        assertThat(vm.state.value.activeEntries).isEmpty()
    }

    @Test
    fun `loads active entries, creates with captured position, edits, trashes, restores, and purges`() =
        runTest(dispatcher) {
            val repo = FakeBookJournalRepository(supported = true, initial = listOf(entry))
            val vm = BookJournalViewModel(bookId.value, repo)

            vm.loadIfNeeded()
            advanceUntilIdle()
            assertThat(vm.state.value.supported).isTrue()
            assertThat(vm.state.value.activeEntries).hasSize(1)

            // Create with captured reading progress + audio seconds
            val reading = BookReading(progressPercent = 65, lastReadAt = null, totalSeconds = 1200, sessionCount = 3)
            val listening = PlaybackState(
                assetId = "a",
                positionMs = 90_000L,
                percentage = 65.0,
                completed = false,
                capturedAt = null,
                version = "1",
                contentVersion = null,
            )
            vm.openCreateEditor(reading, listening)
            assertThat(vm.state.value.editor?.capturedPercent).isEqualTo(65.0)
            assertThat(vm.state.value.editor?.capturedSeconds).isEqualTo(90.0)
            assertThat(vm.state.value.editor?.canSave).isFalse()

            vm.updateEditorBody("Second note")
            vm.toggleQuoteExpanded()
            vm.updateEditorQuote("A fine line")
            vm.saveEditor()
            advanceUntilIdle()

            assertThat(vm.state.value.editor).isNull()
            assertThat(vm.state.value.activeEntries).hasSize(2)
            val created = vm.state.value.activeEntries.first()
            assertThat(created.body).isEqualTo("Second note")
            assertThat(created.quote).isEqualTo("A fine line")
            assertThat(created.positionPercent).isEqualTo(65.0)

            // Edit and clear quote
            vm.openEditEditor(created)
            assertThat(vm.state.value.editor?.quoteExpanded).isTrue()
            vm.updateEditorBody("Second note edited")
            vm.updateEditorQuote("")
            vm.saveEditor()
            advanceUntilIdle()

            val edited = vm.state.value.activeEntries.first { it.clientId == created.clientId }
            assertThat(edited.body).isEqualTo("Second note edited")
            assertThat(edited.quote).isNull()

            // Trash -> Undo restore -> Trash -> Purge
            vm.trash(created.clientId)
            advanceUntilIdle()
            assertThat(vm.state.value.activeEntries.map { it.clientId }).doesNotContain(created.clientId)
            assertThat(vm.state.value.trashedEntries.map { it.clientId }).contains(created.clientId)
            assertThat(vm.state.value.undoTrashedClientId).isEqualTo(created.clientId)

            vm.restore(created.clientId)
            advanceUntilIdle()
            assertThat(vm.state.value.activeEntries.map { it.clientId }).contains(created.clientId)
            assertThat(vm.state.value.trashedEntries).isEmpty()

            vm.trash(created.clientId)
            advanceUntilIdle()
            vm.requestPurge(created.clientId)
            assertThat(vm.state.value.pendingPurgeClientId).isEqualTo(created.clientId)
            vm.confirmPurge()
            advanceUntilIdle()
            assertThat(vm.state.value.trashedEntries).isEmpty()
        }

    @Test
    fun `save failure hides journal if server locked attested routes mid-session`() = runTest(dispatcher) {
        val repo = FakeBookJournalRepository(supported = true, initial = listOf(entry))
        val vm = BookJournalViewModel(bookId.value, repo)
        vm.loadIfNeeded()
        advanceUntilIdle()

        vm.openCreateEditor(null, null)
        vm.updateEditorBody("Offline or locked")
        repo.nextError = ApiError.Unexpected
        repo.supported = false
        vm.saveEditor()
        advanceUntilIdle()

        assertThat(vm.state.value.supported).isFalse()
        assertThat(vm.state.value.editor).isNull()
    }

    @Test
    fun `onShown on initial display does not duplicate initial load, and refreshes after onHidden`() =
        runTest(dispatcher) {
            val repo = FakeBookJournalRepository(supported = true, initial = listOf(entry))
            val vm = BookJournalViewModel(bookId.value, repo)

            vm.loadIfNeeded()
            advanceUntilIdle()
            assertThat(repo.listCalls).isEqualTo(2)

            vm.onShown()
            advanceUntilIdle()
            assertThat(repo.listCalls).isEqualTo(2)

            vm.onHidden()
            vm.onShown()
            advanceUntilIdle()
            assertThat(repo.listCalls).isEqualTo(4)
        }

    @Test
    fun `loadIfNeeded retries after a load failure`() = runTest(dispatcher) {
        val repo = FakeBookJournalRepository(supported = true, initial = listOf(entry))
        val vm = BookJournalViewModel(bookId.value, repo)

        repo.nextError = ApiError.ServerUnreachable
        vm.loadIfNeeded()
        advanceUntilIdle()
        assertThat(vm.state.value.loadError).isTrue()

        repo.nextError = null
        vm.loadIfNeeded()
        advanceUntilIdle()
        assertThat(vm.state.value.loadError).isFalse()
        assertThat(vm.state.value.activeEntries).hasSize(1)
    }
}
