package app.tfdn.lirelle.source.audiobookshelf.listening

import app.tfdn.lirelle.core.library.model.PlaybackState
import app.tfdn.lirelle.core.library.model.PlaybackWrite
import app.tfdn.lirelle.core.library.model.PlaybackWriteResult
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiErrorException
import app.tfdn.lirelle.source.audiobookshelf.library.AbsProgress
import app.tfdn.lirelle.source.audiobookshelf.library.AbsRemote
import app.tfdn.lirelle.source.audiobookshelf.library.dto.AbsMediaProgressDto
import app.tfdn.lirelle.source.audiobookshelf.listening.dto.AbsProgressWriteDto
import app.tfdn.lirelle.source.audiobookshelf.network.answer
import kotlin.time.Instant

/** What the server answers for a record the account does not have yet. */
private const val NotThere = 404

private const val Percent = 100.0

/**
 * How close to the end a place is marked finished by the server: Audiobookshelf's default for a library (10 s left).
 * A place this close is read back for the mark; any other clears it.
 */
private const val FinishedWithinMs = 10_000L

/** This record's version: when it was last written, as text, which the app compares for equality only. */
internal val AbsMediaProgressDto.stateVersion: String get() = lastUpdate?.toString().orEmpty()

/** The listening state this record holds, placed on [timeline]. */
internal fun AbsMediaProgressDto.playbackState(timeline: AbsTimeline): PlaybackState {
    val bookMs = (currentTime ?: 0.0).millis()
    val (track, offset) = timeline.placeOf(bookMs)
    return PlaybackState(
        assetId = track.ino,
        positionMs = offset,
        // From the place and the book's length: the stored `progress` is only computed by a play session's sync.
        percentage = (bookMs * Percent / timeline.totalMs.coerceAtLeast(1)).coerceIn(0.0, Percent),
        completed = isFinished,
        capturedAt = lastUpdate?.let(Instant::fromEpochMilliseconds),
        version = stateVersion,
        contentVersion = null,
    )
}

/**
 * This record once [sent] was written over it, as the server keeps it: the audio's place, length, progress and the
 * date sent, and no finished mark (a place short of the book's last seconds clears it).
 */
private fun AbsMediaProgressDto.with(sent: AbsProgressWriteDto) = copy(
    currentTime = sent.currentTime,
    duration = sent.duration,
    progress = sent.progress,
    lastUpdate = sent.lastUpdate,
    isFinished = false,
    finishedAt = null,
)

/** The account's record of the item [itemId]; null when it has none (404). */
internal suspend fun AbsRemote.progressOrNull(itemId: String): AbsMediaProgressDto? {
    val answer = api.progress(itemId)
    if (answer.code() == NotThere) return null.also { answer.errorBody()?.close() }
    return answer.answer()
}

/**
 * The account's place in a book, shared with Audiobookshelf's apps: its progress record, read and written with the
 * book's [manifests], and the profile's [progress] following each write.
 */
internal class AbsPlaybackStates(private val progress: AbsProgress, private val manifests: AbsManifests) {

    /**
     * The state the record of [itemId] holds; null when there is none. It is placed on the item being read when a
     * reading of it is on its way (the player asks the manifest and the state at once, and the files may have
     * changed since the kept manifest), else on the kept manifest.
     */
    suspend fun state(remote: AbsRemote, itemId: String): PlaybackState? {
        val record = remote.progressOrNull(itemId) ?: return null
        val manifest = manifests.current(remote, itemId) ?: throw ApiErrorException(ApiError.NotFound)
        return record.playbackState(manifest.timeline)
    }

    /**
     * Writes [write] when the record still has the version it is made over. Audiobookshelf compares nothing on a
     * write (the last one wins, and moves the date back), so the record is read first: written since, the write is
     * overtaken, and the outbox reads the record and decides (its own write, one within 5 s, or the other app's place
     * to offer). A few milliseconds stand between the reading and the writing: accepted. The server applies no
     * operation id; a write sent again is the same values. Only the audio's fields are sent: no finished mark (a place
     * short of the end clears it on the server, one within its last seconds sets it), and the ebook's place in the
     * same record is left alone.
     *
     * The write answers no record. Over a record that stood, the server keeps the date sent: the new version is that
     * date, known without reading the record again, so that another app writing just after cannot pass for this
     * write. The record is read again only when the write created it (dated by the server), or put the place within
     * the book's last seconds, where the server may mark it finished.
     */
    suspend fun save(remote: AbsRemote, itemId: String, write: PlaybackWrite): PlaybackWriteResult {
        val manifest = manifestOf(remote, itemId, write.contentVersion) ?: return PlaybackWriteResult.ContentChanged
        val bookMs = manifest.timeline.bookTimeOf(write.assetId, write.positionMs)
            ?: return PlaybackWriteResult.ContentChanged
        val standing = remote.progressOrNull(itemId)
        if (standing?.stateVersion != write.baseVersion) return PlaybackWriteResult.Overtaken
        val totalMs = manifest.timeline.totalMs.coerceAtLeast(1)
        val sent = AbsProgressWriteDto(
            currentTime = bookMs.seconds(),
            duration = totalMs.seconds(),
            progress = (bookMs.toDouble() / totalMs).coerceIn(0.0, 1.0),
            lastUpdate = write.capturedAt.toEpochMilliseconds(),
        )
        remote.api.saveProgress(itemId, sent)
        val nearEnd = totalMs - bookMs <= FinishedWithinMs
        val written = if (standing == null || nearEnd) {
            // Taken, and gone before it could be read: neither saved nor overtaken, as an answer lost on the way.
            remote.progressOrNull(itemId) ?: throw ApiErrorException(ApiError.Unexpected)
        } else {
            standing.with(sent)
        }
        progress.remember(written)
        return PlaybackWriteResult.Saved(written.playbackState(manifest.timeline))
    }

    /**
     * The manifest of [contentVersion]: the kept one, or the item read again (the kept one may be older than the
     * player's); null when the book's files are no longer those, and not found for an item without audio any more.
     */
    private suspend fun manifestOf(remote: AbsRemote, itemId: String, contentVersion: String): AbsManifest? {
        manifests.kept(itemId)?.takeIf { it.audio.contentVersion == contentVersion }?.let { return it }
        val fresh = manifests.read(remote, itemId) ?: throw ApiErrorException(ApiError.NotFound)
        return fresh.takeIf { it.audio.contentVersion == contentVersion }
    }
}
