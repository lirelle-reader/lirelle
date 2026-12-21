package app.tfdn.lirelle.feature.player.controller

import app.tfdn.lirelle.core.audio.narration.trackOf
import app.tfdn.lirelle.core.audio.position.LocalPlayback
import app.tfdn.lirelle.core.audio.position.WrittenPlace
import app.tfdn.lirelle.core.audio.timeline.BookTimeline
import app.tfdn.lirelle.core.audio.timeline.chaptersAreParts
import app.tfdn.lirelle.core.audio.timeline.displayChapterTitles
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.ids.SeriesId
import app.tfdn.lirelle.core.library.model.AudioAsset
import app.tfdn.lirelle.core.library.model.AudioManifest
import app.tfdn.lirelle.core.library.model.BookDetail
import app.tfdn.lirelle.core.library.model.PlaybackState
import app.tfdn.lirelle.feature.player.service.BookSource
import app.tfdn.lirelle.feature.player.service.SessionBook
import app.tfdn.lirelle.feature.player.service.narrationFileId
import kotlin.time.Instant
import platform.Foundation.NSLocale
import platform.Foundation.autoupdatingCurrentLocale
import platform.Foundation.languageCode

/** A place inside a book's ordered audio assets: [assetIndex] into [IosAudioPlaylist.assets] and [positionMs]. */
internal data class IosAssetPosition(val assetIndex: Int, val positionMs: Long)

/** Resolved start position on the book timeline and optional server version to record as known. */
internal data class ResolvedStart(val bookTimeMs: Long, val newKnownVersion: String? = null)

/** Inputs for resolving whether to resume from the device's kept position or the server's position. */
internal data class StartResolutionInput(
    val fromStart: Boolean,
    val kept: LocalPlayback?,
    val server: PlaybackState?,
    val knownVersion: String?,
    val waiting: Boolean,
    val standing: Boolean,
    val writtenPlaces: List<WrittenPlace>,
    val lastWritten: Instant?,
)

/**
 * Pure-Kotlin representation of an audiobook's ordered assets, timeline, and chapters for iOS playback.
 */
internal class IosAudioPlaylist(
    val bookId: BookId,
    val manifest: AudioManifest,
    val detail: BookDetail?,
    val coverUrl: String?,
    val artworkUrl: String?,
    val source: BookSource = BookSource.Audiobook,
    partLabel: (Int) -> String = ::defaultPartLabel,
) {
    val narration: BookSource.Narration? get() = source as? BookSource.Narration
    val narrationFileId: FileId? get() = source.narrationFileId
    val timeline: BookTimeline = BookTimeline(manifest)
    val assets: List<AudioAsset> = manifest.assets.sortedBy { it.sequence }
    val seriesId: SeriesId? = if (source is BookSource.Narration) null else detail?.series?.id
    val inParts: Boolean = source !is BookSource.Narration && chaptersAreParts(manifest)
    val chapters: List<SessionChapter> = buildSessionChapters(manifest, timeline, source, partLabel)

    val sessionBook: SessionBook = SessionBook(
        id = bookId,
        title = manifest.title,
        authors = manifest.authors.ifEmpty { detail?.authors?.map { it.name }.orEmpty() },
        narrators = manifest.narrators.ifEmpty { detail?.narrators.orEmpty() },
        coverUrl = coverUrl,
        totalMs = timeline.totalMs,
        durationsKnown = timeline.durationsKnown,
        artworkUrl = artworkUrl,
        inParts = inParts,
    )

    fun clampBookTime(bookTimeMs: Long): Long =
        if (timeline.durationsKnown) bookTimeMs.coerceIn(0L, timeline.totalMs) else bookTimeMs.coerceAtLeast(0L)

    fun assetPositionOf(bookTimeMs: Long): IosAssetPosition? {
        val (asset, offsetMs) = timeline.assetPositionOf(bookTimeMs) ?: return null
        val index = assets.indexOfFirst { it.assetId == asset.assetId }
        return if (index >= 0) IosAssetPosition(index, offsetMs) else null
    }

    fun bookTimeOf(assetIndex: Int, positionMs: Long): Long? {
        val asset = assets.getOrNull(assetIndex) ?: return null
        return timeline.bookTimeOf(asset.assetId, positionMs)
    }

    fun chapterIndexAt(bookTimeMs: Long): Int =
        timeline.chapterAt(bookTimeMs).coerceIn(0, (chapters.size - 1).coerceAtLeast(0))

    fun chapterElapsedMs(chapterIndex: Int, bookTimeMs: Long): Long {
        val chapter = chapters.getOrNull(chapterIndex) ?: return bookTimeMs.coerceAtLeast(0L)
        val elapsed = (bookTimeMs - chapter.startMs).coerceAtLeast(0L)
        return chapter.durationMs?.let { elapsed.coerceAtMost(it) } ?: elapsed
    }

    fun chapterEndOrNever(chapterIndex: Int): Long =
        chapters.getOrNull(chapterIndex)?.endMs ?: Long.MAX_VALUE

    fun previousChapterTarget(bookTimeMs: Long): Long = timeline.previousChapterTarget(bookTimeMs)

    fun nextChapterTarget(bookTimeMs: Long): Long? = timeline.nextChapterTarget(bookTimeMs)

    fun localPlayback(bookTimeMs: Long, at: Instant): LocalPlayback? {
        val clamped = clampBookTime(bookTimeMs)
        val (asset, offsetMs) = timeline.assetPositionOf(clamped) ?: return null
        return LocalPlayback(
            bookId = bookId,
            assetId = asset.assetId,
            positionMs = offsetMs,
            bookTimeMs = clamped,
            at = at,
            contentVersion = manifest.contentVersion,
        )
    }

    /** Resolves where playback should begin, matching Android's `BookLoader.startOf` rules. */
    fun resolveStart(input: StartResolutionInput): ResolvedStart {
        if (input.fromStart) return ResolvedStart(0L)
        val server = input.server
        val kept = input.kept
        val serverTime = server?.let { timeline.bookTimeOf(it.assetId, it.positionMs) }
        val keptWins = kept != null && (server == null || keepsOwnPosition(kept, server, input))
        return when {
            server != null && serverTime != null && !keptWins -> ResolvedStart(serverTime, server.version)
            kept != null -> ResolvedStart(clampBookTime(kept.bookTimeMs))
            else -> ResolvedStart(0L)
        }
    }
}

