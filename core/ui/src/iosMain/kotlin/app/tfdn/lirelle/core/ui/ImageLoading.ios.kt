package app.tfdn.lirelle.core.ui

import coil3.ImageLoader
import coil3.PlatformContext
import coil3.annotation.ExperimentalCoilApi
import coil3.disk.DiskCache
import coil3.network.NetworkFetcher
import coil3.network.cachecontrol.CacheControlCacheStrategy
import coil3.network.ktor3.asNetworkClient
import coil3.request.crossfade
import io.ktor.client.HttpClient
import kotlin.time.Clock
import kotlin.time.Instant
import okio.Path

/**
 * Image loader for covers and portraits on iOS.
 *
 * Uses the authenticated Ktor [client], caches images under [directory] up to [CoverDiskCacheBytes],
 * and falls back to stale disk copies when the server is unreachable via [StaleOnFailureClient] and
 * [CoverCacheStrategy].
 */
@OptIn(ExperimentalCoilApi::class)
fun newIosCoverImageLoader(
    platformContext: PlatformContext,
    client: HttpClient,
    directory: Path,
    now: () -> Instant = Clock.System::now,
): ImageLoader =
    ImageLoader.Builder(platformContext)
        .components {
            add(
                NetworkFetcher.Factory(
                    networkClient = { StaleOnFailureClient(client.asNetworkClient()) },
                    cacheStrategy = { CoverCacheStrategy(CacheControlCacheStrategy(now)) },
                ),
            )
        }
        .diskCache {
            DiskCache.Builder()
                .directory(directory)
                .maxSizeBytes(CoverDiskCacheBytes)
                .build()
        }
        .crossfade(true)
        .build()
