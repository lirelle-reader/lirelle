package app.tfdn.lirelle.feature.player.tts

import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.library.model.TtsVoice
import app.tfdn.lirelle.core.reader.cache.CachedBookKey
import okio.Path

/** Which synthesis engine drives the active TTS read-along session. */
enum class TtsSource {
    Server,
    Local,
}

/** Current playback status of a TTS read-along session. */
enum class TtsStatus {
    Loading,
    Playing,
    Paused,
    Error,
}

/** Word currently spoken inside the active block. */
data class TtsActiveWord(
    val index: Int,
    val word: String,
    val startSec: Double,
    val endSec: Double,
)

/** Request to start a TTS session on a specific book, chapter, and block. */
data class TtsStartRequest(
    val bookId: BookId,
    val fileId: FileId,
    val title: String,
    val coverUrl: String?,
    val chapterIndex: Int,
    val blockIndex: Int,
    val epubPath: Path? = null,
    val cacheKey: CachedBookKey? = null,
)

/** Immutable snapshot of the active TTS read-along session (shared by reader & mini-player). */
data class TtsSessionState(
    val bookId: BookId,
    val fileId: FileId,
    val title: String,
    val coverUrl: String?,
    val chapterIndex: Int,
    val blockIndex: Int,
    val blockCount: Int,
    val blockText: String,
    val status: TtsStatus,
    val activeWord: TtsActiveWord? = null,
    val speed: Double = 1.0,
    val providerId: String? = null,
    val voiceId: String? = null,
    val voiceName: String? = null,
    val voices: List<TtsVoice> = emptyList(),
    val voicesLoading: Boolean = false,
    val voicesError: Boolean = false,
    val previewingVoiceId: String? = null,
    val source: TtsSource = TtsSource.Server,
    val serverAvailable: Boolean = false,
    val localAvailable: Boolean = false,
    val bookLanguage: String? = null,
)
