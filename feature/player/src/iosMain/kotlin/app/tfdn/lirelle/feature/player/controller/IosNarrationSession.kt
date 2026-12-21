package app.tfdn.lirelle.feature.player.controller

import app.tfdn.lirelle.core.audio.narration.HeardSentence
import app.tfdn.lirelle.core.audio.narration.NarrationCursor
import app.tfdn.lirelle.core.audio.narration.ReadAlongMap
import app.tfdn.lirelle.core.audio.narration.SkippedNotice
import app.tfdn.lirelle.core.audio.narration.toManifest
import app.tfdn.lirelle.core.audio.settings.toValidSpeed
import app.tfdn.lirelle.core.audio.timer.ResumeRewind
import app.tfdn.lirelle.core.audio.timer.SleepChoice
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.library.model.BookDetail
import app.tfdn.lirelle.core.library.model.BookFileKind
import app.tfdn.lirelle.core.library.model.NarrationPlace
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.core.network.usesKeptCopy
import app.tfdn.lirelle.core.reader.sync.LocalNarration
import app.tfdn.lirelle.feature.player.service.BookSource
import app.tfdn.lirelle.feature.player.service.NarrationStart
import app.tfdn.lirelle.feature.player.service.sectionEndNear
import app.tfdn.lirelle.feature.player.service.sentenceAtMarker
import app.tfdn.lirelle.feature.player.service.sentenceStartAt
import app.tfdn.lirelle.feature.player.service.timeOf
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Sections skipped together smaller than this are a title page or the like: not worth telling the reader. */
internal const val SkippedNoticeBytes: Long = 6 * 1024L

private data class DatedNarrationPlace(val place: NarrationPlace, val at: Instant?)

/**
 * Loads the Read-Along narration of [fileId] in [bookId] for iOS playback, matching Android's `NarrationLoader`:
 * - Uses the offline kept map when downloaded whole, falling back to `ReadAlongMapStore` otherwise.
 * - Falls back to `kept.detail(bookId)` when offline.
 * - Resolves start time from [start] (`AtSentence`, `AtMarker`, or `Resume` using the newer of device vs server).
 * - Resolves speed from narration speed -> book audiobook speed -> `1f`.
 */
internal suspend fun prepareNarration(
    sources: IosPlayerSources,
    stores: IosPlayerStores,
    bookId: BookId,
    fileId: FileId,
    start: NarrationStart,
): PreparedBook? = coroutineScope {
    val serverAsked = if (start !is NarrationStart.AtSentence) {
        async {
            val position = (sources.reader.position(fileId) as? ApiResult.Success)?.value
            position?.narration?.let { DatedNarrationPlace(it, position.narrationUpdatedAt) }
        }
    } else {
        null
    }
    val (page, map) = loadNarrationPageAndMap(sources, stores, bookId, fileId)
        ?: return@coroutineScope null.also { coroutineContext.cancelChildren() }
    val manifest = map.toManifest(
        page.title,
        page.authors.map { it.name },
        page.narrators,
        hasCover = page.coverUrl != null,
    )
    if (manifest.assets.isEmpty()) {
        coroutineContext.cancelChildren()
        return@coroutineScope null
    }
    val coverUrl = sources.kept.coverFile(bookId)?.toString() ?: page.coverUrl
    val playlist = IosAudioPlaylist(
        bookId = bookId,
        manifest = manifest,
        detail = page,
        coverUrl = coverUrl,
        artworkUrl = coverUrl,
        source = BookSource.Narration(fileId, map),
    )
    val startMs = resolveNarrationStart(start, map) {
        newerNarrationPlace(stores.narration.narrations.get(fileId), serverAsked?.await())?.let { map.timeOf(it) }
    }
    val speed = (stores.settings.narrationSpeedOf(bookId) ?: stores.settings.speedOf(bookId) ?: 1f).toValidSpeed()
    val assetPos = playlist.assetPositionOf(startMs) ?: return@coroutineScope null
    PreparedBook(playlist, startMs, assetPos, speed)
}

