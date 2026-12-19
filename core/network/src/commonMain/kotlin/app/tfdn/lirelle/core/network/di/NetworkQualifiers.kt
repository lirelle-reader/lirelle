package app.tfdn.lirelle.core.network.di

import app.tfdn.lirelle.core.network.AccountRepository
import app.tfdn.lirelle.core.session.ServerKind
import app.tfdn.lirelle.core.session.profile.CurrentProfile
import app.tfdn.lirelle.core.session.profile.ProfileScope
import app.tfdn.lirelle.core.session.profile.ViewModelScope
import app.tfdn.lirelle.core.session.profile.entry
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.Qualifier

/**
 * HTTP client without credentials: sign-in, renewal, and anything public. Every other client is made from it, so
 * that each request names Lirelle ([app.tfdn.lirelle.core.network.UserAgent]).
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class PublicClient

/** Ktor [io.ktor.client.HttpClient] without credentials, sharing the app's User-Agent. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class PublicKtorClient

/** The app's version name (`BuildConfig.VERSION_NAME` on Android), which the host app binds for the User-Agent. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class AppVersion

/**
 * HTTP client that adds the access token of one profile and renews it; book files, audio streams and covers
 * are fetched with clients made from it. A profile binding: nothing that outlives a profile can hold it.
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class AuthenticatedClient

/** Ktor [io.ktor.client.HttpClient] carrying one profile's credentials, scoped to one profile. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class AuthenticatedKtorClient

/** Ktor [io.ktor.client.HttpClient] carrying one profile's credentials with extended timeout for long transfers. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class LongTransferKtorClient

/**
 * The interceptor that waits longer for the first bytes of a long transfer than for an ordinary answer.
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class LongTransfer

/**
 * The [LongTransfer] interceptor of the source of the kind of server [kind].
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class LongTransferOf(val kind: ServerKind)

/** The network objects of the open profile, for what Metro cannot inject them into directly. */
@ContributesTo(ProfileScope::class)
interface NetworkProfileEntry {
    fun networkAccountRepository(): AccountRepository
}

/**
 * Gives view models the account of the open profile. Unscoped, and in no component that outlives a profile:
 * each view model gets that of the profile open when it is made.
 */
@BindingContainer
@ContributesTo(ViewModelScope::class)
object NetworkBridges {

    @Provides
    fun accountRepository(current: CurrentProfile): AccountRepository =
        current.entry<NetworkProfileEntry>().networkAccountRepository()
}
