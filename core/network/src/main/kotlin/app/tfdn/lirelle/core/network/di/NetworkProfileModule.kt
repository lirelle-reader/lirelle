package app.tfdn.lirelle.core.network.di

import app.tfdn.lirelle.core.network.AccountRepository
import app.tfdn.lirelle.core.network.SessionAuthorizer
import app.tfdn.lirelle.core.network.newAuthenticatedClient
import app.tfdn.lirelle.core.network.newKtorClient
import app.tfdn.lirelle.core.session.profile.ViewModelScope
import app.tfdn.lirelle.core.session.profile.CurrentProfile
import app.tfdn.lirelle.core.session.profile.ProfileScope
import app.tfdn.lirelle.core.session.profile.entry
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import io.ktor.client.HttpClient
import okhttp3.OkHttpClient

/**
 * The client that speaks to a server as one account, carrying its credential as the profile's source says
 * ([SessionAuthorizer]). One per profile, over the profile's own session, so that no request made for one profile
 * carries, or renews, the credential of another.
 */
@BindingContainer
@ContributesTo(ProfileScope::class)
object NetworkProfileModule {

    @Provides
    @SingleIn(ProfileScope::class)
    @AuthenticatedClient
    fun authenticatedClient(@PublicClient client: OkHttpClient, authorizer: SessionAuthorizer): OkHttpClient =
        newAuthenticatedClient(client, authorizer)

    @Provides
    @SingleIn(ProfileScope::class)
    @AuthenticatedKtorClient
    fun authenticatedKtorClient(@AuthenticatedClient client: OkHttpClient): HttpClient = newKtorClient(client)
}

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
