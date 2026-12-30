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
import kotlinx.cinterop.objcPtr
import kotlinx.cinterop.useContents
import platform.AVFAudio.AVSpeechBoundary
import platform.AVFAudio.AVSpeechSynthesisMarker
import platform.AVFAudio.AVSpeechSynthesisMarkerMark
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
import platform.Foundation.localeIdentifier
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

    private var mainSynthesizer: AVSpeechSynthesizer? = null
    private var previewSynthesizer: AVSpeechSynthesizer? = null

    private var mainDelegate: SpeechDelegate? = null
    private var previewDelegate: SpeechDelegate? = null
    private var currentMainUtterance: AVSpeechUtterance? = null
    private var currentMainStarted = false
    private var currentVoiceId: String? = null
    private var currentPreviewUtterance: AVSpeechUtterance? = null
    private var generation = 0L
    private var previewGeneration = 0L
    private var nextMainSynthesizerId = 0L
    private var activeMainSynthesizerId = 0L
    private var currentStartOffset = 0
    private var playing = false
    private var paused = false
    private var sessionActive = false
    private var resumeMainAfterPreview = false

    private var onWordCallback: ((Int, Int) -> Unit)? = null
    private var onCompletedCallback: (() -> Unit)? = null
    private var onErrorCallback: (() -> Unit)? = null
    private var onExternalPauseCallback: (() -> Unit)? = null
    private var onPreviewDoneCallback: (() -> Unit)? = null

    override fun setOnExternalPause(listener: (() -> Unit)?) {
        onExternalPauseCallback = listener
    }

    override suspend fun isAvailable(): Boolean = AVSpeechSynthesisVoice.speechVoices().isNotEmpty()

    override suspend fun voices(online: Boolean): List<TtsVoice> {
        val currentLocale = NSLocale.currentLocale
        val preferredLocale = currentLocale.localeIdentifier.replace('_', '-').lowercase()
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
                    .thenBy { isLegacyAppleVoiceId(it.id) }
                    .thenByDescending { it.locale.replace('_', '-').lowercase() == preferredLocale }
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
        currentMainStarted = false
        playing = true
        paused = false
        onWordCallback = onWord
        onCompletedCallback = onCompleted
        onErrorCallback = onError
        val synthesizer = obtainMainSynthesizer(voiceId)
        val utterance = AVSpeechUtterance(string = remaining).apply {
            voice = resolveIosVoice(voiceId)
            rate = mapIosSpeechRate(
                speed = speed,
                minRate = AVSpeechUtteranceMinimumSpeechRate,
                defaultRate = AVSpeechUtteranceDefaultSpeechRate,
                maxRate = AVSpeechUtteranceMaximumSpeechRate,
            )
        }
        currentMainUtterance = utterance
        synthesizer.speakUtterance(utterance)
    }

    override fun pause() {
        resumeMainAfterPreview = false
        if (!playing || paused) return
        paused = true
        playing = false
        mainSynthesizer?.pauseSpeakingAtBoundary(AVSpeechBoundary.AVSpeechBoundaryImmediate)
    }

    override fun resume(): Boolean {
        stopPreview()
        val synthesizer = mainSynthesizer
        if (!paused || synthesizer == null || !ensureSession()) return false
        paused = false
        playing = true
        synthesizer.continueSpeaking()
        return true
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
            mainSynthesizer?.pauseSpeakingAtBoundary(AVSpeechBoundary.AVSpeechBoundaryImmediate)
        }
        resetPreviewSynthesizer()
        val expectedGen = ++previewGeneration
        onPreviewDoneCallback = {
            if (expectedGen == previewGeneration) {
                onPreviewDoneCallback = null
                currentPreviewUtterance = null
                val shouldResume = resumeMainAfterPreview
                resumeMainAfterPreview = false
                if (shouldResume && paused) {
                    paused = false
                    playing = true
                    mainSynthesizer?.continueSpeaking()
                }
                onDone()
            }
        }
        val delegate = SpeechDelegate(
            onStart = {},
            onRange = { _, _, _ -> },
            onFinish = { utterance -> handlePreviewFinished(utterance) },
            onCancel = {},
        ).also { previewDelegate = it }
        val synthesizer = AVSpeechSynthesizer().apply {
            usesApplicationAudioSession = true
            this.delegate = delegate
        }.also { previewSynthesizer = it }
        val utterance = AVSpeechUtterance(string = sampleText).apply {
            this.voice = resolveIosVoice(voice.id)
            rate = mapIosSpeechRate(
                speed = speed,
                minRate = AVSpeechUtteranceMinimumSpeechRate,
                defaultRate = AVSpeechUtteranceDefaultSpeechRate,
                maxRate = AVSpeechUtteranceMaximumSpeechRate,
            )
        }
        currentPreviewUtterance = utterance
        synthesizer.speakUtterance(utterance)
    }

    override fun stopPreview() {
        val hadPreview = onPreviewDoneCallback != null || previewSynthesizer != null
        previewGeneration++
        onPreviewDoneCallback = null
        resumeMainAfterPreview = false
        if (hadPreview) {
            resetPreviewSynthesizer()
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
        onErrorCallback = null
        resetMainSynthesizer()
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
        deactivateSession()
    }

    private fun obtainMainSynthesizer(voiceId: String?): AVSpeechSynthesizer {
        val existing = mainSynthesizer
        val needsFresh = existing == null ||
            currentVoiceId != voiceId ||
            existing.speaking ||
            existing.paused
        if (!needsFresh) return existing
        resetMainSynthesizer()
        val synthId = ++nextMainSynthesizerId
        activeMainSynthesizerId = synthId
        val delegate = SpeechDelegate(
            onStart = { utterance -> handleMainStarted(synthId, utterance) },
            onRange = { utterance, start, end -> handleMainWord(synthId, utterance, start, end) },
            onFinish = { utterance -> handleMainFinished(synthId, utterance) },
            onCancel = {},
        ).also { mainDelegate = it }
        currentVoiceId = voiceId
        return AVSpeechSynthesizer().apply {
            usesApplicationAudioSession = true
            this.delegate = delegate
        }.also { mainSynthesizer = it }
    }

    private fun resetMainSynthesizer() {
        val old = mainSynthesizer
        mainSynthesizer = null
        mainDelegate = null
        currentMainUtterance = null
        currentMainStarted = false
        currentVoiceId = null
        activeMainSynthesizerId = 0L
        old?.delegate = null
        old?.stopSpeakingAtBoundary(AVSpeechBoundary.AVSpeechBoundaryImmediate)
    }

    private fun resetPreviewSynthesizer() {
        val old = previewSynthesizer
        previewSynthesizer = null
        previewDelegate = null
        currentPreviewUtterance = null
        old?.delegate = null
        old?.stopSpeakingAtBoundary(AVSpeechBoundary.AVSpeechBoundaryImmediate)
    }

    private fun isCurrentMainUtterance(synthId: Long, expectedGen: Long, utterance: AVSpeechUtterance): Boolean =
        synthId == activeMainSynthesizerId &&
            expectedGen == generation &&
            sameUtterance(utterance, currentMainUtterance)

    private fun handleMainStarted(synthId: Long, utterance: AVSpeechUtterance) {
        val expectedGen = generation
        dispatch_async(dispatch_get_main_queue()) {
            if (isCurrentMainUtterance(synthId, expectedGen, utterance)) {
                currentMainStarted = true
            }
        }
    }

    private fun handleMainWord(synthId: Long, utterance: AVSpeechUtterance, localStart: Int, localEnd: Int) {
        val expectedGen = generation
        val baseOffset = currentStartOffset
        dispatch_async(dispatch_get_main_queue()) {
            if (isCurrentMainUtterance(synthId, expectedGen, utterance) && playing) {
                currentMainStarted = true
                onWordCallback?.invoke(baseOffset + localStart, baseOffset + localEnd)
            }
        }
    }

    private fun handleMainFinished(synthId: Long, utterance: AVSpeechUtterance) {
        val expectedGen = generation
        dispatch_async(dispatch_get_main_queue()) {
            val isCurrent = isCurrentMainUtterance(synthId, expectedGen, utterance)
            if (isCurrent && (playing || paused)) {
                val started = currentMainStarted
                currentMainUtterance = null
                currentMainStarted = false
                playing = false
                paused = false
                if (started) {
                    val cb = onCompletedCallback
                    onCompletedCallback = null
                    onErrorCallback = null
                    cb?.invoke()
                } else {
                    val err = onErrorCallback
                    onCompletedCallback = null
                    onErrorCallback = null
                    resetMainSynthesizer()
                    err?.invoke()
                }
            }
        }
    }

    private fun handlePreviewFinished(utterance: AVSpeechUtterance) {
        val expectedGen = previewGeneration
        dispatch_async(dispatch_get_main_queue()) {
            if (expectedGen == previewGeneration && sameUtterance(utterance, currentPreviewUtterance)) {
                onPreviewDoneCallback?.invoke()
            }
        }
    }

    private fun ensureSession(): Boolean {
        if (!sessionActive) {
            if (!audioSession.configureForSpokenAudio() || !audioSession.setActive(true)) {
                return false
            }
            sessionActive = true
        } else if (!audioSession.setActive(true)) {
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
        return true
    }

    private fun resolveIosVoice(voiceId: String?): AVSpeechSynthesisVoice? =
        voiceId?.let { AVSpeechSynthesisVoice.voiceWithIdentifier(it) }
}

/**
 * Compares two [AVSpeechUtterance] references by underlying Objective-C pointer identity.
 * Kotlin/Native wraps Objective-C objects passed back through delegate callbacks in fresh
 * Kotlin wrapper instances, so Kotlin `===` evaluates to `false` even for the same utterance.
 */
internal fun sameUtterance(a: AVSpeechUtterance?, b: AVSpeechUtterance?): Boolean =
    a != null && b != null && a.objcPtr() == b.objcPtr()

private fun isLegacyAppleVoiceId(id: String): Boolean =
    id.contains(".eloquence.", ignoreCase = true) || id.contains(".speech.synthesis.voice.", ignoreCase = true)

internal class SpeechDelegate(
    private val onStart: (AVSpeechUtterance) -> Unit,
    private val onRange: (AVSpeechUtterance, Int, Int) -> Unit,
    private val onFinish: (AVSpeechUtterance) -> Unit,
    private val onCancel: (AVSpeechUtterance) -> Unit,
) : NSObject(), AVSpeechSynthesizerDelegateProtocol {

    @ObjCSignatureOverride
    override fun speechSynthesizer(synthesizer: AVSpeechSynthesizer, didStartSpeechUtterance: AVSpeechUtterance) {
        onStart(didStartSpeechUtterance)
    }

    override fun speechSynthesizer(
        synthesizer: AVSpeechSynthesizer,
        willSpeakRangeOfSpeechString: CValue<NSRange>,
        utterance: AVSpeechUtterance,
    ) {
        val (start, length) = willSpeakRangeOfSpeechString.useContents {
            location.toInt() to length.toInt()
        }
        if (length > 0) {
            onRange(utterance, start, start + length)
        }
    }

    override fun speechSynthesizer(
        synthesizer: AVSpeechSynthesizer,
        willSpeakMarker: AVSpeechSynthesisMarker,
        utterance: AVSpeechUtterance,
    ) {
        if (willSpeakMarker.mark == AVSpeechSynthesisMarkerMark.AVSpeechSynthesisMarkerMarkWord) {
            val (start, length) = willSpeakMarker.textRange.useContents {
                location.toInt() to length.toInt()
            }
            if (length > 0) {
                onRange(utterance, start, start + length)
            }
        }
    }

    @ObjCSignatureOverride
    override fun speechSynthesizer(synthesizer: AVSpeechSynthesizer, didFinishSpeechUtterance: AVSpeechUtterance) {
        onFinish(didFinishSpeechUtterance)
    }

    @ObjCSignatureOverride
    override fun speechSynthesizer(synthesizer: AVSpeechSynthesizer, didCancelSpeechUtterance: AVSpeechUtterance) {
        onCancel(didCancelSpeechUtterance)
    }
}
