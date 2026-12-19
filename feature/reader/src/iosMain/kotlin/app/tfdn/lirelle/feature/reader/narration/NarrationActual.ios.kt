package app.tfdn.lirelle.feature.reader.narration

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import app.tfdn.lirelle.core.audio.narration.SkippedNotice
import app.tfdn.lirelle.feature.reader.EndOfBook
import app.tfdn.lirelle.feature.reader.ReaderCore
import app.tfdn.lirelle.feature.reader.ReaderUiState
import app.tfdn.lirelle.feature.reader.bridge.PageMessage
import dev.zacsweers.metro.Inject

actual class PlayerNarrationUi

actual interface PlayerNarrationActions

actual val PlayerNarrationUi.loaded: Boolean get() = false

actual class NarrationServices @Inject constructor()

@Suppress("TooManyFunctions") // Inactive iOS stub implementing ReaderNarrationActions + lifecycle hooks.
internal actual class NarrationPart actual constructor(
    core: ReaderCore,
    services: NarrationServices,
    endOfBook: EndOfBook,
    endSelection: () -> Unit,
    narrate: Boolean,
) : ReaderNarrationActions, ReaderNarrationStop {
    actual val panelActions: PlayerNarrationActions = object : PlayerNarrationActions {}
    actual fun start() = Unit
    actual fun onMessage(message: PageMessage.Narrating) = Unit
    actual fun onOpened() = Unit
    actual fun onRelocated(moved: Boolean) = Unit
    actual fun onNavigated() = Unit
    actual fun follow() = Unit
    actual fun forgetStarts() = Unit
    override fun stopNarration() = Unit
    override fun undoStopNarration() = Unit
    override fun startHere() = Unit
    override fun readFromSelection() = Unit
    override fun readThisPage() = Unit
    override fun backToSentence() = Unit
    override fun finishBook() = Unit
    override fun readSkipped(notice: SkippedNotice) = Unit
    override fun dismissNotice(notice: SkippedNotice) = Unit
    override fun retryNarration() = Unit
}

internal actual class NarrationPlace(actual val onOpenPanel: () -> Unit)

@Composable
internal actual fun rememberNarrationPlace(
    controls: PlayerNarrationActions?,
    state: ReaderUiState,
    onOpenPanel: () -> Unit,
): NarrationPlace = remember(onOpenPanel) { NarrationPlace(onOpenPanel) }

@Composable
internal actual fun rememberNarrationStop(actions: ReaderNarrationActions, place: NarrationPlace): () -> Unit =
    remember { {} }

internal actual fun ReaderUiState.narrationDocked(place: NarrationPlace): Boolean = false

@Composable
internal actual fun ControlsNarrationDock(
    state: ReaderUiState,
    actions: ReaderNarrationActions,
    place: NarrationPlace,
    onStop: () -> Unit,
) = Unit

@Composable
internal actual fun NarrationWaysBack(
    state: ReaderUiState,
    actions: ReaderNarrationActions,
    place: NarrationPlace,
    headerCentre: Int,
) = Unit

@Composable
internal actual fun WaveButton(active: Boolean, accent: Color, onStart: () -> Unit, onOpenPanel: () -> Unit) = Unit

@Composable
internal actual fun ReadFromHereRow(accent: Color, onClick: () -> Unit, modifier: Modifier) = Unit

@Composable
internal actual fun ReaderNarrationOverlays(
    state: ReaderUiState,
    actions: ReaderNarrationActions,
    place: NarrationPlace,
    heights: Pair<Int, Int>,
    panelOpen: Boolean,
    onClosePanel: () -> Unit,
) = Unit
