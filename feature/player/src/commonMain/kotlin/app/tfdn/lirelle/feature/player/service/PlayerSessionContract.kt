package app.tfdn.lirelle.feature.player.service

import app.tfdn.lirelle.core.audio.timer.SleepChoice
import app.tfdn.lirelle.core.audio.timer.SleepState
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.library.model.NextVolume

/**
 * What the playback service and its controllers (the player screen, the mini-player) say to each other,
 * beyond the platform player's own state.
 */
object PlayerSessionContract {
    private const val Prefix = "app.tfdn.lirelle.player."

    const val ACTION_BACK = "${Prefix}BACK"
    const val ACTION_FORWARD = "${Prefix}FORWARD"

    /** In the first seconds of a chapter, the previous one; later, the start of the current one. */
    const val ACTION_PREVIOUS_CHAPTER = "${Prefix}PREVIOUS_CHAPTER"
    const val ACTION_NEXT_CHAPTER = "${Prefix}NEXT_CHAPTER"

    /** [ARG_SPEED]: kept for the book, and for the next new one. */
    const val ACTION_SET_SPEED = "${Prefix}SET_SPEED"

    /**
     * The speed after the current one among the speed sheet's shortcuts, the first after the last: the car's
     * speed button, which has one tap to give. Kept for the book as [ACTION_SET_SPEED] is.
     */
    const val ACTION_NEXT_SPEED = "${Prefix}NEXT_SPEED"

    /** [ARG_SLEEP_MINUTES]: 0 is the end of the chapter. */
    const val ACTION_SLEEP_START = "${Prefix}SLEEP_START"
    const val ACTION_SLEEP_EXTEND = "${Prefix}SLEEP_EXTEND"
    const val ACTION_SLEEP_CANCEL = "${Prefix}SLEEP_CANCEL"

    /** [ARG_BOOK_ID], [ARG_FROM_START] (default false), [ARG_PLAY] (default true). */
    const val ACTION_LOAD_BOOK = "${Prefix}LOAD_BOOK"

    /** [ARG_BOOK_TIME_MS]: a place on the whole book's timeline ("Go there", "Go back"). */
    const val ACTION_SEEK_BOOK_TIME = "${Prefix}SEEK_BOOK_TIME"

    /** Loads the next volume of a finished book and plays it. */
    const val ACTION_LISTEN_TO_NEXT = "${Prefix}LISTEN_TO_NEXT"

    /** Stops and forgets the book: the end panel was closed. */
    const val ACTION_CLOSE_BOOK = "${Prefix}CLOSE_BOOK"

    /**
     * The narration of a read-along file: [ARG_BOOK_ID], [ARG_FILE_ID], [ARG_PLAY] (default true); in the
     * section [ARG_SECTION_INDEX] when given, at its sentence [ARG_FRAGMENT] (its element id) or, without one,
     * at its first sentence; where it was left without a section.
     */
    const val ACTION_LOAD_NARRATION = "${Prefix}LOAD_NARRATION"

    /** In the first seconds of a sentence, the previous one; later, the start of the current one. */
    const val ACTION_PREVIOUS_SENTENCE = "${Prefix}PREVIOUS_SENTENCE"
    const val ACTION_NEXT_SENTENCE = "${Prefix}NEXT_SENTENCE"

    const val ACTION_CAST_START_DISCOVERY = "${Prefix}CAST_START_DISCOVERY"
    const val ACTION_CAST_STOP_DISCOVERY = "${Prefix}CAST_STOP_DISCOVERY"
    const val ACTION_CAST_CONNECT = "${Prefix}CAST_CONNECT"
    const val ACTION_CAST_DISCONNECT = "${Prefix}CAST_DISCONNECT"
    const val ACTION_CAST_SET_VOLUME = "${Prefix}CAST_SET_VOLUME"

    const val ARG_SPEED = "speed"
    const val ARG_SLEEP_MINUTES = "sleepMinutes"
    const val ARG_BOOK_ID = "bookId"
    const val ARG_FROM_START = "fromStart"
    const val ARG_PLAY = "play"
    const val ARG_BOOK_TIME_MS = "bookTimeMs"
    const val ARG_FILE_ID = "fileId"
    const val ARG_SECTION_INDEX = "sectionIndex"
    const val ARG_FRAGMENT = "fragment"
    const val ARG_CAST_DEVICE_ID = "castDeviceId"
    const val ARG_CAST_VOLUME = "castVolume"
    const val ARG_CAST_MUTED = "castMuted"

    /** Session extras. A missing key is "none" (no book, no sleep timer, not finished…). Book ids by their text. */
    const val EXTRA_BOOK_ID = "bookId"
    const val EXTRA_TITLE = "title"
    const val EXTRA_AUTHORS = "authors"
    const val EXTRA_NARRATORS = "narrators"
    const val EXTRA_COVER_URL = "coverUrl"
    const val EXTRA_ARTWORK_URL = "artworkUrl"
    const val EXTRA_TOTAL_MS = "totalMs"

