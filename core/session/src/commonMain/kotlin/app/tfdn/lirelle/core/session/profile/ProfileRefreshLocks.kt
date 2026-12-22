package app.tfdn.lirelle.core.session.profile

import app.tfdn.lirelle.core.ids.platform.PlatformConcurrentMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.sync.Mutex

/**
 * Per-profile refresh locks shared across the process: a profile's active token refresher and the
 * foreground silent refresher for sleeping profiles acquire the same [Mutex] for a given `profileId`,
 * so a profile switch can never race with an in-flight refresh-token rotation.
 */
@Inject
@SingleIn(AppScope::class)
class ProfileRefreshLocks {
    private val locks = PlatformConcurrentMap<String, Mutex>()

    /** The single [Mutex] serialising token renewals for [profileId]. */
    fun lockFor(profileId: String): Mutex = locks.getOrPut(profileId) { Mutex() }
}
