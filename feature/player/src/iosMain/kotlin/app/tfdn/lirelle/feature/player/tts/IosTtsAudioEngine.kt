@file:OptIn(ExperimentalForeignApi::class)

package app.tfdn.lirelle.feature.player.tts

import app.tfdn.lirelle.core.audio.playback.AudioSessionCallbacks
import app.tfdn.lirelle.core.audio.playback.IosAudioSession
import app.tfdn.lirelle.core.audio.playback.IosNowPlaying
import app.tfdn.lirelle.core.audio.playback.NowPlayingMetadata
import app.tfdn.lirelle.core.audio.playback.RemoteCommandHandlers
import app.tfdn.lirelle.core.library.model.TtsVoice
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
import platform.Foundation.autoupdatingCurrentLocale
import platform.Foundation.languageCode
import platform.Foundation.localizedStringForLanguageCode
import platform.darwin.NSObject

internal const val IosTtsProviderId = "apple-avspeech"
internal const val IosTtsMinSpeed = 0.5
internal const val IosTtsDefaultSpeed = 1.0
internal const val IosTtsMaxSpeed = 3.0
internal const val IosTtsMinPitch = 0.5f
internal const val IosTtsDefaultPitch = 1.0f
internal const val IosTtsMaxPitch = 2.0f

private const val QualityRankPremium = 3
private const val QualityRankEnhanced = 2
private const val QualityRankDefault = 1

/**
 * Maps Lirelle's TTS speed (`0.5..3.0`, default `1.0`) onto `AVSpeechUtterance.rate`.
 * Guarantees `1.0` maps exactly to [defaultRate] (`AVSpeechUtteranceDefaultSpeechRate`) and
 * `3.0` maps to [maxRate] (`AVSpeechUtteranceMaximumSpeechRate`) while keeping `0.5` well above
 * `AVSpeechUtteranceMinimumSpeechRate` so speech stays intelligible.
 */
internal fun mapSpeedToAvRate(
    speed: Double,
    minRate: Float = AVSpeechUtteranceMinimumSpeechRate,
    defaultRate: Float = AVSpeechUtteranceDefaultSpeechRate,
    maxRate: Float = AVSpeechUtteranceMaximumSpeechRate,
): Float {
    val clamped = speed.coerceIn(IosTtsMinSpeed, IosTtsMaxSpeed)
    val mapped = if (clamped <= IosTtsDefaultSpeed) {
        val fraction = (clamped / IosTtsDefaultSpeed).toFloat()
        minRate + (defaultRate - minRate) * fraction
    } else {
        val fraction = ((clamped - IosTtsDefaultSpeed) / (IosTtsMaxSpeed - IosTtsDefaultSpeed)).toFloat()
        defaultRate + (maxRate - defaultRate) * fraction
    }
    return mapped.coerceIn(minRate, maxRate)
}

/** Utterance parameters for [IosSpeechEngine.speak] and [IosSpeechEngine.speakPreview]. */
internal data class IosSpeechRequest(
    val text: String,
    val voiceId: String?,
    val rate: Float,
    val pitch: Float,
)

/** Lifecycle callbacks for an active [IosSpeechEngine.speak] utterance. */
internal data class IosSpeechCallbacks(
    val onWord: (charStart: Int, charLength: Int) -> Unit,
    val onCompleted: () -> Unit,
    val onCancelled: () -> Unit,
)

/**
 * Abstraction over Apple's `AVSpeechSynthesizer`, `IosAudioSession`, and `IosNowPlaying` so
 * [IosTtsController] can be unit-tested deterministically without live audio hardware.
 */
internal interface IosSpeechEngine {
    fun availableVoices(): List<TtsVoice>

    fun deviceLanguageCode(): String

    fun speak(request: IosSpeechRequest, callbacks: IosSpeechCallbacks)

    fun speakPreview(request: IosSpeechRequest, onDone: () -> Unit)

    fun stopPreview()

    fun pause()

    fun resume()

    fun stop()

    fun activateSession(callbacks: AudioSessionCallbacks, remoteHandlers: RemoteCommandHandlers)

    fun updateNowPlaying(metadata: NowPlayingMetadata)

    fun deactivateSession()

    fun release()
}

