package app.tfdn.lirelle.source.audiobookshelf.listening

import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.library.model.AudioBookmark
import app.tfdn.lirelle.core.library.model.BookmarkCreateResult
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.source.audiobookshelf.testing.H2g2Id
import app.tfdn.lirelle.source.audiobookshelf.testing.LibraryRoutes
import app.tfdn.lirelle.source.audiobookshelf.testing.bodyText
import app.tfdn.lirelle.source.audiobookshelf.testing.ListeningRig
import app.tfdn.lirelle.source.audiobookshelf.testing.fixtureBody
import app.tfdn.lirelle.source.audiobookshelf.testing.itemPath
import app.tfdn.lirelle.source.audiobookshelf.testing.routeAnswer
import com.google.common.truth.Truth.assertThat
import java.time.Instant
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Headers.Companion.headersOf
import org.junit.After
import org.junit.Before
import org.junit.Test

private const val BookmarkPath = "/api/me/item/$H2g2Id/bookmark"

/**
 * The server's bookmarks: a time and a title. `me` is lecteur's three on H2G2; the book's chapters come from its
 * manifest.
 */
class AbsBookmarksTest {

    private val server = MockWebServer()
    private lateinit var routes: LibraryRoutes
    private lateinit var rig: ListeningRig
    private val book = BookId(H2g2Id)

    @Before
    fun setUp() {
        server.start()
        routes = LibraryRoutes(server)
        routes.answer("/api/me", fixtureBody("me"))
        routes.answer(itemPath(H2g2Id), fixtureBody("item-h2g2-expanded"))
        rig = ListeningRig(server)
    }

    @After
    fun tearDown() {
        server.close()
    }

    private fun mine(id: String, positionMs: Long, title: String) =
        AudioBookmark(id, book, positionMs, null, title, null, null, null)

    private fun list() = (runBlocking { rig.bookmarks.list(book) } as ApiResult.Success).value

    private fun create(bookmark: AudioBookmark) = runBlocking { rig.bookmarks.create(book, bookmark) }

    private fun text(code: Int, body: String) =
        MockResponse(code = code, headers = headersOf("Content-Type", "text/plain"), body = body)

    @Test
    fun `the book's bookmarks come in position order, placed in their chapters`() {
        val bookmarks = list()

        assertThat(bookmarks.map { it.id }).containsExactly("600", "5400", "12000").inOrder()
        assertThat(bookmarks.map { it.positionMs }).containsExactly(600_000L, 5_400_000L, 12_000_000L).inOrder()
        assertThat(bookmarks.map { it.title })
            .containsExactly("Le poisson Babel", "Les Vogons", "Magrathea").inOrder()
        val chapters = rig.manifests.kept(H2g2Id)!!.audio.chapters
        val expected = chapters.last { it.startMs <= 600_000 }.id
        assertThat(bookmarks.first().chapterId).isEqualTo(expected)
        assertThat(bookmarks.first().createdAt).isEqualTo(Instant.ofEpochMilli(1795784070492))
        assertThat(bookmarks.map { it.updatedAt to it.note }.toSet()).containsExactly(null to null)
        assertThat(bookmarks.all { it.bookId == book }).isTrue()
    }

    @Test
    fun `another book's bookmarks are not listed`() {
        val other = "00000000-0000-0000-0000-000000000000"
        routes.answer(itemPath(other), fixtureBody("item-petit-prince-expanded"))

        val result = runBlocking { rig.bookmarks.list(BookId(other)) }

        assertThat(result).isEqualTo(ApiResult.Success(emptyList<AudioBookmark>()))
    }

    @Test
    fun `a manifest that cannot be read leaves the chapters out, and the list comes`() {
        routes.fail(itemPath(H2g2Id), 500)

        val bookmarks = list()

        assertThat(bookmarks).hasSize(3)
        assertThat(bookmarks.map { it.chapterId }.toSet()).containsExactly(null)
    }

    @Test
    fun `a new bookmark is posted at its time, and known by it from then on`() {
        routes.answer(BookmarkPath, fixtureBody("bookmark-created"))

        val result = create(mine("uuid-1", 125_500, "Ici"))

        val created = (result as ApiResult.Success).value as BookmarkCreateResult.Created
        assertThat(created.bookmark.id).isEqualTo("125.5")
        assertThat(created.bookmark.positionMs).isEqualTo(125_500)
        assertThat(routes.requests(BookmarkPath).single().bodyText()).isEqualTo("""{"time":125.5,"title":"Ici"}""")
        assertThat(rig.bookmarkIds.timeOf("uuid-1")).isEqualTo(125.5)
    }

