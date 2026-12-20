package app.tfdn.lirelle.feature.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState

@Composable
internal actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) {
    val dispatcher = LocalIosSettingsBackDispatcher.current ?: return
    val currentOnBack by rememberUpdatedState(onBack)
    DisposableEffect(dispatcher, enabled) {
        if (!enabled) return@DisposableEffect onDispose {}
        val unregister = dispatcher.register { currentOnBack() }
        onDispose { unregister() }
    }
}
