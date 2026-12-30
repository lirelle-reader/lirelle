@file:OptIn(ExperimentalAtomicApi::class)

package app.tfdn.lirelle.core.reader.tts

import app.tfdn.lirelle.core.library.model.TtsChapterText
import app.tfdn.lirelle.core.reader.archive.EpubArchive
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okio.IOException
import okio.Path

/**
 * Extracts chapter blocks and OPF language metadata directly from an EPUB archive on disk.
 * Used by on-device TTS so playback continues seamlessly offline and after the reader screen closes.
 */
class LocalEpubChapterSource(
    private val epubPath: Path,
    private val io: CoroutineDispatcher = Dispatchers.Default,
) : AutoCloseable {

    private val mutex = Mutex()
    private val closed = AtomicBoolean(false)
    private val archiveRef = AtomicReference<EpubArchive?>(null)
    private var initialized = false
    private var spine: EpubSpine? = null

    /** Normalized primary language subtag from OPF `<dc:language>`, or null if absent or unreadable. */
    suspend fun language(): String? = withContext(io) {
        mutex.withLock { ensureLoaded()?.language }
    }

    /** Number of spine sections in the EPUB, or 0 if the archive could not be parsed. */
    suspend fun chapterCount(): Int = withContext(io) {
        mutex.withLock { ensureLoaded()?.sections?.size ?: 0 }
    }

    /**
     * Returns extracted spoken blocks for [chapterIndex], an empty block list for an image/divider
     * section, or null when [chapterIndex] is out of bounds or the archive cannot be opened.
     */
    suspend fun chapterText(chapterIndex: Int): TtsChapterText? = withContext(io) {
        mutex.withLock {
            val loaded = ensureLoaded() ?: return@withLock null
            val path = loaded.sections.getOrNull(chapterIndex) ?: return@withLock null
            val currentArchive = archiveRef.load() ?: return@withLock null
            val bytes = currentArchive.readEntry(path) ?: return@withLock TtsChapterText(chapterIndex, emptyList())
            val blocks = extractHtmlBlocks(bytes.decodeToString())
            TtsChapterText(chapterIndex = chapterIndex, blocks = blocks)
        }
    }

    override fun close() {
        closed.store(true)
        spine = null
        initialized = true
        archiveRef.exchange(null)?.let { runCatching { it.close() } }
    }

    private fun ensureLoaded(): EpubSpine? {
        if (closed.load()) return null
        if (initialized) return spine
        initialized = true
        val opened = openArchiveSafely()
        val parsed = opened?.let(::parseEpubSpine)
        if (opened != null && parsed == null) {
            runCatching { opened.close() }
        }
        return if (opened != null && parsed != null) {
            publishArchive(opened, parsed)
        } else {
            null
        }
    }

    private fun publishArchive(opened: EpubArchive, parsed: EpubSpine): EpubSpine? {
        val previous = archiveRef.exchange(opened)
        if (previous != null) runCatching { previous.close() }
        if (closed.load()) {
            archiveRef.exchange(null)?.let { runCatching { it.close() } }
            return null
        }
        spine = parsed
        return parsed
    }

    private fun openArchiveSafely(): EpubArchive? = try {
        EpubArchive(epubPath)
    } catch (_: IOException) {
        null
    } catch (_: RuntimeException) {
        null
    }
}
