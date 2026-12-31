package app.tfdn.lirelle.feature.player.tts

/** Plays synthesized TTS audio clips with audio focus and position reporting. */
interface TtsAudioEngine {
    fun play(
        audioBytes: ByteArray,
        format: String,
        startPositionSec: Double = 0.0,
        onCompleted: () -> Unit,
        onError: () -> Unit,
    )

    fun playPreview(audioBytes: ByteArray, onDone: () -> Unit)

    fun stopPreview() = Unit

    fun setOnExternalPause(listener: (() -> Unit)?) = Unit

    fun pause()

    fun resume()

    fun stop()

    fun currentPositionSec(): Double

    fun release()
}

/** Manages the platform background playback host (Android foreground service / iOS Now Playing) while TTS is active. */
interface TtsServiceHost {
    fun update(state: TtsSessionState?)
}