private suspend fun loadNarrationPageAndMap(
    sources: IosPlayerSources,
    stores: IosPlayerStores,
    bookId: BookId,
    fileId: FileId,
): Pair<BookDetail, ReadAlongMap>? {
    val detailResult = sources.library.book(bookId)
    val page = (detailResult as? ApiResult.Success)?.value
        ?: if (detailResult is ApiResult.Failure && detailResult.error.usesKeptCopy) {
            sources.kept.detail(bookId)
        } else {
            null
        }
    val file = page?.files?.firstOrNull { it.id == fileId && it.kind == BookFileKind.ReadAlongEpub } ?: return null
    val map = sources.kept.map(bookId, fileId) ?: stores.narration.maps.map(bookId, fileId, file.contentVersion)
        ?: return null
    return page to map
}

internal fun targetForLoadedNarration(playlist: IosAudioPlaylist, start: NarrationStart): Long? {
    val map = playlist.narration?.map ?: return null
    return when (start) {
        is NarrationStart.AtSentence -> map.timeOf(start)
        is NarrationStart.AtMarker -> map.sentenceAtMarker(start.cfi)?.startMs
        NarrationStart.Resume -> null
    }
}

internal fun restartTimeFor(playlist: IosAudioPlaylist): Long =
    playlist.narration?.map?.let { map -> (map.sentenceAt(0) ?: map.nextSentence(0))?.startMs ?: 0L } ?: 0L

@Suppress("LongParameterList")
internal fun resolveResumeTarget(
    playlist: IosAudioPlaylist,
    sleepResume: Long?,
    lastSleepChoice: SleepChoice?,
    pausedAtMs: Long?,
    nowBookTimeMs: Long,
    nowMonotonicMs: Long,
    rewindOnResume: Boolean,
): Long? {
    val map = playlist.narration?.map
    if (map != null) {
        val target = when {
            sleepResume != null && lastSleepChoice == SleepChoice.EndOfChapter -> map.sectionEndNear(nowBookTimeMs)
            else -> (sleepResume ?: nowBookTimeMs.takeIf { pausedAtMs != null })?.let(map::sentenceStartAt)
        }
        return target?.takeIf { it != nowBookTimeMs }
    }
    return when {
        sleepResume != null -> sleepResume
        pausedAtMs != null && rewindOnResume -> {
            val pausedFor = (nowMonotonicMs - pausedAtMs).coerceAtLeast(0L)
            ResumeRewind.resumeAt(nowBookTimeMs, pausedFor, enabled = true).takeIf { it != nowBookTimeMs }
        }
        else -> null
    }
}

/** Flushes either a narration place or an audiobook playback state to the appropriate position writer. */
internal suspend fun flushSessionPosition(stores: IosPlayerStores, playlist: IosAudioPlaylist, bookTimeMs: Long) {
    val narration = playlist.narration
    if (narration != null) {
        val place = narration.map.placeAt(bookTimeMs) ?: return
        val local = LocalNarration(narration.fileId, place, narration.map.percentAt(bookTimeMs), stores.clock.now())
        stores.narration.positionWriter.flushNow(local)
    } else {
        val local = playlist.localPlayback(bookTimeMs, stores.clock.now()) ?: return
        stores.positionWriter.flushNow(local)
    }
}

/** Ticks either a narration place or an audiobook playback state on periodic playback updates. */
internal suspend fun tickSessionPosition(stores: IosPlayerStores, playlist: IosAudioPlaylist, bookTimeMs: Long) {
    val narration = playlist.narration
    if (narration != null) {
        val tickedAt = stores.narration.positionWriter.now()
        val place = narration.map.placeAt(bookTimeMs) ?: return
        val local = LocalNarration(narration.fileId, place, narration.map.percentAt(bookTimeMs), stores.clock.now())
        stores.narration.positionWriter.onTick(local, tickedAt)
    } else {
        val tickedAt = stores.positionWriter.now()
        val local = playlist.localPlayback(bookTimeMs, stores.clock.now()) ?: return
        stores.positionWriter.onTick(local, tickedAt)
    }
}

