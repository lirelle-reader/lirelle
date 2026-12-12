@file:OptIn(UnstableApi::class)

package app.tfdn.lirelle.feature.player.car

import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.SessionError
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Service-level car browser that outlives a single profile: it answers the root (adding the Profiles tab when
 * two or more profiles are listed), the Profiles tab itself, and profile taps (switching the device's profile on
 * [scope] and returning the newly active profile's Home). Every other request delegates to the [active] profile's
 * [CarBrowser].
 *
 * Running profile switches on the service's [scope] rather than the closing profile's scope ensures the car's
 * `onGetChildren("profile/<id>")` future completes with the new profile's Home instead of being cancelled when
 * the previous profile closes.
 */
class CarProfileBrowser(
    private val items: CarItems,
    private val profiles: CarProfileSwitcher,
    private val active: () -> CarBrowser?,
    private val scope: CoroutineScope,
    private val closed: () -> Boolean = { false },
    private val notices: CarNotices? = null,
    private val signedOutError: () -> SessionError? = { null },
) : CarBrowseHandler {

    override fun root(): ListenableFuture<LibraryResult<MediaItem>> =
        if (closed()) {
            invalidState()
        } else {
            Futures.immediateFuture(LibraryResult.ofItem(items.root(), items.rootParams))
        }

    override fun children(
        car: CarLink,
        parentId: String,
        page: Int,
        pageSize: Int,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
        if (closed()) return invalidState()
        return when (val place = CarIds.placeOf(parentId)) {
            CarPlace.Root -> rootChildren(car, page, pageSize)
            CarPlace.Tab.Profiles -> profilesChildren(car, page, pageSize)
            is CarPlace.OneProfile -> openProfile(car, place.id, page, pageSize)
            null -> Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_BAD_VALUE))
            else -> active()?.children(car, parentId, page, pageSize) ?: signedOutNotice(car, page)
        }
    }

    override fun item(mediaId: String): ListenableFuture<LibraryResult<MediaItem>> {
        if (closed()) return invalidState()
        return when (val place = CarIds.placeOf(mediaId)) {
            CarPlace.Root -> Futures.immediateFuture(LibraryResult.ofItem(items.root(), null))
            is CarPlace.Tab -> Futures.immediateFuture(LibraryResult.ofItem(items.of(CarNode.Tab(place)), null))
            is CarPlace.OneProfile -> {
                val found = profiles.profiles().firstOrNull { it.id == place.id }
                Futures.immediateFuture(
                    found?.let { LibraryResult.ofItem(items.of(it), null) }
                        ?: LibraryResult.ofError(SessionError.ERROR_BAD_VALUE),
                )
            }
            else -> active()?.item(mediaId) ?: invalidState()
        }
    }

    override fun search(car: CarLink, query: String, params: LibraryParams?): ListenableFuture<LibraryResult<Void>> =
        when {
            closed() -> invalidState()
            isSignedOut -> {
                signedOutError()?.let(car::say)
                if (query.isNotEmpty()) car.searchChanged(query, 1, params)
                Futures.immediateFuture(LibraryResult.ofVoid())
            }
            else -> active()?.search(car, query, params) ?: invalidState()
        }

    override fun searchResult(
        car: CarLink,
        query: String,
        page: Int,
        pageSize: Int,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> =
        when {
            closed() -> invalidState()
            isSignedOut -> signedOutNotice(car, page)
            else -> active()?.searchResult(car, query, page, pageSize) ?: invalidState()
        }

    override fun forget(controller: Any) {
        active()?.forget(controller)
    }

    private val isSignedOut: Boolean get() = active() == null && profiles.profiles().isEmpty()

    private fun rootChildren(
        car: CarLink,
        page: Int,
        pageSize: Int,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
        if (isSignedOut) {
            signedOutError()?.let(car::say)
            val tab = listOf(CarPlace.Tab.Home).pageOf(page, pageSize).map { items.of(CarNode.Tab(it)) }
            return Futures.immediateFuture(LibraryResult.ofItemList(tab, null))
        }
        if (active() == null) return invalidState()
        val tabs = if (profiles.profiles().size >= 2) {
            CarPlace.Tab.main + CarPlace.Tab.Profiles
        } else {
            CarPlace.Tab.main
        }
        val pageItems = tabs.pageOf(page, pageSize).map { items.of(CarNode.Tab(it)) }
        return Futures.immediateFuture(LibraryResult.ofItemList(pageItems, null))
    }

    private fun profilesChildren(
        car: CarLink,
        page: Int,
        pageSize: Int,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
        if (isSignedOut) return signedOutNotice(car, page)
        val pageItems = profiles.profiles().pageOf(page, pageSize).map(items::of)
        return Futures.immediateFuture(LibraryResult.ofItemList(pageItems, null))
    }

    private fun signedOutNotice(car: CarLink, page: Int): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
        if (!isSignedOut) return invalidState()
        signedOutError()?.let(car::say)
        val result = if (page > 0 || notices == null) {
            LibraryResult.ofItemList(emptyList(), null)
        } else {
            notices.answer(CarNotice.SignedOut, car)
        }
        return Futures.immediateFuture(result)
    }

    /**
     * Opens [profileId]: switches to it if it is not already active, then returns its Home items so the driver
     * lands straight on the new profile's books.
     */
    private fun openProfile(
        car: CarLink,
        profileId: String,
        page: Int,
        pageSize: Int,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
        val future = SettableFuture.create<LibraryResult<ImmutableList<MediaItem>>>()
        val gone = { future.set(LibraryResult.ofError(SessionError.ERROR_INVALID_STATE)) }
        scope.launch {
            if (closed()) {
                gone()
                return@launch
            }
            if (profileId != profiles.activeProfileId() && !profiles.switchTo(profileId)) {
                future.set(LibraryResult.ofError(SessionError.ERROR_BAD_VALUE))
                return@launch
            }
            val browser = active()
            if (browser == null || closed()) {
                gone()
            } else {
                val result = browser.childrenResult(car, CarPlace.Tab.Home, page, pageSize)
                if (active() === browser && !closed()) future.set(result) else gone()
            }
        }.invokeOnCompletion { gone() }
        return future
    }
}

private fun <T : Any> invalidState(): ListenableFuture<LibraryResult<T>> =
    Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_INVALID_STATE))
