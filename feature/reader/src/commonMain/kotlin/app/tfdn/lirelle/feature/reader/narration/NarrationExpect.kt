package app.tfdn.lirelle.feature.reader.narration

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import app.tfdn.lirelle.core.audio.narration.SkippedNotice
import app.tfdn.lirelle.feature.reader.EndOfBook
import app.tfdn.lirelle.feature.reader.ReaderCore
import app.tfdn.lirelle.feature.reader.ReaderUiState
import app.tfdn.lirelle.feature.reader.bridge.PageMessage

expect class PlayerNarrationUi

expect interface PlayerNarrationActions

expect val PlayerNarrationUi.loaded: Boolean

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

expect class NarrationServices

internal expect class NarrationPart(
    core: ReaderCore,
    services: NarrationServices,
    endOfBook: EndOfBook,
    endSelection: () -> Unit,
    narrate: Boolean,
) : ReaderNarrationActions, ReaderNarrationStop {
    val panelActions: PlayerNarrationActions
    fun start()
    fun onMessage(message: PageMessage.Narrating)
    fun onOpened()
    fun onRelocated(moved: Boolean)
    fun onNavigated()
    fun follow()
    fun forgetStarts()
}

internal expect class NarrationPlace {
    val onOpenPanel: () -> Unit
}

@Composable
internal expect fun rememberNarrationPlace(
    controls: PlayerNarrationActions?,
    state: ReaderUiState,
    onOpenPanel: () -> Unit,
): NarrationPlace

@Composable
internal expect fun rememberNarrationStop(actions: ReaderNarrationActions, place: NarrationPlace): () -> Unit

internal expect fun ReaderUiState.narrationDocked(place: NarrationPlace): Boolean

@Composable
internal expect fun ControlsNarrationDock(
    state: ReaderUiState,
    actions: ReaderNarrationActions,
    place: NarrationPlace,
    onStop: () -> Unit,
)

@Composable
internal expect fun NarrationWaysBack(
    state: ReaderUiState,
    actions: ReaderNarrationActions,
    place: NarrationPlace,
    headerCentre: Int,
)

@Composable
internal expect fun WaveButton(active: Boolean, accent: Color, onStart: () -> Unit, onOpenPanel: () -> Unit)

@Composable
internal expect fun ReadFromHereRow(accent: Color, onClick: () -> Unit, modifier: Modifier = Modifier)

@Composable
internal expect fun ReaderNarrationOverlays(
    state: ReaderUiState,
    actions: ReaderNarrationActions,
    place: NarrationPlace,
    heights: Pair<Int, Int>,
    panelOpen: Boolean,
    onClosePanel: () -> Unit,
)
