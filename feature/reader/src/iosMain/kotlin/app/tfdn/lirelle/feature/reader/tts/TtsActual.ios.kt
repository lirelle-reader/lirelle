package app.tfdn.lirelle.feature.reader.tts

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.tfdn.lirelle.core.library.TtsRepository
import app.tfdn.lirelle.core.library.net.NetworkState
import app.tfdn.lirelle.feature.reader.ReaderCore
import app.tfdn.lirelle.feature.reader.ReaderUiState
import app.tfdn.lirelle.feature.reader.bridge.PageMessage
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.StateFlow

actual class PlayerTtsSession

actual class PlayerTtsController @Inject constructor()

internal actual class ReaderTtsPart actual constructor(
    core: ReaderCore,
    controller: PlayerTtsController?,
    repository: TtsRepository,
    network: StateFlow<NetworkState>,
    clearSelection: () -> Unit,
) : ReaderTtsActions {
    actual fun start() = Unit
    actual fun onResumed() = Unit
    actual fun onOpened() = Unit
    actual fun onUserMove() = Unit
    actual fun onMessage(message: PageMessage.TtsFound) = Unit
    actual fun onBack(): Boolean = false
}

@Composable
internal actual fun ReaderTtsSlot(
    shown: ReaderUiState,
    actions: ReaderTtsActions,
    modifier: Modifier,
) = Unit

@Composable
internal actual fun ControlsTtsDock(
    session: PlayerTtsSession,
    actions: ReaderTtsActions,
    modifier: Modifier,
) = Unit

@Composable
internal actual fun TtsSettingsSheet(
    session: PlayerTtsSession,
    actions: ReaderTtsActions,
) = Unit
