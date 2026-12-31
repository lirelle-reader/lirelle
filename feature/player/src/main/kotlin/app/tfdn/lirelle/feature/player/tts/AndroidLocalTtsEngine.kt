package app.tfdn.lirelle.feature.player.tts

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import androidx.core.content.ContextCompat
import app.tfdn.lirelle.core.library.model.TtsVoice
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

private const val InitTimeoutMillis = 5_000L
private const val MainUtterancePrefix = "lirelle_tts_main_"
private const val PreviewUtterancePrefix = "lirelle_tts_preview_"
private const val DefaultMaxSpeechLength = 4_000

/**
 * Android `TextToSpeech`-backed [LocalTtsEngine] with real-time `onRangeStart` word tracking,
 * sentence-boundary chunking for long blocks, audio focus + becoming-noisy handling, and
 * offset-preserving pause/resume.
 */
@Suppress("TooManyFunctions") // Implements LocalTtsEngine plus UtteranceProgressListener callbacks.
internal class AndroidLocalTtsEngine(
    private val context: Context,
) : LocalTtsEngine {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val focus = AndroidSpeechFocus(context) { handleExternalPause() }
    private var tts: TextToSpeech? = null
    private var initDeferred: CompletableDeferred<Boolean>? = null

    private var generation = 0L
    private var previewGeneration = 0L
    private var playing = false
    private var resumeMainAfterPreview = false

    private var currentText = ""
    private var currentVoiceId: String? = null
    private var currentVoiceRequiresNetwork = false
    private var currentSpeed = 1.0
    private var lastCharStart = 0
    private var activeChunks: List<TextChunk> = emptyList()
    private val chunkOffsets = mutableMapOf<String, Int>()
    private var finalUtteranceId: String? = null

    private var onWordCallback: ((Int, Int) -> Unit)? = null
    private var onCompletedCallback: (() -> Unit)? = null
    private var onErrorCallback: (() -> Unit)? = null
    private var onExternalPauseCallback: (() -> Unit)? = null
    private var onPreviewDoneCallback: (() -> Unit)? = null

    override fun setOnExternalPause(listener: (() -> Unit)?) {
        onExternalPauseCallback = listener
    }

    override suspend fun isAvailable(): Boolean = ensureReady() != null

    override suspend fun voices(online: Boolean): List<TtsVoice> {
        val engine = ensureReady() ?: return emptyList()
        val rawVoices = runCatching { engine.voices }.getOrNull().orEmpty()
        val descriptors = rawVoices.map { voice ->
            val locale = voice.locale
            val notInstalled = voice.features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) == true
            AndroidVoiceDescriptor(
                id = voice.name,
                language = locale.displayLanguage.replaceFirstChar { it.titlecase() },
                localeTag = locale.toLanguageTag(),
                displayCountry = locale.displayCountry,
                qualityScore = voice.quality,
                requiresNetwork = voice.isNetworkConnectionRequired,
                notInstalled = notInstalled,
                features = voice.features.orEmpty(),
            )
        }
        return mapAndroidVoices(descriptors, online = online)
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
        currentText = text
        currentVoiceId = voiceId
        currentSpeed = speed
        lastCharStart = startOffset.coerceIn(0, text.length)
        onWordCallback = onWord
        onCompletedCallback = onCompleted
        onErrorCallback = onError
        speakFromOffset(lastCharStart)
    }

    override fun pause() {
        resumeMainAfterPreview = false
        if (!playing) return
        playing = false
        generation++
        chunkOffsets.clear()
        finalUtteranceId = null
        focus.release()
        tts?.stop()
    }

    override fun resume(): Boolean {
        stopPreview()
        if (playing || currentText.isEmpty()) return playing
        val offset = if (lastCharStart >= currentText.length) 0 else lastCharStart
        speakFromOffset(offset)
        return playing
    }

    override fun preview(voice: TtsVoice, sampleText: String, speed: Double, onDone: () -> Unit) {
        val engine = tts ?: run {
            onDone()
            return
        }
        val replacingPreview = onPreviewDoneCallback != null
        if (!replacingPreview) {
            resumeMainAfterPreview = playing
        }
        if (playing) {
            playing = false
            generation++
            chunkOffsets.clear()
            finalUtteranceId = null
            engine.stop()
        }
        if (!focus.acquire()) {
            val shouldResume = resumeMainAfterPreview
            resumeMainAfterPreview = false
            if (shouldResume) {
                onExternalPauseCallback?.invoke()
            }
            onDone()
            return
        }
        val gen = ++previewGeneration
        onPreviewDoneCallback = {
            if (gen == previewGeneration) {
                onPreviewDoneCallback = null
                val shouldResume = resumeMainAfterPreview
                resumeMainAfterPreview = false
                if (shouldResume) {
                    speakFromOffset(lastCharStart)
                } else if (!playing) {
                    focus.release()
                }
                onDone()
            }
        }
        applyVoiceAndRate(engine, voice.id, speed)
        val utteranceId = "$PreviewUtterancePrefix$gen"
        val result = engine.speak(sampleText, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        if (result != TextToSpeech.SUCCESS) {
            finishPreview(gen)
        }
    }

    override fun stopPreview() {
        val hadPreview = onPreviewDoneCallback != null
        previewGeneration++
        onPreviewDoneCallback = null
        resumeMainAfterPreview = false
        if (hadPreview) {
            tts?.stop()
            if (!playing) {
                focus.release()
            }
        }
    }

    override fun stop() {
        resumeMainAfterPreview = false
        playing = false
        generation++
        chunkOffsets.clear()
        finalUtteranceId = null
        currentText = ""
        currentVoiceRequiresNetwork = false
        lastCharStart = 0
        onWordCallback = null
        onCompletedCallback = null
        onErrorCallback = null
        focus.release()
        tts?.stop()
    }

    override fun release() {
        stopPreview()
        stop()
        onExternalPauseCallback = null
        tts?.shutdown()
        tts = null
        initDeferred = null
    }

    private fun speakFromOffset(startOffset: Int) {
        val engine = tts ?: run {
            onErrorCallback?.invoke()
            return
        }
        val remaining = currentText.substring(startOffset.coerceIn(0, currentText.length))
        if (remaining.isBlank()) {
            generation++
            playing = false
            chunkOffsets.clear()
            finalUtteranceId = null
            focus.release()
            tts?.stop()
            onCompletedCallback?.invoke()
            return
        }
        if (!focus.acquire()) {
            onExternalPauseCallback?.invoke()
            return
        }
        val gen = ++generation
        playing = true
        chunkOffsets.clear()
        currentVoiceRequiresNetwork = applyVoiceAndRate(engine, currentVoiceId, currentSpeed)
        val maxLen = TextToSpeech.getMaxSpeechInputLength().takeIf { it > 0 } ?: DefaultMaxSpeechLength
        activeChunks = splitForMaxLength(remaining, maxLen)
        var lastId: String? = null
        activeChunks.forEachIndexed { idx, chunk ->
            val utteranceId = "${MainUtterancePrefix}${gen}_$idx"
            chunkOffsets[utteranceId] = startOffset + chunk.startOffset
            val queueMode = if (idx == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            val result = engine.speak(chunk.text, queueMode, null, utteranceId)
            if (result != TextToSpeech.SUCCESS) {
                playing = false
                chunkOffsets.clear()
                finalUtteranceId = null
                engine.stop()
                focus.release()
                onErrorCallback?.invoke()
                return
            }
            lastId = utteranceId
        }
        finalUtteranceId = lastId
    }

    private fun applyVoiceAndRate(engine: TextToSpeech, voiceId: String?, speed: Double): Boolean {
        val targetVoice: Voice? = if (voiceId != null) {
            runCatching { engine.voices?.firstOrNull { it.name == voiceId } }.getOrNull()
        } else {
            runCatching { engine.defaultVoice }.getOrNull()
        }
        if (targetVoice != null) {
            engine.voice = targetVoice
        }
        engine.setSpeechRate(speed.toFloat())
        return targetVoice?.isNetworkConnectionRequired == true
    }

    private fun handleExternalPause() {
        if (!playing && onPreviewDoneCallback == null) return
        stopPreview()
        pause()
        onExternalPauseCallback?.invoke()
    }

    private fun finishPreview(expectedGen: Long) {
        mainHandler.post {
            if (expectedGen == previewGeneration) {
                onPreviewDoneCallback?.invoke()
            }
        }
    }

    private suspend fun ensureReady(): TextToSpeech? {
        val existing = initDeferred
        if (existing != null) {
            return awaitReady(existing)
        }
        val deferred = CompletableDeferred<Boolean>()
        initDeferred = deferred
        mainHandler.post {
            val instance = runCatching {
                TextToSpeech(context.applicationContext) { status ->
                    if (status == TextToSpeech.SUCCESS && initDeferred === deferred) {
                        configureListener(tts)
                        deferred.complete(true)
                    } else {
                        deferred.complete(false)
                    }
                }
            }.getOrNull()
            when {
                instance == null -> deferred.complete(false)
                initDeferred === deferred -> tts = instance
                else -> {
                    instance.shutdown()
                    deferred.complete(false)
                }
            }
        }
        return awaitReady(deferred)
    }

    private suspend fun awaitReady(deferred: CompletableDeferred<Boolean>): TextToSpeech? {
        val ready = withTimeoutOrNull(InitTimeoutMillis) { deferred.await() } == true
        if (!ready && initDeferred === deferred) {
            initDeferred = null
            tts?.shutdown()
            tts = null
        }
        return if (ready && initDeferred === deferred) tts else null
    }

    private fun configureListener(engine: TextToSpeech?) {
        engine ?: return
        engine.setOnUtteranceProgressListener(
            object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) = Unit

                override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
                    val id = utteranceId ?: return
                    if (!id.startsWith(MainUtterancePrefix)) return
                    mainHandler.post {
                        val base = chunkOffsets[id] ?: return@post
                        if (!playing || currentVoiceRequiresNetwork) return@post
                        val absStart = base + start
                        val absEnd = base + end
                        lastCharStart = absStart
                        onWordCallback?.invoke(absStart, absEnd)
                    }
                }

                override fun onDone(utteranceId: String?) {
                    val id = utteranceId ?: return
                    if (id.startsWith(PreviewUtterancePrefix)) {
                        val gen = id.removePrefix(PreviewUtterancePrefix).toLongOrNull() ?: return
                        finishPreview(gen)
                        return
                    }
                    if (!id.startsWith(MainUtterancePrefix)) return
                    mainHandler.post {
                        if (id == finalUtteranceId && playing) {
                            playing = false
                            chunkOffsets.clear()
                            finalUtteranceId = null
                            focus.release()
                            onCompletedCallback?.invoke()
                        }
                    }
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) = handleError(utteranceId)

                override fun onError(utteranceId: String?, errorCode: Int) = handleError(utteranceId)

                private fun handleError(utteranceId: String?) {
                    val id = utteranceId ?: return
                    if (id.startsWith(PreviewUtterancePrefix)) {
                        val gen = id.removePrefix(PreviewUtterancePrefix).toLongOrNull() ?: return
                        finishPreview(gen)
                        return
                    }
                    if (!id.startsWith(MainUtterancePrefix)) return
                    mainHandler.post {
                        val expectedPrefix = "$MainUtterancePrefix${generation}_"
                        if (id.startsWith(expectedPrefix) && playing) {
                            playing = false
                            chunkOffsets.clear()
                            finalUtteranceId = null
                            focus.release()
                            onErrorCallback?.invoke()
                        }
                    }
                }
            },
        )
    }
}

/** Manages speech `AudioFocusRequest` and `ACTION_AUDIO_BECOMING_NOISY` receiver for Android local TTS. */
private class AndroidSpeechFocus(
    private val context: Context,
    private val onLoss: () -> Unit,
) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var focusRequest: AudioFocusRequest? = null
    private var noisyRegistered = false

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                onLoss()
            }
        }
    }

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
            onLoss()
        }
    }

    fun acquire(): Boolean {
        val manager = audioManager ?: return true
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        val request = focusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attrs)
            .setOnAudioFocusChangeListener(focusListener)
            .build()
            .also { focusRequest = it }
        val granted = manager.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        if (granted && !noisyRegistered) {
            val filter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
            ContextCompat.registerReceiver(context, noisyReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            noisyRegistered = true
        }
        return granted
    }

    fun release() {
        if (noisyRegistered) {
            runCatching { context.unregisterReceiver(noisyReceiver) }
            noisyRegistered = false
        }
        focusRequest?.let { audioManager?.abandonAudioFocusRequest(it) }
    }
}