    /** False when a file's duration is unknown: the book's percentage and time left mean nothing then. */
    const val EXTRA_DURATIONS_KNOWN = "durationsKnown"

    /** The book is in parts, not in chapters: none of its chapters has a title of its own. */
    const val EXTRA_IN_PARTS = "inParts"
    const val EXTRA_LOADING = "loading"
    const val EXTRA_LOAD_FAILED = "loadFailed"

    /** Paused for lack of network; playback resumes by itself when it is back. */
    const val EXTRA_OFFLINE = "offline"

    /** Paused because the server cannot be reached although there is a network; play tries again. */
    const val EXTRA_UNREACHABLE = "unreachable"

    /** 0 for the end of the chapter. */
    const val EXTRA_SLEEP_MINUTES = "sleepMinutes"

    /** Missing for the end of the chapter. */
    const val EXTRA_SLEEP_REMAINING_MS = "sleepRemainingMs"
    const val EXTRA_SLEEP_FADING = "sleepFading"
    const val EXTRA_FINISHED = "finished"
    const val EXTRA_NEXT_BOOK_ID = "nextBookId"
    const val EXTRA_NEXT_TITLE = "nextTitle"
    const val EXTRA_NEXT_SERIES_INDEX = "nextSeriesIndex"
    const val EXTRA_NEXT_SERIES_UNIT = "nextSeriesUnit"
    const val EXTRA_NEXT_VOLUME_INDEX = "nextVolumeIndex"

    /** The read-along file whose narration plays, by its id's text; missing for an audiobook. */
    const val EXTRA_NARRATION_FILE_ID = "narrationFileId"

    /** The narration was listened to its end. */
    const val EXTRA_NARRATION_FINISHED = "narrationFinished"

    /** In the intent of a narration's session activity: the book whose reader to open (its id's text). */
    const val EXTRA_OPEN_READER_BOOK_ID = "app.tfdn.lirelle.OPEN_READER_BOOK_ID"

    /**
     * Beside [EXTRA_OPEN_READER_BOOK_ID]: the profile the book is a book of (a String). The same id is another
     * book for another account: the reader is opened only while that profile is the open one.
     */
    const val EXTRA_OPEN_READER_PROFILE_ID = "app.tfdn.lirelle.OPEN_READER_PROFILE_ID"

    /** In a chapter item's metadata extras: its bounds on the whole book's timeline. */
    const val EXTRA_CHAPTER_START_MS = "chapterStartMs"
    const val EXTRA_CHAPTER_END_MS = "chapterEndMs"

    /** In a chapter item's metadata extras: the manifest chapter's id (a String), when there is one. */
    const val EXTRA_CHAPTER_ID = "chapterId"

    /** In a narration's chapter item's metadata extras: its section's place in the book's reading order. */
    const val EXTRA_CHAPTER_SECTION_INDEX = "chapterSectionIndex"

    /** Every custom command the session accepts. */
    val actions: List<String> = listOf(
        ACTION_BACK, ACTION_FORWARD, ACTION_PREVIOUS_CHAPTER, ACTION_NEXT_CHAPTER, ACTION_SET_SPEED,
        ACTION_SLEEP_START, ACTION_SLEEP_EXTEND, ACTION_SLEEP_CANCEL, ACTION_LOAD_BOOK, ACTION_SEEK_BOOK_TIME,
        ACTION_LISTEN_TO_NEXT, ACTION_CLOSE_BOOK, ACTION_LOAD_NARRATION, ACTION_PREVIOUS_SENTENCE,
        ACTION_NEXT_SENTENCE, ACTION_NEXT_SPEED, ACTION_CAST_START_DISCOVERY, ACTION_CAST_STOP_DISCOVERY,
        ACTION_CAST_CONNECT, ACTION_CAST_DISCONNECT, ACTION_CAST_SET_VOLUME,
    )

    internal const val ResumePrefix = "resume/"

    /** Before the id of a book the car starts: no id of the car's own lists, nor of the player's items. */
    internal const val StartPrefix = "start/"

    /** The book of a start item; null for another item. */
    fun startedBookId(mediaId: String): BookId? =
        mediaId.takeIf { it.startsWith(StartPrefix) }?.removePrefix(StartPrefix)?.takeIf { it.isNotEmpty() }
            ?.let(::BookId)

    /** The book of a resume item; null for another item. */
    fun resumedBookId(mediaId: String): BookId? =
        mediaId.takeIf { it.startsWith(ResumePrefix) }?.removePrefix(ResumePrefix)?.takeIf { it.isNotEmpty() }
            ?.let(::BookId)
}

