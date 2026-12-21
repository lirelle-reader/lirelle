package app.tfdn.lirelle.feature.reader.narration

import app.tfdn.lirelle.core.audio.narration.SkippedNotice
import app.tfdn.lirelle.feature.player.controller.NarrationUi
import app.tfdn.lirelle.feature.player.narration.NarrationActions

typealias PlayerNarrationUi = NarrationUi

typealias PlayerNarrationActions = NarrationActions

/** Whether the page goes along with the sentence heard. */
enum class Following {
    On,

    /** The user navigated: the strip shows. */
    Off,
}

/** What the strip above the narration bar holds. */
enum class StripUi {
    /** Playing, following stopped: "Back to the sentence". */
    BackOnly,

    /** Paused, the sentence off the page: "Back to the sentence" and "Read this page". */
    BackAndReadPage,
}

data class ReaderNarrationUi(
    val available: Boolean = false,
    val active: PlayerNarrationUi? = null,
    val following: Following = Following.On,
    val sentenceOnPage: Boolean = true,
    val strip: StripUi? = null,
    val notice: SkippedNotice? = null,
    val ended: Boolean = false,
    val unavailable: Boolean = false,
    val loadFailed: Boolean = false,
)

/** "Stop listening" from the reader: the narration's bar swiped away while it does not play, and "Undo". */
interface ReaderNarrationStop {
    /** The narration, paused or ended, is closed, its place saved first; nothing while it plays. */
    fun stopNarration()

    /** "Undo": the narration stopped last is loaded again where it was left, paused. */
    fun undoStopNarration()
}

/** What the user can do with the narration from the reader. Nothing happens while the book is not on screen. */
interface ReaderNarrationActions : ReaderNarrationStop {
    fun startHere()
    fun readFromSelection()
    fun readThisPage()
    fun backToSentence()
    fun finishBook()
    fun readSkipped(notice: SkippedNotice)
    fun dismissNotice(notice: SkippedNotice)
    fun retryNarration()
}
