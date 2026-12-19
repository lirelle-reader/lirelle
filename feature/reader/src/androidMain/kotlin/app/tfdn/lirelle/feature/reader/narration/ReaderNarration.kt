package app.tfdn.lirelle.feature.reader.narration

import app.tfdn.lirelle.core.audio.narration.HeardSentence
import app.tfdn.lirelle.core.audio.narration.ReadAlongMapStore
import app.tfdn.lirelle.core.audio.narration.SkippedNotice
import app.tfdn.lirelle.core.downloads.Downloads
import app.tfdn.lirelle.core.downloads.offline.KeptBookData
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.reader.sync.NarrationStore
import app.tfdn.lirelle.feature.player.controller.NarrationFailure
import app.tfdn.lirelle.feature.player.controller.NarrationUi
import app.tfdn.lirelle.feature.player.narration.NarrationActions
import app.tfdn.lirelle.feature.player.service.NarrationStart
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** The app's player, as far as the reader follows a narration and starts one. */
interface ReaderNarrationPlayer {
    /** The narration loaded; null when none is. */
    val narration: Flow<NarrationUi?>

    /** The sentence heard, published by the player's service; null when no narration is loaded. */
    val heard: StateFlow<HeardSentence?>

    /** Each section the narration went past without reading it aloud. */
    val skipped: Flow<SkippedNotice>

    /** The narration last asked for that could not be loaded while another one, or none, is held; null when none. */
    val failure: Flow<NarrationFailure?>

    /** Loads the narration of [fileId] of [bookId] from [start], and plays it unless [play] is false. */
    fun narrate(bookId: BookId, fileId: FileId, start: NarrationStart, play: Boolean = true)

    /** Pauses the player; nothing when it does not play. */
    fun pause()

    /** Plays the narration loaded, paused; nothing when it plays already. */
    fun play()

    /** The narration that could not be loaded, or that an error stopped, loaded again where it was, and played. */
    fun retryNarration()

    /** What the narration's bar, panel and sheets ask of the player. */
    val actions: NarrationActions
}

/** Whether anything of the narration is known: one that could not be loaded is shown without sections. */
actual val PlayerNarrationUi.loaded: Boolean get() = sectionCount > 0

/** What the reader needs for a narration, injected together. */
actual class NarrationServices @Inject constructor(
    internal val player: ReaderNarrationPlayer,
    internal val maps: ReadAlongMapStore,
    internal val places: NarrationStore,
    internal val kept: KeptBookData,
    internal val downloads: Downloads,
)
