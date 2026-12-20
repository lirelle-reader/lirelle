package app.tfdn.lirelle.feature.player.di

import app.tfdn.lirelle.core.session.profile.ProfileLife
import app.tfdn.lirelle.core.session.profile.ProfileScope
import app.tfdn.lirelle.feature.player.controller.PlayerControllerScope
import app.tfdn.lirelle.feature.player.logPlayerWarn
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob

private const val Tag = "PlayerController"

/**
 * Shared profile-scoped coroutine scope for the player controller.
 */
@BindingContainer
@ContributesTo(ProfileScope::class)
object PlayerControllerModule {

    /** As long as the profile, on the main thread; a failure in it is logged, not fatal. */
    @Provides
    @SingleIn(ProfileScope::class)
    @PlayerControllerScope
    fun controllerScope(@ProfileLife life: CoroutineScope): CoroutineScope = CoroutineScope(
        life.coroutineContext + SupervisorJob(life.coroutineContext[Job]) + Dispatchers.Main.immediate +
            CoroutineExceptionHandler { _, failure -> logPlayerWarn(Tag, "The player controller failed", failure) },
    )
}
