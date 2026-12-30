@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package app.tfdn.lirelle.feature.player.tts

import app.tfdn.lirelle.core.audio.playback.AudioSessionCallbacks
import app.tfdn.lirelle.core.audio.playback.IosAudioPlayer
import app.tfdn.lirelle.core.audio.playback.IosAudioSession
import app.tfdn.lirelle.core.audio.playback.IosNowPlaying
import app.tfdn.lirelle.core.audio.playback.NowPlayingMetadata
import app.tfdn.lirelle.core.audio.playback.RemoteCommandHandlers
import app.tfdn.lirelle.core.ids.BookId
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.create
import platform.Foundation.writeToFile

private const val MillisPerSecond = 1000.0
private const val TtsTempDirName = "lirelle-tts"
private const val DefaultExtension = "mp3"

/**
 * `AVPlayer`-backed [TtsAudioEngine] for BookOrbit server-side Kokoro TTS clips on iOS.
 * Writes synthesized audio bytes into `NSTemporaryDirectory()/lirelle-tts/` and drives playback
 * through [IosAudioPlayer] + [IosAudioSession].
 */
internal class IosTtsAudioEngine(
    private val scope: CoroutineScope,
    private val audioSession: IosAudioSession = IosAudioSession(),
    private val playerFactory: () -> IosAudioPlayer = { IosAudioPlayer() },
    private val tempDirPath: String = defaultTtsTempDir(),
) : TtsAudioEngine {

    private var mainPlayer: IosAudioPlayer? = null
    private var previewPlayer: IosAudioPlayer? = null
    private var mainFailureJob: Job? = null
    private var previewFailureJob: Job? = null
    private var completedCallback: (() -> Unit)? = null
    private var errorCallback: (() -> Unit)? = null
    private var externalPauseCallback: (() -> Unit)? = null
    private var previewFinishCallback: (() -> Unit)? = null
    private var resumeMainAfterPreview = false
    private var sessionActive = false
    private var lastCurrentFilePath: String? = null
    private var lastPreviewFilePath: String? = null

    override fun setOnExternalPause(listener: (() -> Unit)?) {
        externalPauseCallback = listener
    }

    override fun play(
        audioBytes: ByteArray,
        format: String,
        startPositionSec: Double,
        onCompleted: () -> Unit,
        onError: () -> Unit,
    ) {
        stopPreview()
        val safeExt = sanitizeExtension(format)
        val filePath = "$tempDirPath/tts_current.$safeExt"
        if (!writeAudioFile(tempDirPath, filePath, audioBytes)) {
            onError()
            return
        }
        lastCurrentFilePath = filePath
        sessionActive = ensureTtsAudioSession(audioSession, sessionActive, onExternalPause)
        completedCallback = onCompleted
        errorCallback = onError
        mainFailureJob?.cancel()
        mainFailureJob = null

        val player = mainPlayer ?: playerFactory().also { mainPlayer = it }
        val startMs = (startPositionSec * MillisPerSecond).toLong().coerceAtLeast(0L)
        val loaded = player.load(
            url = filePath,
            startPositionMs = startMs,
            autoPlay = true,
            fileExtensionHint = safeExt,
            onItemEnded = {
                val cb = completedCallback
                completedCallback = null
                errorCallback = null
                mainFailureJob?.cancel()
                mainFailureJob = null
                cb?.invoke()
            },
        )
        if (!loaded) {
            val cb = errorCallback
            completedCallback = null
            errorCallback = null
            cb?.invoke()
            return
        }
        mainFailureJob = scope.launch {
            player.state.collect { snapshot ->
                if (snapshot.hasFailed) {
                    val cb = errorCallback
                    completedCallback = null
                    errorCallback = null
                    mainFailureJob?.cancel()
                    mainFailureJob = null
                    cb?.invoke()
                }
            }
        }
    }

    override fun playPreview(audioBytes: ByteArray, onDone: () -> Unit) {
        val replacingPreview = previewPlayer != null
        previewFailureJob?.cancel()
        previewFailureJob = null
        previewPlayer?.close()
        previewPlayer = null
        if (!replacingPreview) {
            resumeMainAfterPreview = mainPlayer?.state?.value?.isPlaying == true
        }
        if (resumeMainAfterPreview) {
            mainPlayer?.pause()
        }
        val filePath = "$tempDirPath/tts_preview.$DefaultExtension"
        if (!writeAudioFile(tempDirPath, filePath, audioBytes)) {
            val shouldResume = resumeMainAfterPreview
            resumeMainAfterPreview = false
            if (shouldResume) mainPlayer?.play()
            onDone()
            return
        }
        lastPreviewFilePath = filePath
        sessionActive = ensureTtsAudioSession(audioSession, sessionActive, onExternalPause)

        var finished = false
        val finish = {
            if (!finished) {
                finished = true
                previewFinishCallback = null
                previewFailureJob?.cancel()
                previewFailureJob = null
                previewPlayer?.close()
                previewPlayer = null
                val shouldResume = resumeMainAfterPreview
                resumeMainAfterPreview = false
                if (shouldResume) mainPlayer?.play()
                onDone()
            }
        }
        previewFinishCallback = finish
        val preview = playerFactory()
        previewPlayer = preview
        val loaded = preview.load(
            url = filePath,
            autoPlay = true,
            fileExtensionHint = DefaultExtension,
            onItemEnded = finish,
        )
        if (!loaded) {
            finish()
            return
        }
        previewFailureJob = scope.launch {
            preview.state.collect { snapshot ->
                if (snapshot.hasFailed) finish()
            }
        }
    }

    override fun stopPreview() {
        previewFinishCallback = null
        previewFailureJob?.cancel()
        previewFailureJob = null
        previewPlayer?.close()
        previewPlayer = null
        resumeMainAfterPreview = false
    }

    override fun pause() {
        resumeMainAfterPreview = false
        mainPlayer?.pause()
    }

    override fun resume() {
        stopPreview()
        sessionActive = ensureTtsAudioSession(audioSession, sessionActive, onExternalPause)
        mainPlayer?.play()
    }

    private val onExternalPause: () -> Unit = {
        resumeMainAfterPreview = false
        val previewFinish = previewFinishCallback
        previewFinishCallback = null
        previewFinish?.invoke()
        mainPlayer?.pause()
        externalPauseCallback?.invoke()
    }

    override fun stop() {
        resumeMainAfterPreview = false
        completedCallback = null
        errorCallback = null
        mainFailureJob?.cancel()
        mainFailureJob = null
        mainPlayer?.stop()
    }

    override fun currentPositionSec(): Double = (mainPlayer?.currentPositionMs() ?: 0L) / MillisPerSecond

    /** Stops observing system audio interruptions and deactivates the audio session when TTS ends. */
    fun deactivateSession() {
        if (!sessionActive) return
        sessionActive = false
        audioSession.stopObserving()
        audioSession.setActive(false)
    }

    override fun release() {
        stopPreview()
        stop()
        externalPauseCallback = null
        mainPlayer?.close()
        mainPlayer = null
        deactivateSession()
        removeTempFiles(tempDirPath, lastCurrentFilePath, lastPreviewFilePath)
        lastCurrentFilePath = null
        lastPreviewFilePath = null
    }

    internal val currentClipFilePath: String?
        get() = lastCurrentFilePath

    internal val previewClipFilePath: String?
        get() = lastPreviewFilePath
}

