package app.tfdn.lirelle.watch

import android.content.Context
import app.tfdn.lirelle.R
import app.tfdn.lirelle.core.audio.position.PlaybackStore
import app.tfdn.lirelle.core.audio.timeline.displayChapterTitles
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.library.AudioRepository
import app.tfdn.lirelle.core.library.LibraryRepository
import app.tfdn.lirelle.core.library.ReadAlongRepository
import app.tfdn.lirelle.core.library.model.AudioManifest
import app.tfdn.lirelle.core.library.model.ReadAlongPlaylist
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.core.network.di.AuthenticatedClient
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
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.IOException

/**
 * Prepares a [WatchBookManifest] for the active profile, choosing BookOrbit's direct `watch-downloads`
 * ticket when available and falling back transparently to the phone's authenticated local HTTP/RFCOMM relay.
 */
@Inject
internal class PhoneWatchBookPreparer(
    private val context: Context,
    private val session: ProfileSession,
    private val library: LibraryRepository,
    private val audio: AudioRepository,
    private val readAlong: ReadAlongRepository,
    private val playbackStore: PlaybackStore,
    private val watchDownloadSource: WatchDownloadSource,
    @param:AuthenticatedClient private val authenticatedClient: OkHttpClient,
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
        val sourceSpec = resolveAudiobookSource(bookId, audioManifest, registerRelay)
            ?: return WatchPreparedBook.Failed("Missing asset URL")
        val initialPos = resolveInitialPositionMs(bookId, audioManifest)
        val tracks = audioManifest.assets.mapIndexed { idx, asset ->
            WatchTrack(
                index = idx,
                filename = "track-%03d.%s".format(idx, asset.format.lowercase().ifBlank { "m4b" }),
                mimeType = mimeTypeForFormat(asset.format),
                sizeBytes = asset.sizeBytes ?: 0L,
                durationMs = asset.durationMs ?: 0L,
            )
        }
        val sortedChapters = audioManifest.chapters.sortedBy { it.startMs }
        val chapterTitles = displayChapterTitles(audioManifest) { n ->
            context.getString(R.string.watch_chapter_part, n)
        }
        val chapters = sortedChapters.mapIndexed { idx, ch ->
            WatchChapter(title = chapterTitles[idx], startMs = ch.startMs, endMs = ch.endMs)
        }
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
                source = sourceSpec,
            ),
        )
    }

    private suspend fun resolveAudiobookSource(
        bookId: BookId,
        audioManifest: AudioManifest,
        registerRelay: (WatchRelayBundle) -> WatchRelayEndpoint,
    ): WatchDownloadSourceSpec? {
        val serverUrl = session.session.value.serverUrl
        val ticketResult = watchDownloadSource.issueAudiobookTicket(
            bookId = bookId,
            fileIds = audioManifest.assets.map { it.fileId },
        )
        if (ticketResult is WatchTicketResult.Issued && serverUrl != null) {
            return WatchDownloadSourceSpec.DirectTicket(
                baseUrl = serverUrl,
                bearerToken = ticketResult.ticket.token,
                expiresAtEpochMs = ticketResult.ticket.expiresAt.toEpochMilliseconds(),
                trackPaths = ticketResult.ticket.files.map { it.downloadPath },
                coverPath = ticketResult.ticket.coverPath,
            )
        }
        val relayAssets = audioManifest.assets.map { asset ->
            val url = audio.assetUrl(bookId, asset.assetId) ?: return null
            val size = asset.sizeBytes?.takeIf { it > 0L } ?: probeRemoteContentLength(url) ?: 0L
            remoteRelayAsset(url, mimeTypeForFormat(asset.format), size)
        }
        val endpoint = registerRelay(WatchRelayBundle(tracks = relayAssets))
        return WatchDownloadSourceSpec.PhoneRelay(
            host = endpoint.host,
            port = endpoint.port,
            sessionToken = endpoint.sessionToken,
            fallbackRfcomm = true,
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
        val sourceSpec = resolveMediaOverlaySource(bookId, epubFile.id, playlist, registerRelay)
            ?: return WatchPreparedBook.Failed("Missing overlay URL")
        val tracks = playlist.resources.mapIndexed { idx, res ->
            WatchTrack(
                index = idx,
                filename = "overlay-%03d.mp3".format(idx),
                mimeType = res.mediaType.ifBlank { "audio/mpeg" },
                sizeBytes = res.sizeBytes ?: 0L,
                durationMs = 0L,
            )
        }
        return WatchPreparedBook.Ready(
            manifest = WatchBookManifest(
                profileId = session.profileId,
                bookId = bookId.value,
                title = detail.title,
                authors = detail.authors.map { it.name },
                coverFilename = if (detail.coverUrl != null) "cover.jpg" else null,
                kind = WatchAudioKind.MediaOverlay,
                tracks = tracks,
                source = sourceSpec,
            ),
        )
    }

    private suspend fun resolveMediaOverlaySource(
        bookId: BookId,
        fileId: FileId,
        playlist: ReadAlongPlaylist,
        registerRelay: (WatchRelayBundle) -> WatchRelayEndpoint,
    ): WatchDownloadSourceSpec? {
        val serverUrl = session.session.value.serverUrl
        val ticketResult = watchDownloadSource.issueMediaOverlayTicket(
            bookId = bookId,
            fileId = fileId,
            hrefs = playlist.resources.map { it.href },
        )
        if (ticketResult is WatchTicketResult.Issued && serverUrl != null) {
            return WatchDownloadSourceSpec.DirectTicket(
                baseUrl = serverUrl,
                bearerToken = ticketResult.ticket.token,
                expiresAtEpochMs = ticketResult.ticket.expiresAt.toEpochMilliseconds(),
                trackPaths = ticketResult.ticket.files.map { it.downloadPath },
                coverPath = ticketResult.ticket.coverPath,
            )
        }
        val relayAssets = playlist.resources.map { res ->
            val url = readAlong.trackUrl(bookId, fileId, res.href) ?: return null
            val size = res.sizeBytes?.takeIf { it > 0L } ?: probeRemoteContentLength(url) ?: 0L
            remoteRelayAsset(url, res.mediaType.ifBlank { "audio/mpeg" }, size)
        }
        val endpoint = registerRelay(WatchRelayBundle(tracks = relayAssets))
        return WatchDownloadSourceSpec.PhoneRelay(
            host = endpoint.host,
            port = endpoint.port,
            sessionToken = endpoint.sessionToken,
            fallbackRfcomm = true,
        )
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

    private suspend fun probeRemoteContentLength(url: String): Long? = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder().url(url).head().build()
            authenticatedClient.newCall(req).execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                response.header("Content-Length")?.toLongOrNull()?.takeIf { it > 0L }
            }
        } catch (_: IOException) {
            null
        }
    }

    private fun remoteRelayAsset(url: String, mimeType: String, sizeBytes: Long): WatchRelayAsset.RemoteStream =
        WatchRelayAsset.RemoteStream(
            mimeType = mimeType,
            sizeBytes = sizeBytes,
            openRange = { start, end ->
                withContext(Dispatchers.IO) {
                    val req = Request.Builder()
                        .url(url)
                        .header("Range", "bytes=$start-$end")
                        .build()
                    val response = authenticatedClient.newCall(req).execute()
                    if (!response.isSuccessful) {
                        response.close()
                        throw IOException("HTTP ${response.code} streaming watch asset")
                    }
                    response.body.source()
                }
            },
        )

    private fun mimeTypeForFormat(format: String): String = when (format.lowercase()) {
        "m4b", "m4a" -> "audio/mp4"
        "mp3" -> "audio/mpeg"
        "opus", "ogg" -> "audio/ogg"
        "flac" -> "audio/flac"
        else -> "application/octet-stream"
    }

    private companion object {
        const val PercentScale = 100.0
    }
}
