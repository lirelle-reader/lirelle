package app.tfdn.lirelle.core.watch

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import okio.buffer
import okio.use
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSUserDomainMask

/**
 * Stages [WatchRelayBundle] tracks and cover artwork inside `Caches/lirelle-watch-staging/<transferId>/`
 * so Swift's `WCSession.transferFile(_:metadata:)` always receives a readable local file URL.
 *
 * Offline [WatchRelayAsset.LocalFile] entries are passed through directly without copying.
 */
class IosWatchFileStager(
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
    private val stagingRoot: Path = defaultStagingRoot(),
) : WatchConnectivityFileStager {

    override suspend fun stage(
        transferId: String,
        manifest: WatchBookManifest,
        bundle: WatchRelayBundle,
    ): List<WatchConnectivityFileSpec> = withContext(Dispatchers.Default) {
        val dir = stagingRoot / transferId
        val result = mutableListOf<WatchConnectivityFileSpec>()
        bundle.tracks.forEachIndexed { index, asset ->
            val track = manifest.tracks.getOrNull(index)
            val filename = track?.filename ?: "track-$index.m4a"
            val path = when (asset) {
                is WatchRelayAsset.LocalFile -> asset.path
                is WatchRelayAsset.RemoteStream -> {
                    fileSystem.createDirectories(dir)
                    val target = dir / filename
                    streamToFile(asset, target)
                    target
                }
            }
            result += WatchConnectivityFileSpec(
                localPath = path.toString(),
                transferId = transferId,
                fileIndex = index,
                isCover = false,
                filename = filename,
            )
        }
        bundle.cover?.let { cover ->
            val filename = manifest.coverFilename ?: "cover.jpg"
            val path = when (cover) {
                is WatchRelayAsset.LocalFile -> cover.path
                is WatchRelayAsset.RemoteStream -> {
                    fileSystem.createDirectories(dir)
                    val target = dir / filename
                    streamToFile(cover, target)
                    target
                }
            }
            result += WatchConnectivityFileSpec(
                localPath = path.toString(),
                transferId = transferId,
                fileIndex = 0,
                isCover = true,
                filename = filename,
            )
        }
        result
    }

    override fun cleanup(transferId: String) {
        val dir = stagingRoot / transferId
        runCatching {
            if (fileSystem.exists(dir)) {
                fileSystem.deleteRecursively(dir)
            }
        }
    }

    override fun shutdown() {
        runCatching {
            if (fileSystem.exists(stagingRoot)) {
                fileSystem.deleteRecursively(stagingRoot)
            }
        }
    }

    private suspend fun streamToFile(asset: WatchRelayAsset.RemoteStream, target: Path) {
        val end = (asset.sizeBytes - 1L).coerceAtLeast(0L)
        val source = asset.openRange(0L, end)
        source.use { input ->
            fileSystem.sink(target).buffer().use { output ->
                output.writeAll(input)
            }
        }
    }

    private companion object {
        fun defaultStagingRoot(): Path {
            val caches = NSSearchPathForDirectoriesInDomains(
                NSCachesDirectory,
                NSUserDomainMask,
                true,
            ).firstOrNull() as? String ?: "/tmp"
            return "$caches/lirelle-watch-staging".toPath()
        }
    }
}
