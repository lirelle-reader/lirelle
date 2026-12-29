package app.tfdn.lirelle.ios.watch

import app.tfdn.lirelle.core.audio.position.PlaybackStore
import app.tfdn.lirelle.core.audio.settings.PlayerSettingsStore
import app.tfdn.lirelle.core.audio.timeline.displayChapterTitles
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.library.AudioRepository
import app.tfdn.lirelle.core.library.LibraryRepository
import app.tfdn.lirelle.core.library.ReadAlongRepository
import app.tfdn.lirelle.core.library.model.AudioManifest
import app.tfdn.lirelle.core.library.offline.DownloadedFiles
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.core.network.di.LongTransferKtorClient
import app.tfdn.lirelle.core.session.profile.ProfileSession
import app.tfdn.lirelle.core.watch.WatchAudioKind
import app.tfdn.lirelle.core.watch.WatchBookManifest
import app.tfdn.lirelle.core.watch.WatchBookPreparer
import app.tfdn.lirelle.core.watch.WatchChapter
import app.tfdn.lirelle.core.watch.WatchDownloadSource
import app.tfdn.lirelle.core.watch.WatchDownloadSourceSpec
import app.tfdn.lirelle.core.watch.WatchPreparedBook
import app.tfdn.lirelle.core.watch.WatchRelayAsset
import app.tfdn.lirelle.core.watch.WatchRelayBundle
import app.tfdn.lirelle.core.watch.WatchRelayEndpoint
import app.tfdn.lirelle.core.watch.WatchTicketResult
import app.tfdn.lirelle.core.watch.WatchTrack
import io.ktor.client.HttpClient
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.isSuccess
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.Path.Companion.toPath
import okio.buffer
import okio.use
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSUserDomainMask

/**
 * Prepares a [WatchBookManifest] for the active iOS profile:
 * 1. BookOrbit direct ticket: emits [WatchDownloadSourceSpec.DirectTicket] so the Apple Watch downloads
 *    directly over Wi-Fi/LTE via background `URLSession` (orders of magnitude faster than Bluetooth).
 * 2. Offline fallback: reuses already-downloaded local files via `WCSession.transferFile` when no ticket is
 *    available (Audiobookshelf, locked BookOrbit `403`, older server `404`, or network offline).
 * 3. Streaming fallback: streams tracks to `Caches/lirelle-watch-staging/<transferId>/` using the profile's
 *    authenticated Ktor client with a 64 KB buffer (zero OOM) and emits
 *    [WatchDownloadSourceSpec.WatchConnectivityFiles].
 */
