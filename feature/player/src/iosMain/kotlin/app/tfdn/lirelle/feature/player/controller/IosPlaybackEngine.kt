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
import io.ktor.http.URLBuilder
import io.ktor.http.Url
import io.ktor.http.parseUrl
import kotlinx.coroutines.flow.StateFlow

private const val UserAgentHeader = "User-Agent"

/** Resolved playback URL and HTTP headers for an audiobook asset (local file or authenticated stream). */
internal data class IosStreamRequest(
    val url: String,
    val headers: Map<String, String>,
    val isLocal: Boolean,
)

/**
 * Resolves [rawUrl] to a local downloaded file (when present on disk, with empty headers for offline playback)
 * or an authenticated HTTP stream (attaching `User-Agent`, same-origin auth header, and URL query rewrites).
 */
internal suspend fun resolveStreamRequest(
    rawUrl: String,
    downloaded: DownloadedFiles,
    userAgent: UserAgent,
    authorizer: IosSessionAuthorizer,
): IosStreamRequest {
    val localPath = downloaded.audio(rawUrl)
    if (localPath != null) {
        return IosStreamRequest(url = localPath.toString(), headers = emptyMap(), isLocal = true)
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
    return IosStreamRequest(url = finalUrl, headers = headers, isLocal = false)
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

    fun setRate(rate: Float)

    fun setVolume(volume: Float)

    fun activate(callbacks: AudioSessionCallbacks, remoteHandlers: RemoteCommandHandlers)

    fun updateNowPlaying(metadata: NowPlayingMetadata)

    fun stop()

    fun close()
}

/** Production [IosPlaybackEngine] backed by [IosAudioPlayer], [IosAudioSession], and [IosNowPlaying]. */
internal class DefaultIosPlaybackEngine(
    private val player: IosAudioPlayer = IosAudioPlayer(),
    private val session: IosAudioSession = IosAudioSession(),
    private val nowPlaying: IosNowPlaying = IosNowPlaying(),
) : IosPlaybackEngine {
    override val state: StateFlow<IosPlaybackSnapshot> = player.state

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
        onItemEnded = onItemEnded,
    )

    override fun play() {
        session.setActive(true)
        player.play()
    }

    override fun pause() = player.pause()

    override fun seekTo(positionMs: Long) = player.seekTo(positionMs)

    override fun setRate(rate: Float) = player.setRate(rate)

    override fun setVolume(volume: Float) = player.setVolume(volume)

    override fun activate(callbacks: AudioSessionCallbacks, remoteHandlers: RemoteCommandHandlers) {
        session.configureForSpokenAudio()
        session.setActive(true)
        session.observe(callbacks)
        nowPlaying.bindCommands(remoteHandlers)
    }

    override fun updateNowPlaying(metadata: NowPlayingMetadata) = nowPlaying.update(metadata)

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
    }
}
