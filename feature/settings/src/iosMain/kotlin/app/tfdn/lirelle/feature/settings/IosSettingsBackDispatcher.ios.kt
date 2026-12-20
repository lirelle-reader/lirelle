package app.tfdn.lirelle.feature.settings

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Stack of active nested back handlers on iOS so an outer edge-swipe gesture can step back
 * inside [SettingsHost] or [app.tfdn.lirelle.feature.settings.about.AboutHost] before popping
 * the outer navigation route.
 */
class IosSettingsBackDispatcher {
    private val handlers = mutableListOf<() -> Unit>()

    internal fun register(handler: () -> Unit): () -> Unit {
        handlers.add(handler)
        return { handlers.remove(handler) }
    }

    /** Invokes the innermost registered handler and returns `true`, or `false` when none is active. */
    fun dispatch(): Boolean {
        val active = handlers.lastOrNull() ?: return false
        active()
        return true
    }
}

val LocalIosSettingsBackDispatcher = staticCompositionLocalOf<IosSettingsBackDispatcher?> { null }
