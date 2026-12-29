package app.tfdn.lirelle.feature.settings.watch

import app.tfdn.lirelle.feature.settings.resources.Res
import app.tfdn.lirelle.feature.settings.resources.settings_watch
import app.tfdn.lirelle.feature.settings.resources.settings_watch_about
import app.tfdn.lirelle.feature.settings.resources.watch_status_disconnected
import app.tfdn.lirelle.feature.settings.resources.watch_status_none
import org.jetbrains.compose.resources.StringResource

actual object WatchPlatformCopy {
    actual val title: StringResource = Res.string.settings_watch
    actual val about: StringResource = Res.string.settings_watch_about
    actual val statusNone: StringResource = Res.string.watch_status_none
    actual val statusDisconnected: StringResource = Res.string.watch_status_disconnected
}
