package app.tfdn.lirelle.core.network

import app.tfdn.lirelle.core.session.Profile

/** Result of one silent renewal attempt for a sleeping profile. */
enum class RenewalOutcome {
    /** The server returned fresh tokens and they were persisted to the profile store. */
    Renewed,

    /** The server refused the refresh token (HTTP 401) and the profile was marked as needing sign-in. */
    Refused,

    /** A network, server, rate-limit, or parsing failure occurred; the profile was left untouched. */
    TransientFailure,
}

/**
 * Source-specific silent renewal for a sleeping profile whose server uses rotating sliding-window refresh tokens
 * (BookOrbit, Audiobookshelf).
 */
fun interface SourceTokenRenewer {
    /**
     * Renews [profile]'s stored credential in place.
     *
     * Callers must hold `ProfileRefreshLocks.lockFor(profile.id)` and have verified that [profile] is eligible.
     */
    suspend fun renew(profile: Profile): RenewalOutcome
}
