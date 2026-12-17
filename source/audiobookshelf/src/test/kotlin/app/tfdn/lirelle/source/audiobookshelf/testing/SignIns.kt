package app.tfdn.lirelle.source.audiobookshelf.testing

import app.tfdn.lirelle.core.session.PendingOidcStore
import app.tfdn.lirelle.core.session.SessionStore
import app.tfdn.lirelle.source.audiobookshelf.network.AbsErrors
import app.tfdn.lirelle.source.audiobookshelf.network.AbsLogout
import app.tfdn.lirelle.source.audiobookshelf.network.AbsSignIn
import app.tfdn.lirelle.source.audiobookshelf.network.absOidcApi
import app.tfdn.lirelle.source.audiobookshelf.network.absPublicApi
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import okhttp3.OkHttpClient

/** The sign-in id the tests' sign-ins draw. */
const val TheSignInId = "0b9d6c3e-1f2a-4e5b-8c7d-6a5b4c3d2e1f"

/**
 * Audiobookshelf's sign-in as the app makes it, saving to [store]: its tokens made at [now], its sign-in named
 * [TheSignInId], a session it replaces closed and given up after a second, a sign-in through the provider waiting
 * in [pendingOidc].
 */
internal fun absSignIn(
    store: SessionStore,
    now: () -> Instant = { SignedInAt },
    newSignInId: () -> String = { TheSignInId },
    pendingOidc: PendingOidcStore = MemoryPendingOidc(),
) = AbsSignIn(
    store = store,
    api = absPublicApi(OkHttpClient()),
    oidcApi = absOidcApi(OkHttpClient()),
    pendingOidc = pendingOidc,
    errors = AbsErrors(),
    logout = AbsLogout(OkHttpClient(), timeout = 1.seconds),
    now = now,
    newSignInId = newSignInId,
)