/**
 * Publishes active TTS session metadata to `MPNowPlayingInfoCenter` and wires Lock Screen /
 * Control Center remote commands to [TtsPlaybackControls].
 */
internal class IosTtsServiceHost(
    private val scope: CoroutineScope,
    private val fetchArtwork: suspend (BookId, String?) -> ByteArray? = { _, _ -> null },
    private val nowPlaying: IosNowPlaying = IosNowPlaying(),
    private val onSessionEnded: () -> Unit = {},
) : TtsServiceHost {

    private var commandsBound = false
    private var controls: TtsPlaybackControls? = null
    private var lastState: TtsSessionState? = null
    private var artworkKey: Pair<BookId, String?>? = null
    private var artworkBytes: ByteArray? = null
    private var artworkJob: Job? = null

    fun attachControls(controls: TtsPlaybackControls) {
        this.controls = controls
    }

    override fun update(state: TtsSessionState?) {
        lastState = state
        if (state == null) {
            artworkJob?.cancel()
            artworkJob = null
            artworkKey = null
            artworkBytes = null
            if (commandsBound) {
                commandsBound = false
                nowPlaying.clear()
                nowPlaying.unbindCommands()
            }
            onSessionEnded()
            return
        }
        if (!commandsBound) {
            commandsBound = true
            nowPlaying.bindCommands(
                RemoteCommandHandlers(
                    onPlay = {
                        val c = controls ?: return@RemoteCommandHandlers
                        if (c.state.value?.status != TtsStatus.Playing) c.playPause()
                    },
                    onPause = {
                        val c = controls ?: return@RemoteCommandHandlers
                        if (c.state.value?.status == TtsStatus.Playing) c.playPause()
                    },
                    onTogglePlayPause = { controls?.playPause() },
                    onNextChapter = { controls?.nextBlock() },
                    onPreviousChapter = { controls?.previousBlock() },
                ),
            )
        }
        val key = state.bookId to state.coverUrl?.takeIf { it.isNotBlank() }
        if (key != artworkKey) {
            artworkJob?.cancel()
            artworkJob = null
            artworkKey = key
            artworkBytes = null
            artworkJob = scope.launch {
                val bytes = fetchArtwork(key.first, key.second) ?: return@launch
                if (artworkKey != key || lastState == null) return@launch
                artworkBytes = bytes
                lastState?.let(::publishNowPlaying)
            }
        }
        publishNowPlaying(state)
    }

    private fun publishNowPlaying(state: TtsSessionState) {
        val rate = if (state.status == TtsStatus.Playing) state.speed.toFloat() else 0f
        nowPlaying.update(
            NowPlayingMetadata(
                title = state.title,
                artist = state.voiceName,
                playbackRate = rate,
                artworkBytes = artworkBytes,
            ),
        )
    }
}

