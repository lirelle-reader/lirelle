package app.tfdn.lirelle.core.network.di

import app.tfdn.lirelle.core.network.IosSessionAuthorizer
import app.tfdn.lirelle.core.network.UserAgent
import app.tfdn.lirelle.core.network.newIosAuthenticatedKtorClient
import app.tfdn.lirelle.core.session.profile.ProfileScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import io.ktor.client.HttpClient

/**
 * iOS profile-scoped authenticated Ktor Darwin clients carrying the active profile's credentials.
 */
@BindingContainer
@ContributesTo(ProfileScope::class)
object NetworkProfileModule {

    @Provides
    @SingleIn(ProfileScope::class)
    @AuthenticatedKtorClient
    fun authenticatedKtorClient(
        agent: UserAgent,
        authorizer: IosSessionAuthorizer,
    ): HttpClient = newIosAuthenticatedKtorClient(agent, authorizer)

    @Provides
    @SingleIn(ProfileScope::class)
    @LongTransferKtorClient
    fun longTransferKtorClient(
        agent: UserAgent,
        authorizer: IosSessionAuthorizer,
    ): HttpClient = newIosAuthenticatedKtorClient(
        agent = agent,
        authorizer = authorizer,
        requestTimeoutMs = authorizer.longTransferTimeoutMs,
    )
}
