@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package app.tfdn.lirelle.feature.player.tts

import app.tfdn.lirelle.core.audio.playback.AudioSessionCallbacks
import app.tfdn.lirelle.core.audio.playback.IosAudioSession
import app.tfdn.lirelle.core.library.model.LocalTtsProviderId
import app.tfdn.lirelle.core.library.model.TtsVoice
import app.tfdn.lirelle.core.library.model.TtsVoiceQuality
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.CValue
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.cinterop.useContents
import platform.AVFAudio.AVSpeechBoundary
import platform.AVFAudio.AVSpeechSynthesisVoice
import platform.AVFAudio.AVSpeechSynthesisVoiceGender
import platform.AVFAudio.AVSpeechSynthesisVoiceQualityEnhanced
import platform.AVFAudio.AVSpeechSynthesisVoiceQualityPremium
import platform.AVFAudio.AVSpeechSynthesizer
import platform.AVFAudio.AVSpeechSynthesizerDelegateProtocol
import platform.AVFAudio.AVSpeechUtterance
import platform.AVFAudio.AVSpeechUtteranceDefaultSpeechRate
import platform.AVFAudio.AVSpeechUtteranceMaximumSpeechRate
import platform.AVFAudio.AVSpeechUtteranceMinimumSpeechRate
import platform.Foundation.NSLocale
import platform.Foundation.NSRange
import platform.Foundation.currentLocale
import platform.Foundation.localizedStringForLanguageCode
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

private const val IosTtsProviderName = "iOS"

/**
 * `AVSpeechSynthesizer`-backed [LocalTtsEngine] for iOS sharing [IosAudioSession] with audiobook
 * and server-TTS playback. Reports real-time character offsets via `willSpeakRangeOfSpeechString`.
 */
