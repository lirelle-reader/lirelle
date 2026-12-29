package app.tfdn.lirelle.feature.settings.watch

import org.jetbrains.compose.resources.StringResource

/** Platform-specific strings for the smartwatch settings row and status screen. */
expect object WatchPlatformCopy {
    val title: StringResource
    val about: StringResource
    val statusNone: StringResource
    val statusDisconnected: StringResource
}
