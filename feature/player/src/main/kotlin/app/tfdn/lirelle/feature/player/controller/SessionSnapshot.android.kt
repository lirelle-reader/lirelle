package app.tfdn.lirelle.feature.player.controller

import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import app.tfdn.lirelle.feature.player.service.PlayerSessionContract
import app.tfdn.lirelle.feature.player.service.PlayerSessionExtras
import app.tfdn.lirelle.feature.player.service.chapterStartMs

/** Whether play was asked and playback has not reached the end: the button shows pause. */
val Player.playsOrWill: Boolean get() = playWhenReady && playbackState != Player.STATE_ENDED

/**
 * The chapters of a player's timeline, read again only when the timeline is another: a book's hundreds of
 * chapters are not made again at each look at the place.
 */
class ChapterCache {
    private var timeline: Timeline? = null
    private var chapters: List<SessionChapter> = emptyList()

    fun of(player: Player): List<SessionChapter> {
        val now = player.currentTimeline
        if (now !== timeline) {
            timeline = now
            chapters = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaMetadata.chapter() }
        }
        return chapters
    }
}

/**
 * What a player of the session (a MediaController) shows, read from its timeline and its items'
 * metadata, so that it holds however the player got there: a book loaded through playback
 * resumption announces no item transition. The chapters come from [chapters], kept as long as the
 * timeline is the same.
 */
fun Player.snapshot(extras: PlayerSessionExtras, chapters: ChapterCache = ChapterCache()): SessionSnapshot =
    SessionSnapshot(
        extras = extras,
        chapters = chapters.of(this),
        chapterIndex = currentMediaItemIndex,
        positionMs = currentPosition,
        playWhenReady = playWhenReady,
        buffering = playbackState == Player.STATE_BUFFERING,
        ended = playbackState == Player.STATE_ENDED,
        speed = playbackParameters.speed,
        error = playerError != null,
    )

private fun MediaMetadata.chapter(): SessionChapter {
    val end = extras?.takeIf { it.containsKey(PlayerSessionContract.EXTRA_CHAPTER_END_MS) }
        ?.getLong(PlayerSessionContract.EXTRA_CHAPTER_END_MS)
    val section = extras?.takeIf { it.containsKey(PlayerSessionContract.EXTRA_CHAPTER_SECTION_INDEX) }
        ?.getInt(PlayerSessionContract.EXTRA_CHAPTER_SECTION_INDEX)
    val id = extras?.getString(PlayerSessionContract.EXTRA_CHAPTER_ID)
    return SessionChapter(subtitle?.toString().orEmpty(), PlayerSessionContract.chapterStartMs(this), end, section, id)
}
