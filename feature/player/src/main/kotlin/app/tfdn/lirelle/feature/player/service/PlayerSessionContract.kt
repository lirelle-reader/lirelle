@file:JvmName("PlayerSessionContractAndroidKt")
@file:Suppress("TooManyFunctions")

package app.tfdn.lirelle.feature.player.service

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.SessionCommand
import app.tfdn.lirelle.core.audio.timer.SleepChoice
import app.tfdn.lirelle.core.audio.timer.SleepState
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.library.model.NextVolume
import app.tfdn.lirelle.core.library.model.parseSeriesUnit

/**
 * The item a play button gets back after the service ended (playback resumption): the last book, as a
 * placeholder that the session's player turns into loading it.
 */
fun PlayerSessionContract.resumeItem(book: LastBook): MediaItem = MediaItem.Builder()
    .setMediaId("$ResumePrefix${book.bookId.value}")
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(book.title)
            .setArtworkUri(book.coverUrl?.let(Uri::parse))
            .setIsPlayable(true)
            .setIsBrowsable(false)
            .build(),
    )
    .build()

/**
 * The item the player is set to for a book the car starts: a placeholder, as [resumeItem] is, that the
 * session's player turns into loading the book: its audiobook, its narration when it has no audiobook.
 * [title] when the car was listed the book.
 */
fun PlayerSessionContract.startItem(bookId: BookId, title: String?): MediaItem = MediaItem.Builder()
    .setMediaId("$StartPrefix${bookId.value}")
    .setMediaMetadata(MediaMetadata.Builder().setTitle(title).setIsPlayable(true).setIsBrowsable(false).build())
    .build()

/** Where the chapter of [metadata] starts on the whole book's timeline; 0 when it does not say. */
fun PlayerSessionContract.chapterStartMs(metadata: MediaMetadata): Long =
    metadata.extras?.getLong(EXTRA_CHAPTER_START_MS) ?: 0L

/** The session command to send. */
val PlayerCommand.sessionCommand: SessionCommand get() = SessionCommand(action, Bundle.EMPTY)

/** The arguments to send with [sessionCommand]. */
fun PlayerCommand.args(): Bundle = when (this) {
    is PlayerCommand.SetSpeed -> Bundle().apply { putFloat(PlayerSessionContract.ARG_SPEED, speed) }
    is PlayerCommand.StartSleep -> Bundle().apply {
        putInt(PlayerSessionContract.ARG_SLEEP_MINUTES, choice.minutes())
    }
    is PlayerCommand.LoadBook -> loadBookArgs()
    is PlayerCommand.SeekBookTime -> Bundle().apply { putLong(PlayerSessionContract.ARG_BOOK_TIME_MS, bookTimeMs) }
    is PlayerCommand.LoadNarration -> loadNarrationArgs()
    is PlayerCommand.CastConnect -> Bundle().apply { putString(PlayerSessionContract.ARG_CAST_DEVICE_ID, deviceId) }
    is PlayerCommand.CastSetVolume -> castVolumeArgs()
    else -> Bundle.EMPTY
}

private fun PlayerCommand.LoadBook.loadBookArgs(): Bundle = Bundle().apply {
    putString(PlayerSessionContract.ARG_BOOK_ID, bookId.value)
    putBoolean(PlayerSessionContract.ARG_FROM_START, fromStart)
    putBoolean(PlayerSessionContract.ARG_PLAY, play)
}

private fun PlayerCommand.LoadNarration.loadNarrationArgs(): Bundle = Bundle().apply {
    putString(PlayerSessionContract.ARG_BOOK_ID, bookId.value)
    putString(PlayerSessionContract.ARG_FILE_ID, fileId.value)
    sectionIndex?.let { putInt(PlayerSessionContract.ARG_SECTION_INDEX, it) }
    fragment?.let { putString(PlayerSessionContract.ARG_FRAGMENT, it) }
    putBoolean(PlayerSessionContract.ARG_PLAY, play)
}

private fun PlayerCommand.CastSetVolume.castVolumeArgs(): Bundle = Bundle().apply {
    volume?.let { putFloat(PlayerSessionContract.ARG_CAST_VOLUME, it) }
    muted?.let { putBoolean(PlayerSessionContract.ARG_CAST_MUTED, it) }
}