/** Production [IosSpeechEngine] backed by `AVSpeechSynthesizer`, [IosAudioSession], and [IosNowPlaying]. */
@Suppress("TooManyFunctions")
internal class DefaultIosSpeechEngine(
    private val audioSession: IosAudioSession = IosAudioSession(),
    private val nowPlaying: IosNowPlaying = IosNowPlaying(),
) : IosSpeechEngine {

    private var mainSynthesizer: AVSpeechSynthesizer? = null
    private var previewSynthesizer: AVSpeechSynthesizer? = null
    private var mainDelegate: SpeechDelegate? = null
    private var previewDelegate: PreviewDelegate? = null
    private var currentUtterance: AVSpeechUtterance? = null
    private var previewUtterance: AVSpeechUtterance? = null
    private var resumeMainAfterPreview = false

    private fun ensureMainSynthesizer(): AVSpeechSynthesizer {
        mainSynthesizer?.let { return it }
        val delegate = SpeechDelegate(
            isCurrent = { it === currentUtterance },
            onWord = { start, length -> wordCallback?.invoke(start, length) },
            onCompleted = {
                currentUtterance = null
                completedCallback?.invoke()
            },
            onCancelled = {
                currentUtterance = null
                cancelledCallback?.invoke()
            },
        )
        mainDelegate = delegate
        return AVSpeechSynthesizer().also { synth ->
            synth.delegate = delegate
            mainSynthesizer = synth
        }
    }

    private fun ensurePreviewSynthesizer(): AVSpeechSynthesizer {
        previewSynthesizer?.let { return it }
        val delegate = PreviewDelegate(
            isCurrent = { it === previewUtterance },
            onDone = { finishPreview() },
        )
        previewDelegate = delegate
        return AVSpeechSynthesizer().also { synth ->
            synth.delegate = delegate
            previewSynthesizer = synth
        }
    }

    private var wordCallback: ((Int, Int) -> Unit)? = null
    private var completedCallback: (() -> Unit)? = null
    private var cancelledCallback: (() -> Unit)? = null
    private var previewDoneCallback: (() -> Unit)? = null

    override fun availableVoices(): List<TtsVoice> {
        val currentLocale = NSLocale.autoupdatingCurrentLocale
        val deviceLang = currentLocale.languageCode.lowercase()
        val rawVoices = AVSpeechSynthesisVoice.speechVoices().filterIsInstance<AVSpeechSynthesisVoice>()
        return rawVoices
            .sortedWith(
                compareByDescending<AVSpeechSynthesisVoice> {
                    it.language.lowercase().startsWith(deviceLang)
                }.thenByDescending { voiceQualityRank(it.quality) }
                    .thenBy { it.language.lowercase() }
                    .thenBy { it.name.lowercase() },
            )
            .map { voice ->
                val langCode = voice.language.substringBefore('-').substringBefore('_')
                val displayLang = currentLocale.localizedStringForLanguageCode(langCode)
                    ?.replaceFirstChar { it.uppercase() }
                    ?: voice.language
                TtsVoice(
                    id = voice.identifier,
                    name = voice.name,
                    shortName = voice.name,
                    language = displayLang,
                    locale = voice.language,
                    gender = voiceGenderLabel(voice.gender),
                    providerId = IosTtsProviderId,
                    providerName = voiceQualityLabel(voice.quality),
                )
            }
    }

    override fun deviceLanguageCode(): String = NSLocale.autoupdatingCurrentLocale.languageCode.lowercase()

    override fun speak(request: IosSpeechRequest, callbacks: IosSpeechCallbacks) {
        resumeMainAfterPreview = false
        val synth = ensureMainSynthesizer()
        currentUtterance = null
        synth.stopSpeakingAtBoundary(AVSpeechBoundary.AVSpeechBoundaryImmediate)

        wordCallback = callbacks.onWord
        completedCallback = callbacks.onCompleted
        cancelledCallback = callbacks.onCancelled

        val utterance = AVSpeechUtterance.speechUtteranceWithString(request.text).apply {
            this.rate = request.rate.coerceIn(AVSpeechUtteranceMinimumSpeechRate, AVSpeechUtteranceMaximumSpeechRate)
            this.pitchMultiplier = request.pitch.coerceIn(IosTtsMinPitch, IosTtsMaxPitch)
            this.voice = resolveAvVoice(request.voiceId)
        }
        currentUtterance = utterance
        synth.speakUtterance(utterance)
    }

    override fun speakPreview(request: IosSpeechRequest, onDone: () -> Unit) {
        val replacingPreview = previewUtterance != null
        previewUtterance = null
        previewSynthesizer?.stopSpeakingAtBoundary(AVSpeechBoundary.AVSpeechBoundaryImmediate)
        if (!replacingPreview) {
            val main = mainSynthesizer
            resumeMainAfterPreview = main != null && main.speaking && !main.paused
        }
        if (resumeMainAfterPreview) {
            mainSynthesizer?.pauseSpeakingAtBoundary(AVSpeechBoundary.AVSpeechBoundaryImmediate)
        }
        previewDoneCallback = onDone
        val synth = ensurePreviewSynthesizer()
        val utterance = AVSpeechUtterance.speechUtteranceWithString(request.text).apply {
            this.rate = request.rate.coerceIn(AVSpeechUtteranceMinimumSpeechRate, AVSpeechUtteranceMaximumSpeechRate)
            this.pitchMultiplier = request.pitch.coerceIn(IosTtsMinPitch, IosTtsMaxPitch)
            this.voice = resolveAvVoice(request.voiceId)
        }
        previewUtterance = utterance
        synth.speakUtterance(utterance)
    }

    override fun stopPreview() {
        previewUtterance = null
        previewDoneCallback = null
        previewSynthesizer?.stopSpeakingAtBoundary(AVSpeechBoundary.AVSpeechBoundaryImmediate)
        resumeMainAfterPreview = false
    }

    override fun pause() {
        resumeMainAfterPreview = false
        mainSynthesizer?.pauseSpeakingAtBoundary(AVSpeechBoundary.AVSpeechBoundaryImmediate)
    }

    override fun resume() {
        audioSession.setActive(true)
        mainSynthesizer?.continueSpeaking()
    }

    override fun stop() {
        resumeMainAfterPreview = false
        currentUtterance = null
        wordCallback = null
        completedCallback = null
        cancelledCallback = null
        mainSynthesizer?.stopSpeakingAtBoundary(AVSpeechBoundary.AVSpeechBoundaryImmediate)
    }

    override fun activateSession(callbacks: AudioSessionCallbacks, remoteHandlers: RemoteCommandHandlers) {
        audioSession.configureForSpokenAudio()
        audioSession.setActive(true)
        audioSession.observe(callbacks)
        nowPlaying.bindCommands(remoteHandlers)
    }

    override fun updateNowPlaying(metadata: NowPlayingMetadata) {
        nowPlaying.update(metadata)
    }

    override fun deactivateSession() {
        nowPlaying.clear()
        nowPlaying.unbindCommands()
        audioSession.stopObserving()
        audioSession.setActive(false)
    }

    override fun release() {
        stopPreview()
        stop()
        deactivateSession()
        mainSynthesizer?.delegate = null
        mainSynthesizer = null
        mainDelegate = null
        previewSynthesizer?.delegate = null
        previewSynthesizer = null
        previewDelegate = null
    }

    private fun finishPreview() {
        previewUtterance = null
        val done = previewDoneCallback
        previewDoneCallback = null
        val shouldResume = resumeMainAfterPreview
        resumeMainAfterPreview = false
        if (shouldResume) {
            mainSynthesizer?.continueSpeaking()
        }
        done?.invoke()
    }

    private fun resolveAvVoice(voiceId: String?): AVSpeechSynthesisVoice? {
        if (!voiceId.isNullOrBlank()) {
            AVSpeechSynthesisVoice.voiceWithIdentifier(voiceId)?.let { return it }
        }
        val lang = NSLocale.autoupdatingCurrentLocale.languageCode
        return AVSpeechSynthesisVoice.voiceWithLanguage(lang)
    }
}

