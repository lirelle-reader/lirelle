package app.tfdn.lirelle.source.audiobookshelf.listening

import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.core.network.AuthHeader
import app.tfdn.lirelle.source.audiobookshelf.library.AbsProgress
import app.tfdn.lirelle.source.audiobookshelf.testing.FakeProfileSession
import app.tfdn.lirelle.source.audiobookshelf.testing.H2g2Id
import app.tfdn.lirelle.source.audiobookshelf.testing.LibraryRoutes
import app.tfdn.lirelle.source.audiobookshelf.testing.ListeningRig
import app.tfdn.lirelle.source.audiobookshelf.testing.RefresherRig
import app.tfdn.lirelle.source.audiobookshelf.testing.TestDevice
import app.tfdn.lirelle.source.audiobookshelf.testing.absSession
import app.tfdn.lirelle.source.audiobookshelf.testing.fixtureBody
import app.tfdn.lirelle.source.audiobookshelf.testing.itemPath
import app.tfdn.lirelle.source.audiobookshelf.testing.libraryServer
import app.tfdn.lirelle.source.audiobookshelf.testing.recordedManifest
import app.tfdn.lirelle.source.audiobookshelf.testing.serverUrl
import com.google.common.truth.Truth.assertThat
import kotlin.time.Clock
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockWebServer
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.After
import org.junit.Before
import org.junit.Test

/** The Hitchhiker's Guide's first track. */
private const val FirstIno = "1360199817263853990"

/** Astérix, a comic: an item without audio. */
private const val AsterixId = "9bbf1b05-7db2-4018-8225-753eadee8fac"

/**
 * What the player plays of an Audiobookshelf book: its manifest, read from the item at each load, and the address of
 * each of its files, on the session's server, without a token: the profile's client adds the bearer.
 */
class AbsAudioTest {

    private val server = MockWebServer()
    private lateinit var routes: LibraryRoutes
    private lateinit var rig: ListeningRig

    @Before
    fun setUp() {
        server.start()
        routes = LibraryRoutes(server)
        routes.answer(itemPath(H2g2Id), fixtureBody("item-h2g2-expanded"))
        routes.answer(itemPath(AsterixId), fixtureBody("item-asterix-expanded"))
        rig = ListeningRig(server)
    }

    @After
    fun tearDown() {
        server.close()
    }

    private fun manifest(id: String) = runBlocking { rig.audio.manifest(BookId(id)) }

    @Test
    fun `the manifest is read from the whole item at every load, and kept`() {
        val first = (manifest(H2g2Id) as ApiResult.Success).value
        manifest(H2g2Id)

        assertThat(first).isEqualTo(recordedManifest().audio)
        val asked = routes.requests(itemPath(H2g2Id))
        assertThat(asked).hasSize(2)
        assertThat(asked.map { it.url.queryParameter("expanded") }.distinct()).containsExactly("1")
        assertThat(rig.manifests.kept(H2g2Id)?.audio).isEqualTo(first)
    }

    @Test
    fun `an item without audio, one the account may not see, or an id of no item is not found`() {
        assertThat((manifest(AsterixId) as ApiResult.Failure).error).isEqualTo(ApiError.NotFound)

        routes.fail(itemPath(H2g2Id), 403)
        assertThat((manifest(H2g2Id) as ApiResult.Failure).error).isEqualTo(ApiError.NotFound)

        assertThat((manifest("a/b") as ApiResult.Failure).error).isEqualTo(ApiError.NotFound)
    }

    @Test
    fun `a file's address is its item's file route on the profile's server, with no token in it`() {
        val url = rig.audio.assetUrl(BookId(H2g2Id), FirstIno)

        assertThat(url).isEqualTo("${server.serverUrl}/api/items/$H2g2Id/file/$FirstIno")
        assertThat(url).doesNotContain("token")
    }

    @Test
    fun `a server kept under a path keeps it in a file's address`() {
        val session = FakeProfileSession(absSession("https://host.example/audiobookshelf"))
        val progress = AbsProgress({ emptyList() }, Clock.System::now)
        val audio = AbsAudio(libraryServer(server, session), progress, AbsManifests(), TestDevice)

        assertThat(audio.assetUrl(BookId(H2g2Id), FirstIno))
            .isEqualTo("https://host.example/audiobookshelf/api/items/$H2g2Id/file/$FirstIno")
    }

    @Test
    fun `a file or a book that cannot be one of Audiobookshelf's has no address`() {
        assertThat(rig.audio.assetUrl(BookId(H2g2Id), "1/2")).isNull()
        assertThat(rig.audio.assetUrl(BookId(H2g2Id), "")).isNull()
        assertThat(rig.audio.assetUrl(BookId("a/b"), FirstIno)).isNull()
    }

    @Test
    fun `a file's address is on the session's server, where the profile's authorizer gives it the bearer`() {
        val refresher = RefresherRig(server)
        refresher.signIn()
        val audio = AbsAudio(libraryServer(server, refresher.profile), rig.progress, rig.manifests, TestDevice)

        val url = audio.assetUrl(BookId(H2g2Id), FirstIno)!!.toHttpUrl()

        val header = runBlocking { refresher.refresher.header(url) }
        assertThat(header).isEqualTo(AuthHeader("Authorization", "Bearer access-1"))
    }
}
