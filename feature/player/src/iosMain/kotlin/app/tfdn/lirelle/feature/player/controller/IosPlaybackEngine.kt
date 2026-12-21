package app.tfdn.lirelle.feature.player.controller

import app.tfdn.lirelle.core.audio.playback.AudioSessionCallbacks
import app.tfdn.lirelle.core.audio.playback.IosAudioPlayer
import app.tfdn.lirelle.core.audio.playback.IosAudioSession
import app.tfdn.lirelle.core.audio.playback.IosNowPlaying
import app.tfdn.lirelle.core.audio.playback.IosPlaybackSnapshot
import app.tfdn.lirelle.core.audio.playback.NowPlayingMetadata
import app.tfdn.lirelle.core.audio.playback.RemoteCommandHandlers
import app.tfdn.lirelle.core.library.offline.DownloadedFiles
import app.tfdn.lirelle.core.network.IosSessionAuthorizer
import app.tfdn.lirelle.core.network.UserAgent
import app.tfdn.lirelle.core.network.newIosAuthenticatedKtorClient
import io.ktor.client.HttpClient
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.URLBuilder
import io.ktor.http.Url
import io.ktor.http.isSuccess
import io.ktor.http.parseUrl
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import okio.Buffer
import okio.FileSystem
import okio.IOException
import okio.Path.Companion.toPath

private const val MaxArtworkBytes = 4 * 1024 * 1024
private const val ArtworkChunkBytes = 16 * 1024
private const val FileSchemePrefix = "file://"

private const val UserAgentHeader = "User-Agent"

/** Resolved playback URL and HTTP headers for an audiobook asset (local file or authenticated stream). */
internal data class IosStreamRequest(
    val url: String,
    val headers: Map<String, String>,
    val isLocal: Boolean,
    val format: String? = null,
    val clipStartMs: Long = 0L,
    val clipEndMs: Long? = null,
)

/**
 * Resolves [rawUrl] to a local downloaded file (when present on disk, with empty headers for offline playback)
 * or an authenticated HTTP stream (attaching `User-Agent`, same-origin auth header, and URL query rewrites).
 */
@Suppress("LongParameterList")
internal suspend fun resolveStreamRequest(
    rawUrl: String,
    downloaded: DownloadedFiles,
    userAgent: UserAgent,
    authorizer: IosSessionAuthorizer,
    format: String? = null,
    clipStartMs: Long = 0L,
    clipEndMs: Long? = null,
): IosStreamRequest {
    val localPath = downloaded.audio(rawUrl)
    if (localPath != null) {
        return IosStreamRequest(
            url = localPath.toString(),
            headers = emptyMap(),
            isLocal = true,
            format = format,
            clipStartMs = clipStartMs,
            clipEndMs = clipEndMs,
        )
    }
    val parsedUrl = parseUrl(rawUrl)
    val serverOrigin = parseUrl(authorizer.serverUrl)
    val sameOrigin = parsedUrl != null && serverOrigin != null && isSameOrigin(parsedUrl, serverOrigin)
    val headers = mutableMapOf(UserAgentHeader to userAgent.value)
    val finalUrl = if (sameOrigin) {
        authorizer.authHeader()?.let { (name, value) -> headers[name] = value }
        val builder = URLBuilder(parsedUrl)
        authorizer.rewriteSameOriginUrl(builder)
        builder.buildString()
    } else {
        rawUrl
    }
    return IosStreamRequest(
        url = finalUrl,
        headers = headers,
        isLocal = false,
        format = format,
        clipStartMs = clipStartMs,
        clipEndMs = clipEndMs,
    )
}

private fun isSameOrigin(request: Url, server: Url): Boolean =
    request.protocol.name.equals(server.protocol.name, ignoreCase = true) &&
        request.host.equals(server.host, ignoreCase = true) &&
        request.port == server.port

/**
 * Abstraction over iOS AVFoundation + MediaPlayer primitives so [IosPlayerConnection] can be unit-tested
 * deterministically without live audio hardware or network streams.
 */
internal interface IosPlaybackEngine {
    val state: StateFlow<IosPlaybackSnapshot>

    fun load(
        request: IosStreamRequest,
        startPositionMs: Long,
        autoPlay: Boolean,
        onItemEnded: () -> Unit,
    ): Boolean

