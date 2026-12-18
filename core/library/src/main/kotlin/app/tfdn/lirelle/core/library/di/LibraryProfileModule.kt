package app.tfdn.lirelle.core.library.di

import app.tfdn.lirelle.core.library.DataStoreLibraryChoice
import app.tfdn.lirelle.core.library.DataStoreRecentSearches
import app.tfdn.lirelle.core.library.LibraryChoice
import app.tfdn.lirelle.core.library.LibraryFiles
import app.tfdn.lirelle.core.library.RecentSearches
import app.tfdn.lirelle.core.session.profile.ProfileFolders
import app.tfdn.lirelle.core.session.profile.ProfileLife
import app.tfdn.lirelle.core.session.profile.ProfileScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CoroutineScope

/**
 * What the library keeps for one profile on the device. Made with the profile, in its folders, and gone with
 * them. What its server says of its books comes from the profile's source.
 */
@BindingContainer
@ContributesTo(ProfileScope::class)
object LibraryProfileModule {

    /** A file of its own: what was searched is the account's, where the views' layout is the device's. */
    @Provides
    @SingleIn(ProfileScope::class)
    fun recentSearches(folders: ProfileFolders, @ProfileLife life: CoroutineScope): RecentSearches =
        DataStoreRecentSearches(folders.newDataStore(LibraryFiles.Searches, life))

    /** A file of its own too: the libraries are the server's, and the one shown is the account's choice. */
    @Provides
    @SingleIn(ProfileScope::class)
    fun libraryChoice(folders: ProfileFolders, @ProfileLife life: CoroutineScope): LibraryChoice =
        DataStoreLibraryChoice(folders.newDataStore(LibraryFiles.Choice, life))
}
