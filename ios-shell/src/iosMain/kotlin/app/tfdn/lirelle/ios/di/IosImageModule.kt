package app.tfdn.lirelle.ios.di

import app.tfdn.lirelle.core.network.IosSessionAuthorizer
import app.tfdn.lirelle.core.network.UserAgent
import app.tfdn.lirelle.core.network.newIosAuthenticatedKtorClient
import app.tfdn.lirelle.core.session.profile.CurrentProfile
import app.tfdn.lirelle.core.session.profile.ProfileCloser
import app.tfdn.lirelle.core.session.profile.ProfileFolders
import app.tfdn.lirelle.core.session.profile.ProfileScope
import app.tfdn.lirelle.core.session.profile.ViewModelScope
import app.tfdn.lirelle.core.session.profile.entry
import app.tfdn.lirelle.core.ui.newIosCoverImageLoader
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.annotation.ExperimentalCoilApi
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.IntoSet
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import io.ktor.client.HttpClient

private const val CoversFolder = "covers"

/**
 * Per-profile cover [ImageLoader] on iOS, backed by an authenticated Ktor Darwin client without
 * `ContentNegotiation` (so no `Accept: application/json` header is sent to image endpoints such as
 * Komga's `/api/v1/{books,series}/{id}/thumbnail`, which otherwise reject it with HTTP 406).
 */
@BindingContainer
@ContributesTo(ProfileScope::class)
object IosImageModule {

    @Provides
    @SingleIn(ProfileScope::class)
    fun coverLoaderBundle(
        agent: UserAgent,
        authorizer: IosSessionAuthorizer,
        folders: ProfileFolders,
    ): CoverLoaderBundle {
        val client = newIosAuthenticatedKtorClient(agent = agent, authorizer = authorizer, json = null)
        val loader = newIosCoverImageLoader(PlatformContext.INSTANCE, client, folders.cache / CoversFolder)
        return CoverLoaderBundle(client, loader)
    }

    @Provides
    @SingleIn(ProfileScope::class)
    fun coverImageLoader(bundle: CoverLoaderBundle): ImageLoader = bundle.loader

    @OptIn(ExperimentalCoilApi::class)
    @Provides
    @IntoSet
    fun shutCoversAtClose(bundle: CoverLoaderBundle): ProfileCloser = ProfileCloser {
        bundle.loader.shutdown()
        bundle.loader.memoryCache?.clear()
        bundle.loader.diskCache?.shutdown()
        bundle.client.close()
    }
}

class CoverLoaderBundle(val client: HttpClient, val loader: ImageLoader)

/** Exposes profile-scoped iOS UI objects (such as the cover [ImageLoader]) to the shell and ViewModel bridges. */
@ContributesTo(ProfileScope::class)
interface IosAppProfileEntry {
    fun coverImageLoader(): ImageLoader
}

@BindingContainer
@ContributesTo(ViewModelScope::class)
object IosAppBridges {

    @Provides
    fun covers(current: CurrentProfile): ImageLoader = current.entry<IosAppProfileEntry>().coverImageLoader()
}