private val commandsWithoutArgs: Map<String, PlayerCommand> by lazy {
    listOf(
        PlayerCommand.Back,
        PlayerCommand.Forward,
        PlayerCommand.PreviousChapter,
        PlayerCommand.NextChapter,
        PlayerCommand.ExtendSleep,
        PlayerCommand.CancelSleep,
        PlayerCommand.ListenToNext,
        PlayerCommand.CloseBook,
        PlayerCommand.PreviousSentence,
        PlayerCommand.NextSentence,
        PlayerCommand.NextSpeed,
        PlayerCommand.CastStartDiscovery,
        PlayerCommand.CastStopDiscovery,
        PlayerCommand.CastDisconnect,
    ).associateBy { it.action }
}

/** The command [action] with [args] stands for; null for one the session does not know, or without its args. */
fun PlayerCommand.Companion.of(action: String, args: Bundle): PlayerCommand? =
    commandsWithoutArgs[action] ?: with(PlayerSessionContract) {
        when (action) {
            ACTION_SET_SPEED -> args.floatOrNull(ARG_SPEED)?.let(PlayerCommand::SetSpeed)
            ACTION_SLEEP_START -> args.intOrNull(ARG_SLEEP_MINUTES)?.let {
                PlayerCommand.StartSleep(sleepChoiceOf(it))
            }
            ACTION_LOAD_BOOK -> args.getString(ARG_BOOK_ID)?.let(::BookId)?.let {
                PlayerCommand.LoadBook(it, args.getBoolean(ARG_FROM_START, false), args.getBoolean(ARG_PLAY, true))
            }
            ACTION_SEEK_BOOK_TIME -> args.longOrNull(ARG_BOOK_TIME_MS)?.let(PlayerCommand::SeekBookTime)
            ACTION_LOAD_NARRATION -> loadNarrationOf(args)
            ACTION_CAST_CONNECT ->
                args.getString(ARG_CAST_DEVICE_ID)?.takeIf { it.isNotEmpty() }?.let(PlayerCommand::CastConnect)
            ACTION_CAST_SET_VOLUME -> PlayerCommand.CastSetVolume(
                volume = args.floatOrNull(ARG_CAST_VOLUME),
                muted = if (args.containsKey(ARG_CAST_MUTED)) args.getBoolean(ARG_CAST_MUTED) else null,
            )
            else -> null
        }
    }

private fun loadNarrationOf(args: Bundle): PlayerCommand.LoadNarration? = with(PlayerSessionContract) {
    val bookId = args.getString(ARG_BOOK_ID)?.let(::BookId) ?: return null
    val fileId = args.getString(ARG_FILE_ID)?.let(::FileId) ?: return null
    PlayerCommand.LoadNarration(
        bookId = bookId,
        fileId = fileId,
        sectionIndex = args.intOrNull(ARG_SECTION_INDEX),
        fragment = args.getString(ARG_FRAGMENT),
        play = args.getBoolean(ARG_PLAY, true),
    )
}

fun PlayerSessionExtras.toBundle(): Bundle = Bundle().apply {
    book?.let(::putBook)
    putBoolean(PlayerSessionContract.EXTRA_LOADING, loading)
    putBoolean(PlayerSessionContract.EXTRA_LOAD_FAILED, loadFailed)
    putBoolean(PlayerSessionContract.EXTRA_OFFLINE, offline)
    putBoolean(PlayerSessionContract.EXTRA_UNREACHABLE, unreachable)
    sleep?.let(::putSleep)
    finished?.let(::putFinished)
    narrationFileId?.let { putString(PlayerSessionContract.EXTRA_NARRATION_FILE_ID, it.value) }
    putBoolean(PlayerSessionContract.EXTRA_NARRATION_FINISHED, narrationFinished)
    cast.writeTo(this)
}