/** A custom command of the session, as sent by a controller and handled by the service. */
sealed class PlayerCommand(val action: String) {
    data object Back : PlayerCommand(PlayerSessionContract.ACTION_BACK)

    data object Forward : PlayerCommand(PlayerSessionContract.ACTION_FORWARD)

    data object PreviousChapter : PlayerCommand(PlayerSessionContract.ACTION_PREVIOUS_CHAPTER)

    data object NextChapter : PlayerCommand(PlayerSessionContract.ACTION_NEXT_CHAPTER)

    data class SetSpeed(val speed: Float) : PlayerCommand(PlayerSessionContract.ACTION_SET_SPEED)

    data object NextSpeed : PlayerCommand(PlayerSessionContract.ACTION_NEXT_SPEED)

    data class StartSleep(val choice: SleepChoice) : PlayerCommand(PlayerSessionContract.ACTION_SLEEP_START)

    data object ExtendSleep : PlayerCommand(PlayerSessionContract.ACTION_SLEEP_EXTEND)

    data object CancelSleep : PlayerCommand(PlayerSessionContract.ACTION_SLEEP_CANCEL)

    data class LoadBook(val bookId: BookId, val fromStart: Boolean = false, val play: Boolean = true) :
        PlayerCommand(PlayerSessionContract.ACTION_LOAD_BOOK)

    data class SeekBookTime(val bookTimeMs: Long) : PlayerCommand(PlayerSessionContract.ACTION_SEEK_BOOK_TIME)

    data object ListenToNext : PlayerCommand(PlayerSessionContract.ACTION_LISTEN_TO_NEXT)

    data object CloseBook : PlayerCommand(PlayerSessionContract.ACTION_CLOSE_BOOK)

    /**
     * In the section [sectionIndex] when given: at its sentence [fragment], or at its first one without it. Where
     * it was left without a section.
     */
    data class LoadNarration(
        val bookId: BookId,
        val fileId: FileId,
        val sectionIndex: Int? = null,
        val fragment: String? = null,
        val play: Boolean = true,
    ) : PlayerCommand(PlayerSessionContract.ACTION_LOAD_NARRATION) {
        /** Where the narration starts. */
        val start: NarrationStart
            get() = sectionIndex?.let { NarrationStart.AtSentence(it, fragment.orEmpty()) } ?: NarrationStart.Resume
    }

    data object PreviousSentence : PlayerCommand(PlayerSessionContract.ACTION_PREVIOUS_SENTENCE)

    data object NextSentence : PlayerCommand(PlayerSessionContract.ACTION_NEXT_SENTENCE)

    data object CastStartDiscovery : PlayerCommand(PlayerSessionContract.ACTION_CAST_START_DISCOVERY)

    data object CastStopDiscovery : PlayerCommand(PlayerSessionContract.ACTION_CAST_STOP_DISCOVERY)

    data class CastConnect(val deviceId: String) : PlayerCommand(PlayerSessionContract.ACTION_CAST_CONNECT)

    data object CastDisconnect : PlayerCommand(PlayerSessionContract.ACTION_CAST_DISCONNECT)

    data class CastSetVolume(val volume: Float? = null, val muted: Boolean? = null) :
        PlayerCommand(PlayerSessionContract.ACTION_CAST_SET_VOLUME)

    companion object
}

/**
 * The book loaded in the service.
 *
 * @property coverUrl the cover in full, for the player screen.
 * @property artworkUrl the cover small, for the mini-player and the like; [coverUrl] unless told.
 * @property inParts none of its chapters has a title of its own: they are shown, and called, parts.
 */
data class SessionBook(
    val id: BookId,
    val title: String,
    val authors: List<String>,
    val narrators: List<String>,
    val coverUrl: String?,
    val totalMs: Long,
    val durationsKnown: Boolean = true,
    val artworkUrl: String? = coverUrl,
    val inParts: Boolean = false,
)

/** The book was listened to its end; [nextVolume] is the series' next one with audio, when known. */
data class FinishedBook(val nextVolume: NextVolume?)

/**
 * What the session says beyond its player's state, as its extras.
 *
 * @property narrationFileId the read-along file whose narration plays; null for an audiobook.
 * @property narrationFinished the narration was listened to its end ([finished] is for an audiobook's end).
 */
data class PlayerSessionExtras(
    val book: SessionBook? = null,
    val loading: Boolean = false,
    val loadFailed: Boolean = false,
    val offline: Boolean = false,
    val unreachable: Boolean = false,
    val sleep: SleepState? = null,
    val finished: FinishedBook? = null,
    val narrationFileId: FileId? = null,
    val narrationFinished: Boolean = false,
    val cast: CastSessionExtras = CastSessionExtras.Empty,
) {
    companion object
}