private class SpeechDelegate(
    private val isCurrent: (AVSpeechUtterance) -> Boolean,
    private val onWord: (Int, Int) -> Unit,
    private val onCompleted: () -> Unit,
    private val onCancelled: () -> Unit,
) : NSObject(), AVSpeechSynthesizerDelegateProtocol {

    override fun speechSynthesizer(
        synthesizer: AVSpeechSynthesizer,
        willSpeakRangeOfSpeechString: CValue<NSRange>,
        utterance: AVSpeechUtterance,
    ) {
        if (!isCurrent(utterance)) return
        val (start, length) = willSpeakRangeOfSpeechString.useContents { location.toInt() to length.toInt() }
        onWord(start, length)
    }

    @ObjCSignatureOverride
    override fun speechSynthesizer(
        synthesizer: AVSpeechSynthesizer,
        didFinishSpeechUtterance: AVSpeechUtterance,
    ) {
        if (!isCurrent(didFinishSpeechUtterance)) return
        onCompleted()
    }

    @ObjCSignatureOverride
    override fun speechSynthesizer(
        synthesizer: AVSpeechSynthesizer,
        didCancelSpeechUtterance: AVSpeechUtterance,
    ) {
        if (!isCurrent(didCancelSpeechUtterance)) return
        onCancelled()
    }
}

private class PreviewDelegate(
    private val isCurrent: (AVSpeechUtterance) -> Boolean,
    private val onDone: () -> Unit,
) : NSObject(), AVSpeechSynthesizerDelegateProtocol {

    @ObjCSignatureOverride
    override fun speechSynthesizer(
        synthesizer: AVSpeechSynthesizer,
        didFinishSpeechUtterance: AVSpeechUtterance,
    ) {
        if (!isCurrent(didFinishSpeechUtterance)) return
        onDone()
    }

    @ObjCSignatureOverride
    override fun speechSynthesizer(
        synthesizer: AVSpeechSynthesizer,
        didCancelSpeechUtterance: AVSpeechUtterance,
    ) {
        if (!isCurrent(didCancelSpeechUtterance)) return
        onDone()
    }
}

private fun voiceQualityRank(quality: Long): Int = when (quality) {
    AVSpeechSynthesisVoiceQualityPremium -> QualityRankPremium
    AVSpeechSynthesisVoiceQualityEnhanced -> QualityRankEnhanced
    else -> QualityRankDefault
}

private fun voiceQualityLabel(quality: Long): String = when (quality) {
    AVSpeechSynthesisVoiceQualityPremium -> "Premium"
    AVSpeechSynthesisVoiceQualityEnhanced -> "Enhanced"
    else -> "Apple"
}

private fun voiceGenderLabel(gender: AVSpeechSynthesisVoiceGender): String = when (gender) {
    AVSpeechSynthesisVoiceGender.AVSpeechSynthesisVoiceGenderFemale -> "Female"
    AVSpeechSynthesisVoiceGender.AVSpeechSynthesisVoiceGenderMale -> "Male"
    else -> ""
}
