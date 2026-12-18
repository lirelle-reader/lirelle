package app.tfdn.lirelle.core.audio.di

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import app.tfdn.lirelle.core.audio.bookmarks.AudioBookmarks
import app.tfdn.lirelle.core.audio.bookmarks.BookmarkFlusher
import app.tfdn.lirelle.core.audio.bookmarks.BookmarkQueue
import app.tfdn.lirelle.core.audio.bookmarks.DataStoreBookmarkQueue
import app.tfdn.lirelle.core.audio.bookmarks.DefaultAudioBookmarks
import app.tfdn.lirelle.core.audio.bookmarks.forSource
import app.tfdn.lirelle.core.library.AudioBookmarkRepository
import app.tfdn.lirelle.core.library.SourceCapabilities
import app.tfdn.lirelle.core.session.profile.ProfileLife
import app.tfdn.lirelle.core.session.profile.ProfileScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CoroutineScope
import kotlin.time.Clock

/** The audiobook bookmarks of one profile: as its listening ([AudioCoreModule]), its own for its whole life. */
@BindingContainer
@ContributesTo(ProfileScope::class)
object AudioBookmarksModule {

    /**
     * In the profile's listening file, under a key of its own: gone with the profile's folder. Nothing is queued
     * for a source without audio bookmarks (spec 2c).
     */
    @Provides
    @SingleIn(ProfileScope::class)
    fun bookmarkQueue(
        @ListeningDataStore dataStore: DataStore<Preferences>,
        capabilities: SourceCapabilities,
    ): BookmarkQueue = DataStoreBookmarkQueue(dataStore).forSource(capabilities)

    /** It lives as long as the profile ([flusherScope]). */
    @Provides
    @SingleIn(ProfileScope::class)
    fun bookmarkFlusher(
        queue: BookmarkQueue,
        repository: AudioBookmarkRepository,
        @ProfileLife life: CoroutineScope,
    ): BookmarkFlusher = BookmarkFlusher(
        queue = queue,
        repository = repository,
        scope = flusherScope(life),
    )

    @Provides
    @SingleIn(ProfileScope::class)
    fun audioBookmarks(queue: BookmarkQueue, flusher: BookmarkFlusher, clock: Clock): AudioBookmarks =
        DefaultAudioBookmarks(queue, flusher, clock)
}