    @Test
    fun `a blank title is the chapter's title, or the clock without chapters`() {
        routes.answer(BookmarkPath, fixtureBody("bookmark-created"))
        val chapter = rig.manifests.let { runBlocking { it.read(rig.profileServer.remote(), H2g2Id) } }!!
            .audio.chapters.last { it.startMs <= 125_500 }

        create(mine("uuid-1", 125_500, "  "))
        assertThat(routes.requests(BookmarkPath).last().bodyText())
            .isEqualTo("""{"time":125.5,"title":"${chapter.title}"}""")

        routes.fail(itemPath(H2g2Id), 500)
        val bare = ListeningRig(server)
        runBlocking { bare.bookmarks.create(book, mine("uuid-2", 5_025_000, "")) }
        assertThat(routes.requests(BookmarkPath).last().bodyText()).isEqualTo("""{"time":5025.0,"title":"1:23:45"}""")
    }

    @Test
    fun `ours sent again is answered from the stored one, nothing posted`() {
        val result = create(mine("uuid-1", 600_000, "Le poisson Babel"))

        val created = (result as ApiResult.Success).value as BookmarkCreateResult.Created
        assertThat(created.bookmark.id).isEqualTo("600")
        assertThat(routes.requests(BookmarkPath)).isEmpty()
        assertThat(rig.bookmarkIds.timeOf("uuid-1")).isEqualTo(600.0)
    }

    @Test
    fun `another title at a stored time goes a millisecond further, so that nothing is renamed`() {
        routes.answer(BookmarkPath) {
            routeAnswer("""{"libraryItemId":"$H2g2Id","time":600.001,"title":"Autre","createdAt":1}""")
        }

        val result = create(mine("uuid-1", 600_000, "Autre"))

        assertThat(routes.requests(BookmarkPath).single().bodyText()).isEqualTo("""{"time":600.001,"title":"Autre"}""")
        val created = (result as ApiResult.Success).value as BookmarkCreateResult.Created
        assertThat(created.bookmark.id).isEqualTo("600.001")
    }

    @Test
    fun `a taken millisecond too goes on to the next free one`() {
        routes.answer("/api/me") {
            routeAnswer(
                """{"mediaProgress":[],"bookmarks":[
                {"libraryItemId":"$H2g2Id","time":600,"title":"A","createdAt":1},
                {"libraryItemId":"$H2g2Id","time":600.001,"title":"B","createdAt":2}]}""",
            )
        }
        routes.answer(BookmarkPath, fixtureBody("bookmark-created"))

        create(mine("uuid-1", 600_000, "C"))

        assertThat(routes.requests(BookmarkPath).single().bodyText()).isEqualTo("""{"time":600.002,"title":"C"}""")
    }

    @Test
    fun `an edit patches the time and title, with no note`() {
        routes.answer(BookmarkPath, fixtureBody("bookmark-renamed").replace("125.5", "600.0"))

        val result = runBlocking { rig.bookmarks.edit(book, "600", "Babel", note = "ignored") }

        val bookmark = (result as ApiResult.Success).value
        assertThat(bookmark.title).isEqualTo("Renamed")
        val request = routes.requests(BookmarkPath).single()
        assertThat(request.method).isEqualTo("PATCH")
        assertThat(request.bodyText()).isEqualTo("""{"time":600.0,"title":"Babel"}""")
    }

    @Test
    fun `an edit by the id the app gave goes to the time the bookmark got`() {
        routes.answer(BookmarkPath, fixtureBody("bookmark-created"))
        create(mine("uuid-1", 125_500, "Ici"))
        routes.answer(BookmarkPath, fixtureBody("bookmark-renamed"))

        val result = runBlocking { rig.bookmarks.edit(book, "uuid-1", "Renamed", null) }

        assertThat((result as ApiResult.Success).value.id).isEqualTo("125.5")
        assertThat(routes.requests(BookmarkPath).last().bodyText()).isEqualTo("""{"time":125.5,"title":"Renamed"}""")
    }

    @Test
    fun `an id the profile does not know is not found and nothing is asked`() {
        val edited = runBlocking { rig.bookmarks.edit(book, "uuid-unknown", "x", null) }
        val deleted = runBlocking { rig.bookmarks.delete(book, "uuid-unknown") }

        assertThat(edited).isEqualTo(ApiResult.Failure(ApiError.NotFound))
        assertThat(deleted).isEqualTo(ApiResult.Failure(ApiError.NotFound))
        assertThat(routes.requests(BookmarkPath)).isEmpty()
    }

    @Test
    fun `a bookmark the server no longer has is not found, for an edit and for a delete`() {
        routes.answer(BookmarkPath) { text(404, "Not Found") }
        routes.answer("$BookmarkPath/125.5") { text(404, "Not Found") }

        assertThat(runBlocking { rig.bookmarks.edit(book, "125.5", "x", null) })
            .isEqualTo(ApiResult.Failure(ApiError.NotFound))
        assertThat(runBlocking { rig.bookmarks.delete(book, "125.5") })
            .isEqualTo(ApiResult.Failure(ApiError.NotFound))
    }

    @Test
    fun `a delete names the time in the path`() {
        routes.answer("$BookmarkPath/125.5") { text(200, "OK") }

        val result = runBlocking { rig.bookmarks.delete(book, "125.5") }

        assertThat(result).isEqualTo(ApiResult.Success(Unit))
        assertThat(routes.requests("$BookmarkPath/125.5").single().method).isEqualTo("DELETE")
    }
}
