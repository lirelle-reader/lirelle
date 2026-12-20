package app.tfdn.lirelle.core.downloads.di

import app.tfdn.lirelle.core.downloads.engine.CachedFiles
import app.tfdn.lirelle.core.downloads.offline.KeptImageFetcher
import app.tfdn.lirelle.core.downloads.offline.PlayerCachedAudio
import app.tfdn.lirelle.core.downloads.offline.asKeptImageFetcher
import app.tfdn.lirelle.core.session.profile.ProfileScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.Binds
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.IntoSet
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import okhttp3.OkHttpClient

/** Android-specific offline download bindings: OkHttp cover fetcher and Media3 audio cache reuse. */
@BindingContainer
@ContributesTo(ProfileScope::class)
object DownloadsOfflinePlatformModule {

    @Provides
    @SingleIn(ProfileScope::class)
    fun keptImageFetcher(@DownloadClient client: OkHttpClient): KeptImageFetcher = client.asKeptImageFetcher()
}

@ContributesTo(ProfileScope::class)
interface DownloadsOfflinePlatformBindings {

    /** An audiobook's file listened to whole before it was downloaded is not fetched again. */
    @Binds
    @IntoSet
    fun playerCache(audio: PlayerCachedAudio): CachedFiles
}
