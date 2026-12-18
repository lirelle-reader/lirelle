package app.tfdn.lirelle.core.history.di

import app.tfdn.lirelle.core.history.HistoryRepository
import app.tfdn.lirelle.core.history.ReadRecordCache
import app.tfdn.lirelle.core.history.ReadingStatsRepository
import app.tfdn.lirelle.core.session.profile.ViewModelScope
import app.tfdn.lirelle.core.session.profile.CurrentProfile
import app.tfdn.lirelle.core.session.profile.ProfileScope
import app.tfdn.lirelle.core.session.profile.entry
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides

/**
 * The history's objects of the open profile, for what Metro cannot inject them into directly. The repository is the
 * profile's source's; the cache of reads is the profile's own.
 */
@ContributesTo(ProfileScope::class)
interface HistoryProfileEntry {
    fun historyRepository(): HistoryRepository

    fun historyReadRecordCache(): ReadRecordCache

    fun readingStatsRepository(): ReadingStatsRepository
}

/**
 * Gives view models the history of the open profile. Unscoped, and in no component that outlives a profile:
 * each view model gets that of the profile open when it is made.
 */
@BindingContainer
@ContributesTo(ViewModelScope::class)
object HistoryBridges {

    @Provides
    fun repository(current: CurrentProfile): HistoryRepository =
        current.entry<HistoryProfileEntry>().historyRepository()

    @Provides
    fun readRecordCache(current: CurrentProfile): ReadRecordCache =
        current.entry<HistoryProfileEntry>().historyReadRecordCache()

    @Provides
    fun readingStats(current: CurrentProfile): ReadingStatsRepository =
        current.entry<HistoryProfileEntry>().readingStatsRepository()
}