    fun play()

    fun pause()

    fun seekTo(positionMs: Long)

    fun currentPositionMs(): Long = state.value.positionMs

    fun setRate(rate: Float)

    fun setVolume(volume: Float)

    fun activate(callbacks: AudioSessionCallbacks, remoteHandlers: RemoteCommandHandlers)

    fun updateNowPlaying(metadata: NowPlayingMetadata)

    suspend fun fetchArtwork(url: String): ByteArray? = null

    fun stop()

    fun close()
}

/** Production [IosPlaybackEngine] backed by [IosAudioPlayer], [IosAudioSession], and [IosNowPlaying]. */
@Suppress("TooManyFunctions")
internal class DefaultIosPlaybackEngine(
    private val userAgent: UserAgent,
    private val authorizer: IosSessionAuthorizer,
    private val player: IosAudioPlayer = IosAudioPlayer(),
    private val session: IosAudioSession = IosAudioSession(),
    private val nowPlaying: IosNowPlaying = IosNowPlaying(),
) : IosPlaybackEngine {
    override val state: StateFlow<IosPlaybackSnapshot> = player.state
    private val artworkClient: HttpClient by lazy {
        newIosAuthenticatedKtorClient(agent = userAgent, authorizer = authorizer, json = null)
    }
    private var artworkClientCreated: Boolean = false

    override fun load(
        request: IosStreamRequest,
        startPositionMs: Long,
        autoPlay: Boolean,
        onItemEnded: () -> Unit,
    ): Boolean = player.load(
        url = request.url,
        headers = request.headers,
        startPositionMs = startPositionMs,
        autoPlay = autoPlay,
        fileExtensionHint = request.format,
        clipStartMs = request.clipStartMs,
        clipEndMs = request.clipEndMs,
        onItemEnded = onItemEnded,
    )

    override fun play() {
        session.setActive(true)
        player.play()
    }

    override fun pause() = player.pause()

    override fun seekTo(positionMs: Long) = player.seekTo(positionMs)

    override fun currentPositionMs(): Long = player.currentPositionMs()

    override fun setRate(rate: Float) = player.setRate(rate)

    override fun setVolume(volume: Float) = player.setVolume(volume)

    override fun activate(callbacks: AudioSessionCallbacks, remoteHandlers: RemoteCommandHandlers) {
        session.configureForSpokenAudio()
        session.setActive(true)
        session.observe(callbacks)
        nowPlaying.bindCommands(remoteHandlers)
    }

    override fun updateNowPlaying(metadata: NowPlayingMetadata) = nowPlaying.update(metadata)

    override suspend fun fetchArtwork(url: String): ByteArray? = withContext(Dispatchers.IO) {
        if (url.startsWith("/") || url.startsWith(FileSchemePrefix)) {
            return@withContext readLocalArtwork(url.removePrefix(FileSchemePrefix).substringBefore('#'))
        }
        try {
            artworkClientCreated = true
            artworkClient.prepareGet(url).execute { response ->
                if (!response.status.isSuccess()) return@execute null
                val channel = response.bodyAsChannel()
                val buffer = Buffer()
                val chunk = ByteArray(ArtworkChunkBytes)
                var total = 0
                while (total <= MaxArtworkBytes) {
                    val read = channel.readAvailable(chunk)
                    if (read < 0) break
                    total += read
                    if (total > MaxArtworkBytes) return@execute null
                    buffer.write(chunk, 0, read)
                }
                buffer.readByteArray().takeIf { it.isNotEmpty() }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: IOException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    override fun stop() {
        player.stop()
        nowPlaying.clear()
        nowPlaying.unbindCommands()
        session.stopObserving()
        session.setActive(false)
    }

    override fun close() {
        stop()
        player.close()
        if (artworkClientCreated) artworkClient.close()
    }
}

private fun readLocalArtwork(pathString: String): ByteArray? = try {
    val path = pathString.toPath()
    val size = FileSystem.SYSTEM.metadataOrNull(path)?.size ?: return null
    if (size <= 0L || size > MaxArtworkBytes) null else FileSystem.SYSTEM.read(path) { readByteArray() }
} catch (_: IOException) {
    null
}
