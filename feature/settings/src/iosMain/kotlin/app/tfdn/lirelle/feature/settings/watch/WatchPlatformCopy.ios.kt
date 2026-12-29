package app.tfdn.lirelle.feature.settings.watch

import app.tfdn.lirelle.feature.settings.resources.Res
import app.tfdn.lirelle.feature.settings.resources.settings_watch_about_ios
import app.tfdn.lirelle.feature.settings.resources.settings_watch_ios
import app.tfdn.lirelle.feature.settings.resources.watch_status_background_ios
import app.tfdn.lirelle.feature.settings.resources.watch_status_none_ios
import org.jetbrains.compose.resources.StringResource

actual object WatchPlatformCopy {
    actual val title: StringResource = Res.string.settings_watch_ios
    actual val about: StringResource = Res.string.settings_watch_about_ios
    actual val statusNone: StringResource = Res.string.watch_status_none_ios
    actual val statusDisconnected: StringResource = Res.string.watch_status_background_ios
}