internal fun sanitizeExtension(format: String): String =
    format.filter { it.isLetterOrDigit() }.lowercase().ifEmpty { DefaultExtension }

internal fun defaultTtsTempDir(): String =
    NSTemporaryDirectory().trimEnd('/') + "/" + TtsTempDirName

private fun ensureTtsAudioSession(
    audioSession: IosAudioSession,
    alreadyActive: Boolean,
    onExternalPause: () -> Unit,
): Boolean {
    if (!alreadyActive) {
        audioSession.configureForSpokenAudio()
    }
    audioSession.setActive(true)
    audioSession.observe(AudioSessionCallbacks(onPause = onExternalPause, onResume = {}))
    return true
}

private fun removeTempFiles(tempDirPath: String, currentPath: String?, previewPath: String?) {
    val fm = NSFileManager.defaultManager
    currentPath?.let { fm.removeItemAtPath(it, error = null) }
    previewPath?.let { fm.removeItemAtPath(it, error = null) }
    fm.removeItemAtPath(tempDirPath, error = null)
}

private fun writeAudioFile(dirPath: String, filePath: String, bytes: ByteArray): Boolean {
    if (bytes.isEmpty()) return false
    NSFileManager.defaultManager.createDirectoryAtPath(
        path = dirPath,
        withIntermediateDirectories = true,
        attributes = null,
        error = null,
    )
    val nsData = bytes.usePinned { pinned ->
        NSData.create(bytes = pinned.addressOf(0), length = bytes.size.toULong())
    }
    return nsData.writeToFile(path = filePath, atomically = true)
}