fun PlayerSessionExtras.Companion.from(bundle: Bundle): PlayerSessionExtras = with(PlayerSessionContract) {
    PlayerSessionExtras(
        book = bundle.getString(EXTRA_BOOK_ID)?.let(::BookId)?.let {
            SessionBook(
                id = it,
                title = bundle.getString(EXTRA_TITLE).orEmpty(),
                authors = bundle.getStringArray(EXTRA_AUTHORS)?.toList().orEmpty(),
                narrators = bundle.getStringArray(EXTRA_NARRATORS)?.toList().orEmpty(),
                coverUrl = bundle.getString(EXTRA_COVER_URL),
                totalMs = bundle.getLong(EXTRA_TOTAL_MS),
                durationsKnown = bundle.getBoolean(EXTRA_DURATIONS_KNOWN, true),
                artworkUrl = bundle.getString(EXTRA_ARTWORK_URL, bundle.getString(EXTRA_COVER_URL)),
                inParts = bundle.getBoolean(EXTRA_IN_PARTS),
            )
        },
        loading = bundle.getBoolean(EXTRA_LOADING),
        loadFailed = bundle.getBoolean(EXTRA_LOAD_FAILED),
        offline = bundle.getBoolean(EXTRA_OFFLINE),
        unreachable = bundle.getBoolean(EXTRA_UNREACHABLE),
        sleep = bundle.intOrNull(EXTRA_SLEEP_MINUTES)?.let {
            val remaining = bundle.longOrNull(EXTRA_SLEEP_REMAINING_MS)
            SleepState(sleepChoiceOf(it), remaining, bundle.getBoolean(EXTRA_SLEEP_FADING))
        },
        finished = if (bundle.getBoolean(EXTRA_FINISHED)) FinishedBook(nextVolume(bundle)) else null,
        narrationFileId = bundle.getString(EXTRA_NARRATION_FILE_ID)?.let(::FileId),
        narrationFinished = bundle.getBoolean(EXTRA_NARRATION_FINISHED),
        cast = CastSessionExtras.from(bundle),
    )
}

private fun nextVolume(bundle: Bundle): NextVolume? = with(PlayerSessionContract) {
    bundle.getString(EXTRA_NEXT_BOOK_ID)?.let(::BookId)?.let {
        NextVolume(
            bookId = it,
            title = bundle.getString(EXTRA_NEXT_TITLE),
            seriesIndex = bundle.getString(EXTRA_NEXT_SERIES_INDEX),
            unit = parseSeriesUnit(bundle.getString(EXTRA_NEXT_SERIES_UNIT)),
            volumeIndex = bundle.getString(EXTRA_NEXT_VOLUME_INDEX),
        )
    }
}

private fun Bundle.putBook(book: SessionBook) = with(PlayerSessionContract) {
    putString(EXTRA_BOOK_ID, book.id.value)
    putString(EXTRA_TITLE, book.title)
    putStringArray(EXTRA_AUTHORS, book.authors.toTypedArray())
    putStringArray(EXTRA_NARRATORS, book.narrators.toTypedArray())
    putString(EXTRA_COVER_URL, book.coverUrl)
    putString(EXTRA_ARTWORK_URL, book.artworkUrl)
    putLong(EXTRA_TOTAL_MS, book.totalMs)
    putBoolean(EXTRA_DURATIONS_KNOWN, book.durationsKnown)
    putBoolean(EXTRA_IN_PARTS, book.inParts)
}

private fun Bundle.putSleep(sleep: SleepState) = with(PlayerSessionContract) {
    putInt(EXTRA_SLEEP_MINUTES, sleep.choice.minutes())
    sleep.remainingMs?.let { putLong(EXTRA_SLEEP_REMAINING_MS, it) }
    putBoolean(EXTRA_SLEEP_FADING, sleep.fading)
}

private fun Bundle.putFinished(finished: FinishedBook) = with(PlayerSessionContract) {
    putBoolean(EXTRA_FINISHED, true)
    finished.nextVolume?.let {
        putString(EXTRA_NEXT_BOOK_ID, it.bookId.value)
        putString(EXTRA_NEXT_TITLE, it.title)
        putString(EXTRA_NEXT_SERIES_INDEX, it.seriesIndex)
        putString(EXTRA_NEXT_SERIES_UNIT, it.unit?.name?.lowercase())
        putString(EXTRA_NEXT_VOLUME_INDEX, it.volumeIndex)
    }
}

private fun SleepChoice.minutes(): Int = when (this) {
    is SleepChoice.Minutes -> minutes
    SleepChoice.EndOfChapter -> 0
}

private fun sleepChoiceOf(minutes: Int): SleepChoice =
    if (minutes <= 0) SleepChoice.EndOfChapter else SleepChoice.Minutes(minutes)

private fun Bundle.longOrNull(key: String): Long? = if (containsKey(key)) getLong(key) else null

private fun Bundle.intOrNull(key: String): Int? = if (containsKey(key)) getInt(key) else null

private fun Bundle.floatOrNull(key: String): Float? = if (containsKey(key)) getFloat(key) else null
