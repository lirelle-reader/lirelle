package app.tfdn.lirelle.ios.di

import app.tfdn.lirelle.core.network.di.AuthenticatedKtorClient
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

/** Per-profile cover [ImageLoader] on iOS, backed by the authenticated Ktor Darwin client. */
@BindingContainer
@ContributesTo(ProfileScope::class)
object IosImageModule {

    @Provides
    @SingleIn(ProfileScope::class)
    fun coverImageLoader(
        @AuthenticatedKtorClient client: HttpClient,
        folders: ProfileFolders,
    ): ImageLoader = newIosCoverImageLoader(PlatformContext.INSTANCE, client, folders.cache / CoversFolder)

    @OptIn(ExperimentalCoilApi::class)
    @Provides
    @IntoSet
    fun shutCoversAtClose(loader: ImageLoader): ProfileCloser = ProfileCloser {
        loader.shutdown()
        loader.memoryCache?.clear()
        loader.diskCache?.shutdown()
    }
}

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