/**
 * Polls the active narration position every [period] (100 ms) while playing to publish [HeardSentence] updates
 * and [SkippedNotice] announcements to [NarrationCursor], matching Android's `NarrationTicker`.
 */
internal class IosNarrationTicker(
    private val cursor: NarrationCursor,
    private val scope: CoroutineScope,
    private val readBookTimeMs: () -> Long?,
    private val isPlaying: () -> Boolean,
    private val period: Duration = 100.milliseconds,
) {
    private data class Followed(val bookId: BookId, val fileId: FileId, val map: ReadAlongMap)

    private var followed: Followed? = null
    private var ticker: Job? = null
    private var told: HeardSentence? = null
    private var section: Int? = null

    fun follow(playlist: IosAudioPlaylist?) {
        ticker?.cancel()
        ticker = null
        section = null
        if (playlist != null && cursor.finished.value != null) cursor.finish(null)
        val narration = playlist?.narration
        if (playlist == null || narration == null) {
            followed = null
            if (told != null) cursor.publish(null)
            told = null
            return
        }
        followed = Followed(playlist.bookId, narration.fileId, narration.map)
        onPlayingChanged(isPlaying())
    }

    fun onPlayingChanged(playing: Boolean) {
        ticker?.cancel()
        ticker = null
        if (followed == null) return
        if (!playing) {
            tick()
            return
        }
        ticker = scope.launch {
            while (isActive) {
                tick()
                delay(period)
            }
        }
    }

    fun onSeek() {
        section = null
        tick()
    }

    fun onEnded(bookId: BookId) {
        ticker?.cancel()
        ticker = null
        tick()
        cursor.finish(bookId)
    }

    fun stop() {
        ticker?.cancel()
        ticker = null
        followed = null
        section = null
        if (told != null) cursor.publish(null)
        told = null
    }

    fun tick() {
        val current = followed ?: return
        val time = readBookTimeMs() ?: return
        val sentence = current.map.sentenceAt(time) ?: current.map.nextSentence(time) ?: return
        val heard = HeardSentence(
            bookId = current.bookId,
            fileId = current.fileId,
            sectionIndex = sentence.sectionIndex,
            fragment = sentence.fragment,
            textHref = sentence.textHref,
            playing = isPlaying(),
        )
        if (heard != told) {
            told = heard
            cursor.publish(heard)
        }
        val previous = section
        section = sentence.sectionIndex
        if (previous != null && sentence.sectionIndex > previous) {
            val skipped = current.map.skippedBetween(previous, sentence.sectionIndex)
            if (skipped.sumOf { it.sizeBytes ?: 0 } >= SkippedNoticeBytes) {
                cursor.announce(SkippedNotice(current.bookId, skipped.first().index, title = null))
            }
        }
    }
}

private suspend fun resolveNarrationStart(
    start: NarrationStart,
    map: ReadAlongMap,
    resumed: suspend () -> Long?,
): Long = when (start) {
    is NarrationStart.AtSentence -> map.timeOf(start)
    is NarrationStart.AtMarker -> map.sentenceAtMarker(start.cfi)?.startMs ?: resumed()
    NarrationStart.Resume -> resumed()
} ?: 0L

private fun newerNarrationPlace(device: LocalNarration?, server: DatedNarrationPlace?): NarrationPlace? {
    val serverAt = server?.at
    val deviceWins = device != null && (serverAt == null || device.at >= serverAt)
    return if (deviceWins) device?.place else server?.place
}

private fun ReadAlongMap.timeOf(place: NarrationPlace): Long {
    val fragment = place.fragment.substringAfter('#', missingDelimiterValue = "")
    return sentenceOf(place.sectionIndex, fragment)?.startMs ?: timeOfClock(place.seconds)
}
