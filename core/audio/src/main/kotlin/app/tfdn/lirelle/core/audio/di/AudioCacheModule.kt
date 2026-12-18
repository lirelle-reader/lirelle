package app.tfdn.lirelle.core.audio.di

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import app.tfdn.lirelle.core.audio.ListeningFiles
import app.tfdn.lirelle.core.audio.cache.AudioCache
import app.tfdn.lirelle.core.session.profile.ProfileFolders
import app.tfdn.lirelle.core.session.profile.ProfileScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import okio.FileSystem

@BindingContainer
@ContributesTo(ProfileScope::class)
@OptIn(UnstableApi::class)
object AudioCacheModule {

    /**
     * One cache for the profile, in its cache folder, gone with it: a
     * [androidx.media3.datasource.cache.SimpleCache] locks its directory. The player reads through it, and a
     * download takes from it the files it holds whole.
     *
     * No closer here lets go of it: the closers of a profile run one after another, in no guaranteed order, and
     * the cache must not be released under a player still reading. The player's closer does it, once playback
     * has ended ([AudioCache.close]).
     */
    @Provides
    @SingleIn(ProfileScope::class)
    fun audioCache(
        context: Context,
        folders: ProfileFolders,
        fileSystem: FileSystem,
    ): AudioCache = AudioCache(context, folders.cache / ListeningFiles.Cache, fileSystem = fileSystem)
}
