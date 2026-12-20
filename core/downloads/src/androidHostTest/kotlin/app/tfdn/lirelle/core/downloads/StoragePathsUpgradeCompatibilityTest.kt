package app.tfdn.lirelle.core.downloads

import app.tfdn.lirelle.core.audio.narration.FileReadAlongMapStore
import app.tfdn.lirelle.core.audio.narration.readAlongMapFrom
import app.tfdn.lirelle.core.downloads.engine.MemoryRegistry
import app.tfdn.lirelle.core.downloads.engine.Recorded
import app.tfdn.lirelle.core.downloads.engine.pageFiles
import app.tfdn.lirelle.core.downloads.model.DownloadFormat
import app.tfdn.lirelle.core.downloads.model.DownloadedBook
import app.tfdn.lirelle.core.downloads.model.FileKind
import app.tfdn.lirelle.core.downloads.model.FileSource
import app.tfdn.lirelle.core.downloads.model.FormatRecord
import app.tfdn.lirelle.core.downloads.model.FormatState
import app.tfdn.lirelle.core.downloads.model.PlannedFile
import app.tfdn.lirelle.core.downloads.offline.FileKeptBookData
import app.tfdn.lirelle.core.downloads.offline.asKeptImageFetcher
import app.tfdn.lirelle.core.downloads.offline.ReaderCachedEpubs
import app.tfdn.lirelle.core.downloads.offline.RegistryDownloadedFiles
import app.tfdn.lirelle.core.downloads.store.DownloadFiles
import app.tfdn.lirelle.core.downloads.store.updateFile
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.ids.platform.sha256Hex
import app.tfdn.lirelle.core.library.model.PagedKind
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.core.reader.cache.CacheState
import app.tfdn.lirelle.core.reader.cache.CachedBookKey
import app.tfdn.lirelle.core.reader.cache.DefaultReaderCache
import app.tfdn.lirelle.core.testing.FakeReadAlongRepository
import app.tfdn.lirelle.core.testing.FakeReaderRepository
import app.tfdn.lirelle.core.testing.sampleBookDetail
import com.google.common.truth.Truth.assertThat
import java.io.File
import kotlin.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okio.Path.Companion.toOkioPath
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Golden-path on-disk upgrade compatibility tests verifying that Okio-based storage in `core:downloads`,
 * `core:reader`, and `core:audio` discovers, reads, and updates the exact same filesystem layout written
 * by pre-Okio `java.io.File` releases.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class StoragePathsUpgradeCompatibilityTest {

    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `DownloadFiles and RegistryDownloadedFiles discover legacy download directories and files`() = runTest {
        val downloadsRoot = folder.newFolder("downloads")
        val bookId = BookId("42")
        val legacyEpub = File(downloadsRoot, "42/epub/12.epub").apply {
            parentFile?.mkdirs()
            writeText("legacy-epub")
        }
        val legacyAudio = File(downloadsRoot, "42/audiobook/0-track.mp3").apply {
            parentFile?.mkdirs()
            writeText("legacy-audio")
        }
        val legacyPage0 = File(downloadsRoot, "42/pages/0").apply {
            parentFile?.mkdirs()
            writeText("legacy-page-0")
        }
        val legacyUpdatePdf = File(downloadsRoot, "42/update/text/12.pdf")

        val files = DownloadFiles(downloadsRoot.toOkioPath())
        assertThat(files.file(bookId, DownloadFormat.Text, "12.epub").toFile().canonicalPath)
            .isEqualTo(legacyEpub.canonicalPath)
        assertThat(files.file(bookId, DownloadFormat.Audiobook, "0-track.mp3").toFile().canonicalPath)
            .isEqualTo(legacyAudio.canonicalPath)
        assertThat(files.file(bookId, DownloadFormat.Text, "0").toFile().canonicalPath)
            .isEqualTo(legacyPage0.canonicalPath)
        assertThat(files.updateFile(bookId, DownloadFormat.Text, "12.pdf").toFile().canonicalPath)
            .isEqualTo(legacyUpdatePdf.canonicalPath)

        val registry = MemoryRegistry()
        val complete = FormatState.Complete(10)
        val epubPlanned = PlannedFile("12.epub", FileSource.Whole(FileId("12")), "v1", 11, true, FileKind.Epub)
        val audioPlanned = PlannedFile(
            "0-track.mp3",
            FileSource.AudioAsset("https://books.example/audio/0"),
            "v1",
            12,
            true,
            FileKind.Audio,
        )
        registry.update(bookId) {
            DownloadedBook(
                bookId = bookId,
                formats = listOf(
                    FormatRecord(DownloadFormat.Text, complete, listOf(epubPlanned), FileId("12"), "v1", Epoch),
                    FormatRecord(DownloadFormat.Audiobook, complete, listOf(audioPlanned), null, "v1", Epoch),
                ),
                downloadedAt = Epoch,
                lastOpenedAt = null,
            )
        }
        val locations = DownloadLocations { _, source -> (source as? FileSource.AudioAsset)?.assetId }
        val downloaded = RegistryDownloadedFiles(registry, files, locations)
        downloaded.start(backgroundScope)
        runCurrent()

        assertThat(downloaded.text(bookId, FileId("12"))?.toFile()?.canonicalPath).isEqualTo(legacyEpub.canonicalPath)
        assertThat(downloaded.audio("https://books.example/audio/0")?.toFile()?.canonicalPath)
            .isEqualTo(legacyAudio.canonicalPath)
    }

    @Test
    fun `RegistryDownloadedFiles discovers legacy paged comic downloads`() = runTest {
        val downloadsRoot = folder.newFolder("downloads")
        val comicBook = BookId("43")
        val legacyPage = File(downloadsRoot, "43/pages/0").apply {
            parentFile?.mkdirs()
            writeText("page0")
        }
        val files = DownloadFiles(downloadsRoot.toOkioPath())
        val registry = MemoryRegistry()
        val comicFiles = pageFiles(FileId("99"), PagedKind.Comic, 1, "v1")
        registry.update(comicBook) {
            DownloadedBook(
                bookId = comicBook,
                formats = listOf(
                    FormatRecord(
                        DownloadFormat.Text,
                        FormatState.Complete(5),
                        comicFiles,
                        FileId("99"),
                        "v1",
                        Epoch,
                        keptPages = 1,
                    ),
                ),
                downloadedAt = Epoch,
                lastOpenedAt = null,
            )
        }
        val downloaded = RegistryDownloadedFiles(registry, files) { _, _ -> null }

        val pages = checkNotNull(downloaded.pages(comicBook, FileId("99")))
        assertThat(pages.count).isEqualTo(1)
        assertThat(pages.file(0).toFile().canonicalPath).isEqualTo(legacyPage.canonicalPath)
    }

    @Test
    fun `FileKeptBookData reads legacy detail json and cover and updates them in place`() = runBlocking {
        val downloadsRoot = folder.newFolder("downloads")
        val readAlongRoot = folder.newFolder("readalong")
        val bookId = BookId("7")
        val legacyBookDir = File(downloadsRoot, "7").apply { mkdirs() }
        val legacyCover = File(legacyBookDir, "cover").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val legacyDetail = File(legacyBookDir, "detail.json")

        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(MockResponse(body = "new-cover-bytes"))
            val files = DownloadFiles(downloadsRoot.toOkioPath())
            val maps = FileReadAlongMapStore(readAlongRoot.toOkioPath(), FakeReadAlongRepository())
            val kept = FileKeptBookData(files, OkHttpClient().asKeptImageFetcher(), maps, MemoryRegistry())

            // Legacy cover created with java.io.File is discovered immediately.
            assertThat(kept.coverFile(bookId)?.toFile()?.canonicalPath).isEqualTo(legacyCover.canonicalPath)
            assertThat(kept.coverFile(bookId)?.toFile()?.readBytes()).isEqualTo(byteArrayOf(1, 2, 3))

            val detail = sampleBookDetail("7").copy(coverUrl = server.url("/cover.jpg").toString())
            kept.keep(detail, readingPercent = 45, readAt = Epoch)

            // Updated in place at the exact legacy paths, with no leftover .part files.
            assertThat(legacyDetail.isFile).isTrue()
            assertThat(legacyCover.readText()).isEqualTo("new-cover-bytes")
            assertThat(legacyBookDir.list()?.toList()).containsExactly("detail.json", "cover")
            assertThat(kept.detail(bookId)?.title).isEqualTo(detail.title)
            assertThat(kept.reading(bookId)?.percent).isEqualTo(45)
        } finally {
            server.close()
        }
    }

    @Test
    fun `DefaultReaderCache and ReaderCachedEpubs reuse legacy cached book paths`() = runTest {
        val readerDir = folder.newFolder("reader")
        val version = "2026-11-11T13:01:19.621Z"
        val sanitized = version.map { if (it.isLetterOrDigit()) it else '_' }.joinToString("")
        val legacyCached = File(readerDir, "12-$sanitized.epub").apply { writeText("legacy-cached-epub") }

        val repository = FakeReaderRepository()
        val cache = DefaultReaderCache(
            repository = repository,
            directory = readerDir.toOkioPath(),
            limitBytes = Long.MAX_VALUE,
            io = UnconfinedTestDispatcher(testScheduler),
        )
        val key = CachedBookKey(FileId("12"), version)

        assertThat(cache.cached(key)?.toFile()?.canonicalPath).isEqualTo(legacyCached.canonicalPath)

        val states = cache.open(BookId("7"), key, audioless = false).toList()
        assertThat(states).containsExactly(CacheState.Ready(legacyCached.toOkioPath()))
        assertThat(repository.downloads).isEmpty()

        val copyTarget = File(folder.newFolder("downloads"), "12.epub.copy")
        val planned = PlannedFile("12.epub", FileSource.Whole(FileId("12")), version, null, false, FileKind.Epub)
        assertThat(ReaderCachedEpubs(cache).copyOf(planned, copyTarget.toOkioPath())).isTrue()
        assertThat(copyTarget.readText()).isEqualTo("legacy-cached-epub")
    }

    @Test
    fun `FileReadAlongMapStore produces and reads the exact legacy map filename and kept copy path`() = runTest {
        val readAlongDir = folder.newFolder("readalong")
        val downloadsDir = folder.newFolder("downloads")
        val repo = FakeReadAlongRepository().apply {
            playlistResult = ApiResult.Success(Recorded.playlist("after"))
            spineResult = ApiResult.Success(Recorded.spine("after"))
        }
        val store = FileReadAlongMapStore(readAlongDir.toOkioPath(), repo)
        val bookId = BookId("3")
        val fileId = FileId("4")
        val version = "v1"

        val fetched = checkNotNull(store.map(bookId, fileId, version))
        val expectedLegacyName = "4-${sha256Hex(version).take(16)}.map.gz"
        val legacyMapFile = File(readAlongDir, expectedLegacyName)
        assertThat(legacyMapFile.isFile).isTrue()

        // A fresh store instance reads the existing on-disk file without hitting the repository.
        repo.calls.clear()
        val reopened = FileReadAlongMapStore(readAlongDir.toOkioPath(), repo)
        val restored = checkNotNull(reopened.map(bookId, fileId, version))
        assertThat(repo.calls).isEmpty()
        assertThat(restored.totalMs).isEqualTo(fetched.totalMs)

        // Copying to legacy downloads/3/map.gz reads back via readAlongMapFrom.
        val legacyDownloadMap = File(downloadsDir, "3/map.gz")
        assertThat(reopened.copyTo(bookId, fileId, version, legacyDownloadMap.toOkioPath())).isTrue()
        assertThat(legacyDownloadMap.isFile).isTrue()
        assertThat(readAlongMapFrom(legacyDownloadMap.toOkioPath(), bookId, fileId)?.totalMs)
            .isEqualTo(fetched.totalMs)
    }

    private companion object {
        val Epoch = Instant.fromEpochSeconds(0)
    }
}
