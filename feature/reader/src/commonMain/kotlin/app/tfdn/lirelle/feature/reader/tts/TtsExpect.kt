package app.tfdn.lirelle.feature.reader.tts

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.tfdn.lirelle.core.library.TtsRepository
import app.tfdn.lirelle.core.library.model.TtsVoice
import app.tfdn.lirelle.core.library.net.NetworkState
import app.tfdn.lirelle.feature.reader.ReaderCore
import app.tfdn.lirelle.feature.reader.ReaderUiState
import app.tfdn.lirelle.feature.reader.bridge.PageMessage
import kotlinx.coroutines.flow.StateFlow

expect class PlayerTtsSession

expect class PlayerTtsController

/** EPUB reader UI state for server-side captioned TTS read-along. */
data class ReaderTtsUi(
    val available: Boolean = false,
    val session: PlayerTtsSession? = null,
    val following: Boolean = true,
    val sheetOpen: Boolean = false,
) {
    val active: Boolean get() = session != null
}

/** User actions for server-side captioned TTS inside the EPUB reader. */
interface ReaderTtsActions {
    fun startTtsHere() = Unit
    fun startTtsFromSelection() = Unit
    fun ttsPlayPause() = Unit
    fun ttsNextBlock() = Unit
    fun ttsPreviousBlock() = Unit
    fun ttsRetry() = Unit
    fun ttsStop() = Unit
    fun ttsBackToSpeech() = Unit
    fun openTtsSettings() = Unit
    fun closeTtsSettings() = Unit
    fun selectTtsVoice(voice: TtsVoice) = Unit
    fun setTtsSpeed(speed: Double) = Unit
    fun previewTtsVoice(voice: TtsVoice) = Unit
}

internal expect class ReaderTtsPart(
    core: ReaderCore,
    controller: PlayerTtsController?,
    repository: TtsRepository,
    network: StateFlow<NetworkState>,
    clearSelection: () -> Unit,
) : ReaderTtsActions {
    fun start()
    fun onResumed()
    fun onOpened()
    fun onUserMove()
    fun onMessage(message: PageMessage.TtsFound)
    fun onBack(): Boolean
}

@Composable
internal expect fun ReaderTtsSlot(
    shown: ReaderUiState,
    actions: ReaderTtsActions,
    modifier: Modifier = Modifier,
)

@Composable
internal expect fun ControlsTtsDock(
    session: PlayerTtsSession,
    actions: ReaderTtsActions,
    modifier: Modifier = Modifier,
)

@Composable
internal expect fun TtsSettingsSheet(
    session: PlayerTtsSession,
    actions: ReaderTtsActions,
)
