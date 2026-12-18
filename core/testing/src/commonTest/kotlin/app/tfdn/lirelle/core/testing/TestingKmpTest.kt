package app.tfdn.lirelle.core.testing

import app.tfdn.lirelle.core.comics.PageState
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.ids.LibraryId
import app.tfdn.lirelle.core.library.LibraryChoiceState
import app.tfdn.lirelle.core.library.PageResult
import app.tfdn.lirelle.core.library.model.BookListRequest
import app.tfdn.lirelle.core.library.model.BookSummary
import app.tfdn.lirelle.core.library.model.ServerLibrary
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.core.reader.sync.LocalPosition
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.test.runTest
import okio.Buffer

class TestingKmpTest {

    @Test
    fun fakeAuthRepositoryHandlesOidcStateDecoding() = runTest {
        val auth = FakeAuthRepository()
        auth.oidcPending = true
        auth.oidcState = "state 1/2"

        assertTrue(auth.answersPendingOidc("bookorbit://callback?state=state%201%2F2#frag"))
        assertTrue(auth.answersPendingOidc("bookorbit://callback?state=state+1%2F2"))
        assertFalse(auth.answersPendingOidc("bookorbit://callback?state=other"))
        assertFalse(auth.answersPendingOidc("bookorbit://callback?state=%ZZ"))
    }

    @Test
    fun fakeLibraryChoiceAndRepositoryWorkInCommonTest() = runTest {
        val novels = ServerLibrary(LibraryId("1"), "Novels")
        val choice = FakeLibraryChoice()
        choice.libraries(listOf(novels))
        choice.choose(novels)
        assertEquals(LibraryChoiceState(listOf(novels), novels), choice.state.value)

        val repo = FakeLibraryRepository()
        repo.books = listOf(sampleBook(id = "1", title = "Dune"))
        val page = assertIs<ApiResult.Success<PageResult<BookSummary>>>(
            repo.bookPage(BookListRequest(), page = 0, size = 10),
        )
        assertEquals(1, repo.bookPageRequests.size)
        assertEquals(listOf("Dune"), page.value.items.map { it.title })
    }

    @Test
    fun fakeReaderComicAndInMemoryStoresWorkInCommonTest() = runTest {
        val reader = FakeReaderRepository().apply {
            fileContent = "hello-kmp".encodeToByteArray()
        }
        val sink = Buffer()
        val result = reader.download(FileId("f1"), audioless = false, sink = sink) {}
        assertIs<ApiResult.Success<Unit>>(result)
        assertEquals("hello-kmp", sink.readUtf8())

        val comics = FakeComicPages()
        comics.ready(index = 0, width = 800, height = 1200)
        assertIs<PageState.Ready>(comics.page(0).value)

        val positions = InMemoryPositionStore()
        val pos = LocalPosition(
            fileId = FileId("f1"),
            cfi = "epubcfi(/6/2)",
            percent = 0.25,
            at = Instant.fromEpochMilliseconds(1_000L),
        )
        positions.put(pos)
        assertEquals(pos, positions.get(FileId("f1")))
    }
}
