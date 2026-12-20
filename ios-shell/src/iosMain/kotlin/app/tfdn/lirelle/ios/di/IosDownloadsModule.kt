package app.tfdn.lirelle.ios.di

import app.tfdn.lirelle.core.audio.narration.ReadAlongMap
import app.tfdn.lirelle.core.downloads.AskRefusal
import app.tfdn.lirelle.core.downloads.ClosingDeletions
import app.tfdn.lirelle.core.downloads.DeleteResult
import app.tfdn.lirelle.core.downloads.DownloadRemovals
import app.tfdn.lirelle.core.downloads.DownloadSurroundings
import app.tfdn.lirelle.core.downloads.Downloads
import app.tfdn.lirelle.core.downloads.QueueState
import app.tfdn.lirelle.core.downloads.model.DownloadFormat
import app.tfdn.lirelle.core.downloads.model.DownloadedBook
import app.tfdn.lirelle.core.downloads.offline.KeptBookData
import app.tfdn.lirelle.core.downloads.offline.KeptReading
import app.tfdn.lirelle.core.downloads.store.DownloadFiles
import app.tfdn.lirelle.core.downloads.update.DownloadUpdates
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.library.model.AudioManifest
import app.tfdn.lirelle.core.library.model.BookDetail
import app.tfdn.lirelle.core.library.offline.BookHolds
import app.tfdn.lirelle.core.library.offline.DownloadedFiles
import app.tfdn.lirelle.core.session.profile.CurrentProfile
import app.tfdn.lirelle.core.session.profile.ProfileScope
import app.tfdn.lirelle.core.session.profile.ViewModelScope
import app.tfdn.lirelle.core.session.profile.entry
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import okio.Path

/**
 * Placeholder iOS [Downloads] and [KeptBookData] bindings until the iOS background download queue
 * is wired in a subsequent Phase 4 milestone.
 */
@BindingContainer
@ContributesTo(ProfileScope::class)
object IosDownloadsModule {

    @Provides
    @SingleIn(ProfileScope::class)
    fun downloads(): Downloads = NoOpIosDownloads

    @Provides
    @SingleIn(ProfileScope::class)
    fun keptBookData(): KeptBookData = NoOpIosKeptBookData

    @Provides
    fun bookHolds(): BookHolds = BookHolds.None

    @Provides
    fun downloadedFiles(): DownloadedFiles = DownloadedFiles.None

    @Provides
    @SingleIn(ProfileScope::class)
    fun downloadRemovals(): DownloadRemovals = NoOpIosDownloadRemovals

    @Provides
    @SingleIn(ProfileScope::class)
    fun downloadUpdates(): DownloadUpdates = NoOpIosDownloadUpdates

    @Provides
    @SingleIn(ProfileScope::class)
    fun closingDeletions(): ClosingDeletions = NoOpIosClosingDeletions
}

@ContributesTo(ProfileScope::class)
interface IosDownloadsProfileEntry {
    fun downloadSurroundings(): DownloadSurroundings
    fun downloadsQueue(): Downloads
    fun keptBookData(): KeptBookData
    fun downloadRemovals(): DownloadRemovals
    fun downloadUpdates(): DownloadUpdates
    fun downloadClosingDeletions(): ClosingDeletions
    fun downloadFiles(): DownloadFiles
}

@BindingContainer
@ContributesTo(ViewModelScope::class)
object IosDownloadsBridges {

    @Provides
    fun surroundings(current: CurrentProfile): DownloadSurroundings =
        current.entry<IosDownloadsProfileEntry>().downloadSurroundings()

    @Provides
    fun downloads(current: CurrentProfile): Downloads =
        current.entry<IosDownloadsProfileEntry>().downloadsQueue()

    @Provides
    fun keptBookData(current: CurrentProfile): KeptBookData =
        current.entry<IosDownloadsProfileEntry>().keptBookData()

    @Provides
    fun removals(current: CurrentProfile): DownloadRemovals =
        current.entry<IosDownloadsProfileEntry>().downloadRemovals()

    @Provides
    fun updates(current: CurrentProfile): DownloadUpdates =
        current.entry<IosDownloadsProfileEntry>().downloadUpdates()

    @Provides
    fun closingDeletions(current: CurrentProfile): ClosingDeletions =
        current.entry<IosDownloadsProfileEntry>().downloadClosingDeletions()

    @Provides
    fun files(current: CurrentProfile): DownloadFiles =
        current.entry<IosDownloadsProfileEntry>().downloadFiles()
}

private object NoOpIosClosingDeletions : ClosingDeletions {
    override suspend fun deleteAtClose(bookId: BookId) = Unit
    override suspend fun keepAfterAll(bookId: BookId) = Unit
}

private object NoOpIosDownloads : Downloads {
    private val emptyQueue = QueueState(
        active = null,
        waiting = emptyList(),
        waitReason = null,
        leftBytes = null,
    )

    override val books: Flow<List<DownloadedBook>> = flowOf(emptyList())

    override val queue: Flow<QueueState> = flowOf(emptyQueue)

    override fun book(bookId: BookId): Flow<DownloadedBook?> = flowOf(null)

    override suspend fun ask(bookId: BookId, formats: Set<DownloadFormat>): AskRefusal = AskRefusal.NotAllowed

    override suspend fun cancel(bookId: BookId, format: DownloadFormat?) = Unit

    override suspend fun retry(bookId: BookId) = Unit

    override suspend fun allowAnyNetworkNow() = Unit

    override suspend fun markOpened(bookId: BookId) = Unit
}

private object NoOpIosKeptBookData : KeptBookData {
    override suspend fun keep(detail: BookDetail, readingPercent: Int?, readAt: Instant?) = Unit

    override suspend fun detail(bookId: BookId): BookDetail? = null

    override suspend fun reading(bookId: BookId): KeptReading? = null

    override fun coverFile(bookId: BookId): Path? = null

    override suspend fun keepManifest(manifest: AudioManifest) = Unit

    override suspend fun manifest(bookId: BookId): AudioManifest? = null

    override suspend fun keepMap(bookId: BookId, fileId: FileId, version: String?): Boolean = false

    override suspend fun map(bookId: BookId, fileId: FileId): ReadAlongMap? = null

    override suspend fun remove(bookId: BookId, format: DownloadFormat?) = Unit
}

private object NoOpIosDownloadRemovals : DownloadRemovals {
    override suspend fun delete(bookId: BookId, formats: Set<DownloadFormat>): DeleteResult = DeleteResult.Deleted

    override suspend fun undoDelete(bookId: BookId) = Unit

    override suspend fun deleteAll() = Unit
}

private object NoOpIosDownloadUpdates : DownloadUpdates {
    override suspend fun check(force: Boolean) = Unit

    override suspend fun checkBook(bookId: BookId) = Unit

    override suspend fun update(bookId: BookId): AskRefusal? = AskRefusal.NotAllowed

    override suspend fun updateAll(): AskRefusal? = AskRefusal.NotAllowed
}
