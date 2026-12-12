package app.tfdn.lirelle.feature.player.car

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.session.LibraryResult
import androidx.media3.session.SessionError
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.session.ServerKind
import com.google.common.collect.ImmutableList
import com.google.common.truth.Truth.assertThat
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Test
import org.junit.runner.RunWith

/** Service-level car browser: Profiles tab visibility, listing, and switching to a profile's Home. */
@RunWith(AndroidJUnit4::class)
class CarProfileBrowserTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val link = FakeCarLink()
    private val scope = CoroutineScope(Dispatchers.Unconfined)
    private val texts = CarTexts(context.resources)

    private val annShelves = FakeCarShelves().apply {
        places[CarPlace.Tab.Home] = CarAnswer.Nodes(listOf(CarNode.Book(BookId("1"), "Ann's Book", null)))
    }
    private val bobShelves = FakeCarShelves().apply {
        places[CarPlace.Tab.Home] = CarAnswer.Nodes(listOf(CarNode.Book(BookId("2"), "Bob's Book", null)))
    }

    private fun makeBrowser(id: String, shelves: FakeCarShelves) = CarBrowser(
        shelves,
        CarItems(context.resources, "app.tfdn.lirelle.covers", id),
        NoticeAsLine(texts),
        scope,
    )

    private val browsers = mutableMapOf(
        "ann" to makeBrowser("ann", annShelves),
        "bob" to makeBrowser("bob", bobShelves),
    )

    private var activeId: String? = "ann"
    private var listedProfiles: List<CarNode.Profile> = listOf(
        CarNode.Profile("ann", "Ann", ServerKind.BookOrbit, null, current = true, signInNeeded = false),
        CarNode.Profile("bob", "Bob", ServerKind.BookOrbit, null, current = false, signInNeeded = false),
    )
    private val switchedTo = mutableListOf<String>()
    private var switchSucceeds = true

    private val switcher = object : CarProfileSwitcher {
        override fun profiles(): List<CarNode.Profile> = listedProfiles

        override fun activeProfileId(): String? = activeId

        override suspend fun switchTo(profileId: String): Boolean {
            switchedTo += profileId
            if (!switchSucceeds) return false
            activeId = profileId
            return true
        }
    }

    private val signedOutError = context.carSignedOutError(openApp = null)

    private val router = CarProfileBrowser(
        items = CarItems(context.resources, "app.tfdn.lirelle.covers", ""),
        profiles = switcher,
        active = { activeId?.let(browsers::get) },
        scope = scope,
        notices = NoticeAsLine(texts),
        signedOutError = { signedOutError },
    )

    private fun <T> ListenableFuture<LibraryResult<T>>.now(): LibraryResult<T> {
        assertThat(isDone).isTrue()
        return get()
    }

    private fun LibraryResult<ImmutableList<MediaItem>>.ids(): List<String> = checkNotNull(value).map { it.mediaId }

    @Test
    fun `root omits Profiles tab when fewer than two profiles are listed`() {
        listedProfiles = listedProfiles.take(1)

        val tabs = router.children(link, "root", 0, 100).now()

        assertThat(tabs.ids()).containsExactly("tab/home", "tab/audiobooks", "tab/series", "tab/downloaded").inOrder()
    }

    @Test
    fun `root includes Profiles tab fifth when two or more profiles are listed`() {
        val tabs = router.children(link, "root", 0, 100).now()

        assertThat(tabs.ids())
            .containsExactly("tab/home", "tab/audiobooks", "tab/series", "tab/downloaded", "tab/profiles")
            .inOrder()
    }

    @Test
    fun `Profiles tab lists each profile and item lookup returns it`() {
        val items = router.children(link, "tab/profiles", 0, 100).now()

        assertThat(items.ids()).containsExactly("profile/ann", "profile/bob").inOrder()
        assertThat(router.item("profile/bob").now().value?.mediaMetadata?.title.toString()).isEqualTo("Bob")
        assertThat(router.item("profile/missing").now().resultCode).isEqualTo(SessionError.ERROR_BAD_VALUE)
    }

    @Test
    fun `opening another profile switches to it and returns its Home items`() {
        val home = router.children(link, "profile/bob", 0, 100).now()

        assertThat(switchedTo).containsExactly("bob")
        assertThat(home.ids()).containsExactly("book/bob/2")
        assertThat(checkNotNull(home.value).single().mediaMetadata.title.toString()).isEqualTo("Bob's Book")
    }

    @Test
    fun `opening the already active profile skips switching and returns its Home items`() {
        val home = router.children(link, "profile/ann", 0, 100).now()

        assertThat(switchedTo).isEmpty()
        assertThat(home.ids()).containsExactly("book/ann/1")
    }

    @Test
    fun `opening a profile that fails to switch returns BAD_VALUE`() {
        switchSucceeds = false

        val result = router.children(link, "profile/bob", 0, 100).now()

        assertThat(result.resultCode).isEqualTo(SessionError.ERROR_BAD_VALUE)
    }

    @Test
    fun `when signed out, root exposes Home with the signed-out notice line and sends authentication error`() {
        activeId = null
        listedProfiles = emptyList()

        val root = router.root().now()
        val tabs = router.children(link, "root", 0, 100).now()
        val home = router.children(link, "tab/home", 0, 100).now()

        assertThat(root.resultCode).isEqualTo(LibraryResult.RESULT_SUCCESS)
        assertThat(root.value?.mediaId).isEqualTo("root")
        assertThat(tabs.ids()).containsExactly("tab/home")
        assertThat(home.ids()).containsExactly("notice/SignedOut")
        assertThat(checkNotNull(home.value).single().mediaMetadata.title.toString())
            .isEqualTo("Open Lirelle on your phone to sign in.")
        assertThat(link.said).containsExactly(signedOutError, signedOutError)
    }

    @Test
    fun `when signed out, search and searchResult return the signed-out notice line cleanly`() {
        activeId = null
        listedProfiles = emptyList()

        val search = router.search(link, "alice", null).now()
        val results = router.searchResult(link, "alice", 0, 100).now()

        assertThat(search.resultCode).isEqualTo(LibraryResult.RESULT_SUCCESS)
        assertThat(link.found).containsExactly("alice" to 1)
        assertThat(results.resultCode).isEqualTo(LibraryResult.RESULT_SUCCESS)
        assertThat(results.ids()).containsExactly("notice/SignedOut")
        assertThat(link.said).containsExactly(signedOutError, signedOutError)
    }

    @Test
    fun `during a transient profile switch, no authentication error is sent`() {
        activeId = null

        val root = router.root().now()
        val children = router.children(link, "root", 0, 100).now()

        assertThat(root.resultCode).isEqualTo(LibraryResult.RESULT_SUCCESS)
        assertThat(children.resultCode).isEqualTo(SessionError.ERROR_INVALID_STATE)
        assertThat(link.said).isEmpty()
    }
}
