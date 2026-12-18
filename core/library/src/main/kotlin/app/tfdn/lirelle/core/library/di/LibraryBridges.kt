package app.tfdn.lirelle.core.library.di

import app.tfdn.lirelle.core.library.AchievementsRepository
import app.tfdn.lirelle.core.library.AudioRepository
import app.tfdn.lirelle.core.library.BookJournalRepository
import app.tfdn.lirelle.core.library.LibraryChoice
import app.tfdn.lirelle.core.library.LibraryRepository
import app.tfdn.lirelle.core.library.NotebookRepository
import app.tfdn.lirelle.core.library.ReaderRepository
import app.tfdn.lirelle.core.library.ReadingChanges
import app.tfdn.lirelle.core.library.RecentSearches
import app.tfdn.lirelle.core.library.SourceCapabilities
import app.tfdn.lirelle.core.library.TtsRepository
import app.tfdn.lirelle.core.session.profile.ViewModelScope
import app.tfdn.lirelle.core.session.profile.CurrentProfile
import app.tfdn.lirelle.core.session.profile.ProfileScope
import app.tfdn.lirelle.core.session.profile.entry
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides

/** The library's objects of the open profile, for what Metro cannot inject them into directly. */
@ContributesTo(ProfileScope::class)
interface LibraryProfileEntry {
    fun recentSearches(): RecentSearches

    fun libraryChoice(): LibraryChoice

    fun libraryRepository(): LibraryRepository

    fun libraryAudioRepository(): AudioRepository

    fun libraryReaderRepository(): ReaderRepository

    fun libraryBookJournalRepository(): BookJournalRepository

    fun libraryTtsRepository(): TtsRepository

    fun libraryAchievementsRepository(): AchievementsRepository

    fun libraryNotebookRepository(): NotebookRepository

    fun libraryReadingChanges(): ReadingChanges

    fun librarySourceCapabilities(): SourceCapabilities
}

/**
 * Gives view models the library's objects of the open profile. Unscoped, and in no component that outlives
 * a profile: each view model gets those of the profile open when it is made. View models only: a bridge may
 * answer with the profile closed last, which a service must never act on.
 */
@BindingContainer
@ContributesTo(ViewModelScope::class)
object LibraryBridges {

    @Provides
    fun recentSearches(current: CurrentProfile): RecentSearches = current.entry<LibraryProfileEntry>().recentSearches()

    @Provides
    fun libraryChoice(current: CurrentProfile): LibraryChoice = current.entry<LibraryProfileEntry>().libraryChoice()

    /** What the source of the profile open when the view model is made can do: a switch makes new view models. */
    @Provides
    fun capabilities(current: CurrentProfile): SourceCapabilities =
        current.entry<LibraryProfileEntry>().librarySourceCapabilities()
}

/**
 * Gives view models what the open profile's server says of its books, and the word that this device changed
 * it. Unscoped, and in no component that outlives a profile: each view model gets those of the profile open
 * when it is made.
 */
@BindingContainer
@ContributesTo(ViewModelScope::class)
object LibraryRepositoryBridges {

    @Provides
    fun library(current: CurrentProfile): LibraryRepository = current.entry<LibraryProfileEntry>().libraryRepository()

    @Provides
    fun audio(current: CurrentProfile): AudioRepository = current.entry<LibraryProfileEntry>().libraryAudioRepository()

    @Provides
    fun reader(current: CurrentProfile): ReaderRepository =
        current.entry<LibraryProfileEntry>().libraryReaderRepository()

    @Provides
    fun bookJournal(current: CurrentProfile): BookJournalRepository =
        current.entry<LibraryProfileEntry>().libraryBookJournalRepository()

    @Provides
    fun tts(current: CurrentProfile): TtsRepository =
        current.entry<LibraryProfileEntry>().libraryTtsRepository()

    @Provides
    fun achievements(current: CurrentProfile): AchievementsRepository =
        current.entry<LibraryProfileEntry>().libraryAchievementsRepository()

    @Provides
    fun notebook(current: CurrentProfile): NotebookRepository =
        current.entry<LibraryProfileEntry>().libraryNotebookRepository()

    @Provides
    fun readingChanges(current: CurrentProfile): ReadingChanges =
        current.entry<LibraryProfileEntry>().libraryReadingChanges()
}