@Suppress("TooManyFunctions") // Implements LocalTtsEngine plus AVSpeechSynthesizer delegate bridging.
internal class IosLocalTtsEngine(
    private val audioSession: IosAudioSession = IosAudioSession(),
) : LocalTtsEngine {

    private val mainSynthesizer = AVSpeechSynthesizer().apply { usesApplicationAudioSession = true }
    private val previewSynthesizer = AVSpeechSynthesizer().apply { usesApplicationAudioSession = true }

    private var mainDelegate: SpeechDelegate? = null
    private var previewDelegate: SpeechDelegate? = null
    private var generation = 0L
    private var previewGeneration = 0L
    private var currentStartOffset = 0
    private var playing = false
    private var paused = false
    private var sessionActive = false
    private var resumeMainAfterPreview = false

    private var onWordCallback: ((Int, Int) -> Unit)? = null
    private var onCompletedCallback: (() -> Unit)? = null
    private var onExternalPauseCallback: (() -> Unit)? = null
    private var onPreviewDoneCallback: (() -> Unit)? = null

    init {
        mainDelegate = SpeechDelegate(
            onRange = { start, end -> handleMainWord(start, end) },
            onFinish = { handleMainFinished() },
            onCancel = {},
        ).also { mainSynthesizer.delegate = it }
        previewDelegate = SpeechDelegate(
            onRange = { _, _ -> },
            onFinish = { handlePreviewFinished() },
            onCancel = {},
        ).also { previewSynthesizer.delegate = it }
    }

    override fun setOnExternalPause(listener: (() -> Unit)?) {
        onExternalPauseCallback = listener
    }

    override suspend fun isAvailable(): Boolean = AVSpeechSynthesisVoice.speechVoices().isNotEmpty()

    override suspend fun voices(online: Boolean): List<TtsVoice> {
        val currentLocale = NSLocale.currentLocale
        return AVSpeechSynthesisVoice.speechVoices()
            .filterIsInstance<AVSpeechSynthesisVoice>()
            .map { voice ->
                val langCode = voice.language.substringBefore('-').substringBefore('_')
                val langName = currentLocale.localizedStringForLanguageCode(langCode)
                    ?.replaceFirstChar { it.titlecase() }
                    ?: voice.language
                val gender = when (voice.gender) {
                    AVSpeechSynthesisVoiceGender.AVSpeechSynthesisVoiceGenderFemale -> "Female"
                    AVSpeechSynthesisVoiceGender.AVSpeechSynthesisVoiceGenderMale -> "Male"
                    else -> ""
                }
                val quality = when (voice.quality) {
                    AVSpeechSynthesisVoiceQualityPremium -> TtsVoiceQuality.Premium
                    AVSpeechSynthesisVoiceQualityEnhanced -> TtsVoiceQuality.Enhanced
                    else -> TtsVoiceQuality.Default
                }
                TtsVoice(
                    id = voice.identifier,
                    name = voice.name,
                    shortName = voice.name,
                    language = langName,
                    locale = voice.language,
                    gender = gender,
                    providerId = LocalTtsProviderId,
                    providerName = IosTtsProviderName,
                    isLocal = true,
                    requiresNetwork = false,
                    quality = quality,
                )
            }
            .sortedWith(
                compareByDescending<TtsVoice> { it.quality.ordinal }
                    .thenBy { it.locale.lowercase() }
                    .thenBy { it.name.lowercase() },
            )
    }

    override fun speak(
        text: String,
        voiceId: String?,
        speed: Double,
        startOffset: Int,
        onWord: (charStart: Int, charEnd: Int) -> Unit,
        onCompleted: () -> Unit,
        onError: () -> Unit,
    ) {
        stopPreview()
        val safeOffset = startOffset.coerceIn(0, text.length)
        val remaining = text.substring(safeOffset)
        if (remaining.isBlank()) {
            stop()
            onCompleted()
            return
        }
        if (!ensureSession()) {
            stop()
            onError()
            return
        }
        generation++
        currentStartOffset = safeOffset
        playing = true
        paused = false
        onWordCallback = onWord
        onCompletedCallback = onCompleted
        mainSynthesizer.stopSpeakingAtBoundary(AVSpeechBoundary.AVSpeechBoundaryImmediate)
        val utterance = AVSpeechUtterance(string = remaining).apply {
            voice = resolveIosVoice(voiceId)
            rate = mapIosSpeechRate(
                speed = speed,
                minRate = AVSpeechUtteranceMinimumSpeechRate,
                defaultRate = AVSpeechUtteranceDefaultSpeechRate,
                maxRate = AVSpeechUtteranceMaximumSpeechRate,
            )
        }
        mainSynthesizer.speakUtterance(utterance)
    }

    override fun pause() {
        resumeMainAfterPreview = false
        if (!playing || paused) return
        paused = true
        playing = false
        mainSynthesizer.pauseSpeakingAtBoundary(AVSpeechBoundary.AVSpeechBoundaryImmediate)
    }

    override fun resume() {
        stopPreview()
        if (!paused || !ensureSession()) return
        paused = false
        playing = true
        mainSynthesizer.continueSpeaking()
    }

    override fun preview(voice: TtsVoice, sampleText: String, speed: Double, onDone: () -> Unit) {
        if (!ensureSession()) {
            onDone()
            return
        }
        val replacingPreview = onPreviewDoneCallback != null
        if (!replacingPreview) {
            resumeMainAfterPreview = playing
        }
        if (playing) {
            paused = true
            playing = false
            mainSynthesizer.pauseSpeakingAtBoundary(AVSpeechBoundary.AVSpeechBoundaryImmediate)
        }
        val expectedGen = ++previewGeneration
        onPreviewDoneCallback = {
            if (expectedGen == previewGeneration) {
                onPreviewDoneCallback = null
                val shouldResume = resumeMainAfterPreview
                resumeMainAfterPreview = false
                if (shouldResume && paused) {
                    paused = false
                    playing = true
                    mainSynthesizer.continueSpeaking()
                }
                onDone()
            }
        }
        previewSynthesizer.stopSpeakingAtBoundary(AVSpeechBoundary.AVSpeechBoundaryImmediate)
        val utterance = AVSpeechUtterance(string = sampleText).apply {
            this.voice = resolveIosVoice(voice.id)
            rate = mapIosSpeechRate(
                speed = speed,
                minRate = AVSpeechUtteranceMinimumSpeechRate,
                defaultRate = AVSpeechUtteranceDefaultSpeechRate,
                maxRate = AVSpeechUtteranceMaximumSpeechRate,
            )
        }
        previewSynthesizer.speakUtterance(utterance)
    }

    override fun stopPreview() {
        val hadPreview = onPreviewDoneCallback != null
        previewGeneration++
        onPreviewDoneCallback = null
        resumeMainAfterPreview = false
        if (hadPreview) {
            previewSynthesizer.stopSpeakingAtBoundary(AVSpeechBoundary.AVSpeechBoundaryImmediate)
        }
    }

    override fun stop() {
        resumeMainAfterPreview = false
        generation++
        playing = false
        paused = false
        currentStartOffset = 0
        onWordCallback = null
        onCompletedCallback = null
        mainSynthesizer.stopSpeakingAtBoundary(AVSpeechBoundary.AVSpeechBoundaryImmediate)
    }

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
        onExternalPauseCallback = null
        mainSynthesizer.delegate = null
        previewSynthesizer.delegate = null
        mainDelegate = null
        previewDelegate = null
        deactivateSession()
    }

    private fun handleMainWord(localStart: Int, localEnd: Int) {
        val expectedGen = generation
        val baseOffset = currentStartOffset
        dispatch_async(dispatch_get_main_queue()) {
            if (expectedGen == generation && playing) {
                onWordCallback?.invoke(baseOffset + localStart, baseOffset + localEnd)
            }
        }
    }

    private fun handleMainFinished() {
        val expectedGen = generation
        dispatch_async(dispatch_get_main_queue()) {
            if (expectedGen == generation && (playing || paused)) {
                playing = false
                paused = false
                val cb = onCompletedCallback
                onCompletedCallback = null
                cb?.invoke()
            }
        }
    }

    private fun handlePreviewFinished() {
        val expectedGen = previewGeneration
        dispatch_async(dispatch_get_main_queue()) {
            if (expectedGen == previewGeneration) {
                onPreviewDoneCallback?.invoke()
            }
        }
    }

    private fun ensureSession(): Boolean {
        if (!sessionActive) {
            if (!audioSession.configureForSpokenAudio() || !audioSession.setActive(true)) {
                return false
            }
            audioSession.observe(
                AudioSessionCallbacks(
                    onPause = {
                        resumeMainAfterPreview = false
                        stopPreview()
                        pause()
                        onExternalPauseCallback?.invoke()
                    },
                    onResume = {},
                ),
            )
            sessionActive = true
        } else if (!audioSession.setActive(true)) {
            return false
        }
        return true
    }

    private fun resolveIosVoice(voiceId: String?): AVSpeechSynthesisVoice? =
        voiceId?.let { AVSpeechSynthesisVoice.voiceWithIdentifier(it) }
}

private class SpeechDelegate(
    private val onRange: (Int, Int) -> Unit,
    private val onFinish: () -> Unit,
    private val onCancel: () -> Unit,
) : NSObject(), AVSpeechSynthesizerDelegateProtocol {

    override fun speechSynthesizer(
        synthesizer: AVSpeechSynthesizer,
        willSpeakRangeOfSpeechString: CValue<NSRange>,
        utterance: AVSpeechUtterance,
    ) {
        val (start, length) = willSpeakRangeOfSpeechString.useContents {
            location.toInt() to length.toInt()
        }
        onRange(start, start + length)
    }

    @ObjCSignatureOverride
    override fun speechSynthesizer(synthesizer: AVSpeechSynthesizer, didFinishSpeechUtterance: AVSpeechUtterance) {
        onFinish()
    }

    @ObjCSignatureOverride
    override fun speechSynthesizer(synthesizer: AVSpeechSynthesizer, didCancelSpeechUtterance: AVSpeechUtterance) {
        onCancel()
    }
}