@Suppress("LongParameterList") // Profile-scoped collaborators needed to prepare watch transfers.
internal class IosWatchBookPreparer(
    private val session: ProfileSession,
    private val library: LibraryRepository,
    private val audio: AudioRepository,
    private val readAlong: ReadAlongRepository,
    private val downloadedFiles: DownloadedFiles,
    private val playbackStore: PlaybackStore,
    private val playerSettings: PlayerSettingsStore,
    private val watchDownloadSource: WatchDownloadSource,
    @param:LongTransferKtorClient private val httpClient: HttpClient,
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
    private val stagingRoot: Path = defaultStagingRoot(),
) : WatchBookPreparer {

    override suspend fun prepare(
        bookId: BookId,
        kind: WatchAudioKind,
        registerRelay: (WatchRelayBundle) -> WatchRelayEndpoint,
    ): WatchPreparedBook = when (kind) {
        WatchAudioKind.Audiobook -> prepareAudiobook(bookId, registerRelay)
        WatchAudioKind.MediaOverlay -> prepareMediaOverlay(bookId, registerRelay)
    }

    private suspend fun prepareAudiobook(
        bookId: BookId,
        registerRelay: (WatchRelayBundle) -> WatchRelayEndpoint,
    ): WatchPreparedBook {
        val audioManifest = (audio.manifest(bookId) as? ApiResult.Success)?.value
            ?.takeIf { it.assets.isNotEmpty() }
            ?: return WatchPreparedBook.NoAudio
        val settings = playerSettings.settings.first().normalized()
        val tracks = audioManifest.assets.mapIndexed { idx, asset ->
            val ext = asset.format.lowercase().ifBlank { "m4b" }
            WatchTrack(
                index = idx,
                filename = "track-${idx.toString().padStart(TrackNumberPadding, '0')}.$ext",
                mimeType = mimeTypeForFormat(asset.format),
                sizeBytes = asset.sizeBytes ?: 0L,
                durationMs = asset.durationMs ?: 0L,
            )
        }
        val (sourceSpec, bundle) = resolveSource(
            urls = audioManifest.assets.map { audio.assetUrl(bookId, it.assetId) },
            tracks = tracks,
            issueTicket = {
                buildDirectTicket(
                    watchDownloadSource.issueAudiobookTicket(bookId, audioManifest.assets.map { it.fileId }),
                )
            },
            registerRelay = registerRelay,
        ) ?: return WatchPreparedBook.Failed("Unable to prepare audiobook audio files")
        val initialPos = resolveInitialPositionMs(bookId, audioManifest)
        val sortedChapters = audioManifest.chapters.sortedBy { it.startMs }
        val chapterTitles = displayChapterTitles(audioManifest) { n -> "Part $n" }
        val chapters = sortedChapters.mapIndexed { idx, ch ->
            WatchChapter(title = chapterTitles[idx], startMs = ch.startMs, endMs = ch.endMs)
        }
        val speed = playerSettings.speedOf(bookId) ?: settings.lastSpeed
        return WatchPreparedBook.Ready(
            manifest = WatchBookManifest(
                profileId = session.profileId,
                bookId = bookId.value,
                title = audioManifest.title,
                authors = audioManifest.authors,
                coverFilename = if (audioManifest.hasCover) "cover.jpg" else null,
                kind = WatchAudioKind.Audiobook,
                tracks = tracks,
                chapters = chapters,
                initialPositionMs = initialPos,
                playbackSpeed = speed,
                skipBackSeconds = settings.backSeconds,
                skipForwardSeconds = settings.forwardSeconds,
                source = sourceSpec,
            ),
            relayBundle = bundle,
        )
    }

    private suspend fun prepareMediaOverlay(
        bookId: BookId,
        registerRelay: (WatchRelayBundle) -> WatchRelayEndpoint,
    ): WatchPreparedBook {
        val detail = (library.book(bookId) as? ApiResult.Success)?.value
        val epubFile = detail?.files?.firstOrNull { it.format.equals("epub", ignoreCase = true) }
        val playlist = epubFile?.let { (readAlong.playlist(bookId, it.id) as? ApiResult.Success)?.value }
            ?.takeIf { it.resources.isNotEmpty() }
        if (detail == null || epubFile == null || playlist == null) return WatchPreparedBook.NoAudio
        val settings = playerSettings.settings.first().normalized()
        val tracks = playlist.resources.mapIndexed { idx, res ->
            WatchTrack(
                index = idx,
                filename = "overlay-${idx.toString().padStart(TrackNumberPadding, '0')}.mp3",
                mimeType = res.mediaType.ifBlank { "audio/mpeg" },
                sizeBytes = res.sizeBytes ?: 0L,
                durationMs = 0L,
            )
        }
        val (sourceSpec, bundle) = resolveSource(
            urls = playlist.resources.map { readAlong.trackUrl(bookId, epubFile.id, it.href) },
            tracks = tracks,
            issueTicket = {
                val res = watchDownloadSource.issueMediaOverlayTicket(
                    bookId = bookId,
                    fileId = epubFile.id,
                    hrefs = playlist.resources.map { it.href },
                )
                (res as? WatchTicketResult.Issued)?.let { issued ->
                    WatchDownloadSourceSpec.DirectTicket(
                        baseUrl = session.session.value.serverUrl ?: return@let null,
                        bearerToken = issued.ticket.token,
                        expiresAtEpochMs = issued.ticket.expiresAt.toEpochMilliseconds(),
                        trackPaths = issued.ticket.files.map { it.downloadPath },
                        coverPath = issued.ticket.coverPath,
                    )
                }
            },
            registerRelay = registerRelay,
        ) ?: return WatchPreparedBook.Failed("Unable to prepare read-along audio files")
        val speed = playerSettings.narrationSpeedOf(bookId) ?: settings.lastSpeed
        return WatchPreparedBook.Ready(
            manifest = WatchBookManifest(
                profileId = session.profileId,
                bookId = bookId.value,
                title = detail.title,
                authors = detail.authors.map { it.name },
                coverFilename = if (detail.coverUrl != null) "cover.jpg" else null,
                kind = WatchAudioKind.MediaOverlay,
                tracks = tracks,
                playbackSpeed = speed,
                skipBackSeconds = settings.backSeconds,
                skipForwardSeconds = settings.forwardSeconds,
                source = sourceSpec,
            ),
            relayBundle = bundle,
        )
    }

    private fun buildDirectTicket(result: WatchTicketResult<app.tfdn.lirelle.core.watch.WatchDownloadTicket>):
        WatchDownloadSourceSpec.DirectTicket? {
        val issued = result as? WatchTicketResult.Issued ?: return null
        val serverUrl = session.session.value.serverUrl ?: return null
        return WatchDownloadSourceSpec.DirectTicket(
            baseUrl = serverUrl,
            bearerToken = issued.ticket.token,
            expiresAtEpochMs = issued.ticket.expiresAt.toEpochMilliseconds(),
            trackPaths = issued.ticket.files.map { it.downloadPath },
            coverPath = issued.ticket.coverPath,
        )
    }

    private suspend fun resolveSource(
        urls: List<String?>,
        tracks: List<WatchTrack>,
        issueTicket: suspend () -> WatchDownloadSourceSpec.DirectTicket?,
        registerRelay: (WatchRelayBundle) -> WatchRelayEndpoint,
    ): Pair<WatchDownloadSourceSpec, WatchRelayBundle?>? {
        val validUrls = urls.filterNotNull()
        if (validUrls.size != urls.size) return null
        val ticket = issueTicket()
        val resolved: Pair<WatchDownloadSourceSpec, WatchRelayBundle?>? = if (ticket != null) {
            ticket to null
        } else {
            val offlinePaths = validUrls.map { downloadedFiles.audio(it) }
            if (offlinePaths.all { it != null }) {
                val localAssets = offlinePaths.mapIndexed { idx, path ->
                    val track = tracks[idx]
                    val size = fileSystem.metadataOrNull(path!!)?.size ?: track.sizeBytes
                    WatchRelayAsset.LocalFile(path = path, mimeType = track.mimeType, sizeBytes = size)
                }
                val bundle = WatchRelayBundle(tracks = localAssets)
                val endpoint = registerRelay(bundle)
                WatchDownloadSourceSpec.WatchConnectivityFiles(
                    transferId = endpoint.sessionToken,
                    trackCount = localAssets.size,
                    hasCover = false,
                ) to bundle
            } else {
                val endpoint = registerRelay(WatchRelayBundle(tracks = emptyList()))
                stageUrls(endpoint.sessionToken, validUrls, tracks)?.let { stagedAssets ->
                    WatchDownloadSourceSpec.WatchConnectivityFiles(
                        transferId = endpoint.sessionToken,
                        trackCount = stagedAssets.size,
                        hasCover = false,
                    ) to WatchRelayBundle(tracks = stagedAssets)
                }
            }
        }
        return resolved
    }

    private suspend fun stageUrls(
        transferId: String,
        urls: List<String>,
        tracks: List<WatchTrack>,
    ): List<WatchRelayAsset.LocalFile>? = withContext(Dispatchers.Default) {
        val dir = stagingRoot / transferId
        fileSystem.createDirectories(dir)
        val buffer = ByteArray(StreamBufferBytes)
        try {
            urls.mapIndexed { idx, url ->
                val track = tracks[idx]
                val target = dir / track.filename
                downloadToFile(url, target, buffer)
                val size = fileSystem.metadataOrNull(target)?.size ?: track.sizeBytes
                WatchRelayAsset.LocalFile(path = target, mimeType = track.mimeType, sizeBytes = size)
            }
        } catch (_: IOException) {
            runCatching { fileSystem.deleteRecursively(dir) }
            null
        }
    }

    private suspend fun downloadToFile(url: String, target: Path, buffer: ByteArray) {
        httpClient.prepareGet(url).execute { response ->
            if (!response.status.isSuccess()) {
                throw IOException("HTTP ${response.status.value} staging watch audio")
            }
            val channel = response.bodyAsChannel()
            fileSystem.sink(target).buffer().use { sink ->
                while (!channel.isClosedForRead) {
                    val count = channel.readAvailable(buffer, 0, buffer.size)
                    if (count <= 0) break
                    sink.write(buffer, 0, count)
                }
            }
            channel.closedCause?.let { throw it }
        }
    }

    private suspend fun resolveInitialPositionMs(bookId: BookId, audioManifest: AudioManifest): Long {
        playbackStore.get(bookId)?.bookTimeMs?.let { return it.coerceAtLeast(0L) }
        val server = (audio.playbackState(bookId) as? ApiResult.Success)?.value ?: return 0L
        var offsetMs = 0L
        for (asset in audioManifest.assets) {
            if (asset.assetId == server.assetId) {
                return (offsetMs + server.positionMs).coerceAtLeast(0L)
            }
            offsetMs += asset.durationMs ?: 0L
        }
        val total = audioManifest.totalDurationMs
        return if (total > 0L && server.percentage > 0.0) {
            ((total * server.percentage) / PercentScale).toLong().coerceIn(0L, total)
        } else {
            0L
        }
    }

    private fun mimeTypeForFormat(format: String): String = when (format.lowercase()) {
        "m4b", "m4a" -> "audio/mp4"
        "mp3" -> "audio/mpeg"
        "opus", "ogg" -> "audio/ogg"
        "flac" -> "audio/flac"
        else -> "application/octet-stream"
    }

    private companion object {
        const val PercentScale = 100.0
        const val StreamBufferBytes = 64 * 1024
        const val TrackNumberPadding = 3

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
