package app.tfdn.lirelle.feature.book.di

import app.tfdn.lirelle.core.downloads.Downloads
import app.tfdn.lirelle.core.downloads.offline.KeptBookData
import app.tfdn.lirelle.core.downloads.offline.KeptPositions
import app.tfdn.lirelle.core.downloads.offline.LocalProgress
import app.tfdn.lirelle.core.session.profile.AppScope
import app.tfdn.lirelle.core.session.profile.ViewModelScope
import app.tfdn.lirelle.core.session.profile.CurrentProfile
import app.tfdn.lirelle.core.session.profile.ProfileScope
import app.tfdn.lirelle.core.session.profile.entry
import app.tfdn.lirelle.feature.book.download.DownloadedPages
import app.tfdn.lirelle.feature.book.download.KeptPages
import app.tfdn.lirelle.feature.book.download.KeptPlaces
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides

/** The book pages the device keeps are the open profile's downloads. */
@BindingContainer
@ContributesTo(ProfileScope::class)
object BookDownloadsModule {

    @Provides
    fun keptPages(
        downloads: Downloads,
        kept: KeptBookData,
        progress: LocalProgress,
        positions: KeptPositions,
    ): KeptPages = DownloadedPages(
        downloads,
        kept,
        KeptPlaces(progress::percentOf, progress::listeningOf, positions::refresh, progress::ownOf),
    )
}

/** The book page's objects of the open profile, for bridges into [AppScope]. */
@ContributesTo(ProfileScope::class)
interface BookProfileEntry {
    fun bookKeptPages(): KeptPages
}

/**
 * Gives the book page's view models the objects of the open profile. Unscoped, so each view model
 * gets those of the profile open when it is made.
 */
@BindingContainer
@ContributesTo(ViewModelScope::class)
object BookBridges {

    @Provides
    fun keptPages(current: CurrentProfile): KeptPages = current.entry<BookProfileEntry>().bookKeptPages()
}