internal fun IosAudioPlaylist.assetUrl(sources: IosPlayerSources, assetId: String): String? = when (source) {
    BookSource.Audiobook -> sources.audio.assetUrl(bookId, assetId)
    is BookSource.Narration -> source.map.trackOf(assetId)?.let {
        sources.readAlong.trackUrl(bookId, source.fileId, it.href)
    }
}

internal fun IosAudioPlaylist.clipRange(assetId: String): Pair<Long, Long>? = when (source) {
    BookSource.Audiobook -> null
    is BookSource.Narration -> source.map.trackOf(assetId)?.let { it.clipStartMs to it.clipEndMs }
}

private fun keepsOwnPosition(kept: LocalPlayback, server: PlaybackState, input: StartResolutionInput): Boolean {
    if (input.standing) return true
    val chosen = server.version == input.knownVersion && !input.waiting && !isOwnServerState(server, input)
    return !chosen && (server.capturedAt?.let { kept.at > it } ?: true)
}

private fun isOwnServerState(server: PlaybackState, input: StartResolutionInput): Boolean {
    if (WrittenPlace(server.assetId, server.positionMs) in input.writtenPlaces) return true
    val written = input.lastWritten ?: return false
    return server.capturedAt?.let { it <= written } == true
}

private fun buildSessionChapters(
    manifest: AudioManifest,
    timeline: BookTimeline,
    source: BookSource,
    partLabel: (Int) -> String,
): List<SessionChapter> {
    val sorted = manifest.chapters.sortedBy { it.startMs }
    if (sorted.isEmpty()) {
        return listOf(
            SessionChapter(
                title = manifest.title,
                startMs = 0L,
                endMs = timeline.totalMs.takeIf { timeline.durationsKnown },
            ),
        )
    }
    val narrated = source is BookSource.Narration
    val titles = if (narrated) sorted.map { it.title } else displayChapterTitles(manifest, partLabel)
    return sorted.mapIndexed { index, chapter ->
        SessionChapter(
            title = titles[index],
            startMs = chapter.startMs,
            endMs = chapter.endMs.coerceAtLeast(chapter.startMs),
            sectionIndex = if (narrated) chapter.id?.toIntOrNull() else null,
            chapterId = chapter.id,
        )
    }
}

private fun defaultPartLabel(number: Int): String =
    if (NSLocale.autoupdatingCurrentLocale.languageCode.equals("fr", ignoreCase = true)) {
        "Partie $number"
    } else {
        "Part $number"
    }
