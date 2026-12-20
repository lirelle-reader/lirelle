@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package app.tfdn.lirelle.core.downloads.engine

import app.tfdn.lirelle.core.downloads.DownloadLocations
import app.tfdn.lirelle.core.downloads.job.buildDownloadNotificationRequest
import app.tfdn.lirelle.core.downloads.model.DownloadFailure
import app.tfdn.lirelle.core.downloads.model.DownloadFormat
import app.tfdn.lirelle.core.downloads.model.FileKind
import app.tfdn.lirelle.core.downloads.model.FileSource
import app.tfdn.lirelle.core.downloads.model.PlannedFile
import app.tfdn.lirelle.core.downloads.store.DownloadFiles
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.IosSessionAuthorizer
import app.tfdn.lirelle.core.network.UserAgent
import io.ktor.http.URLBuilder
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.uuid.Uuid
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCObjectBase.OverrideInit
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.test.runTest
import okio.FileSystem
import okio.Path
import okio.buffer
import okio.use
import platform.Foundation.NSCachedURLResponse
import platform.Foundation.NSData
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSHTTPURLResponse.Companion
import platform.Foundation.NSURL
import platform.Foundation.NSURLCacheStoragePolicy
import platform.Foundation.NSURLProtocol
import platform.Foundation.NSURLProtocolClientProtocol
import platform.Foundation.NSURLRequest
import platform.Foundation.NSURLSessionConfiguration
import platform.Foundation.create
import platform.Foundation.valueForHTTPHeaderField

class IosUrlSessionDownloaderTest {

    @Test
    fun downloadsPdfAndMovesPartToFinalDestination() = runTest {
        val pdfBytes = "%PDF-1.4\n%fake-pdf-body\n".encodeToByteArray()
        val root = tempRoot()
        try {
            fakeDownloadHandler = { _ ->
                FakeResponse(
                    statusCode = 200,
                    headers = mapOf("Content-Length" to pdfBytes.size.toString()),
                    body = pdfBytes,
                )
            }
            val files = DownloadFiles(root, FileSystem.SYSTEM)
            val downloader = newDownloader(files)
            val planned = PlannedFile(
                name = "book.pdf",
                source = FileSource.Whole(FileId("f1")),
                version = "v1",
                expectedBytes = pdfBytes.size.toLong(),
                resumable = true,
                kind = FileKind.Pdf,
            )

            val progressUpdates = mutableListOf<Long>()
            val result = downloader.fetch(BookId("b1"), DownloadFormat.Text, planned) {
                progressUpdates += it
            }

            assertEquals(FetchResult.Done, result)
            val finalPath = files.file(BookId("b1"), DownloadFormat.Text, "book.pdf")
            val partPath = files.part(BookId("b1"), DownloadFormat.Text, "book.pdf")
            assertTrue(FileSystem.SYSTEM.exists(finalPath))
            assertFalse(FileSystem.SYSTEM.exists(partPath))
            assertContentEquals(pdfBytes, FileSystem.SYSTEM.read(finalPath) { readByteArray() })
            assertTrue(progressUpdates.isNotEmpty())
            assertEquals(pdfBytes.size.toLong(), progressUpdates.last())
        } finally {
            FileSystem.SYSTEM.deleteRecursively(root, mustExist = false)
            fakeDownloadHandler = null
        }
    }

    @Test
    fun resumesFromExistingPartWithRangeHeader() = runTest {
        val fullPdf = "%PDF-1.7\n0123456789abcdef".encodeToByteArray()
        val prefix = fullPdf.copyOfRange(0, 8)
        val rest = fullPdf.copyOfRange(8, fullPdf.size)
        val root = tempRoot()
        try {
            var observedRange: String? = null
            fakeDownloadHandler = { request ->
                observedRange = request.valueForHTTPHeaderField("Range")
                FakeResponse(
                    statusCode = 206,
                    headers = mapOf(
                        "Content-Range" to "bytes 8-${fullPdf.size - 1}/${fullPdf.size}",
                        "Content-Length" to rest.size.toString(),
                    ),
                    body = rest,
                )
            }
            val files = DownloadFiles(root, FileSystem.SYSTEM)
            val planned = PlannedFile(
                name = "resume.pdf",
                source = FileSource.Whole(FileId("f2")),
                version = "v2",
                expectedBytes = fullPdf.size.toLong(),
                resumable = true,
                kind = FileKind.Pdf,
            )
            val partPath = files.part(BookId("b2"), DownloadFormat.Text, "resume.pdf")
            PartFile(
                files.file(BookId("b2"), DownloadFormat.Text, "resume.pdf"),
                partPath,
                FileSystem.SYSTEM,
            ).begin("v2", files.folders)
            FileSystem.SYSTEM.sink(partPath).buffer().use { it.write(prefix) }

            val result = newDownloader(files).fetch(BookId("b2"), DownloadFormat.Text, planned) {}

            assertEquals("bytes=8-", observedRange)
            assertEquals(FetchResult.Done, result)
            val finalPath = files.file(BookId("b2"), DownloadFormat.Text, "resume.pdf")
            assertContentEquals(fullPdf, FileSystem.SYSTEM.read(finalPath) { readByteArray() })
        } finally {
            FileSystem.SYSTEM.deleteRecursively(root, mustExist = false)
            fakeDownloadHandler = null
        }
    }

    @Test
    fun discardsPartOn416AndMaps404ToRefused() = runTest {
        val root = tempRoot()
        try {
            val files = DownloadFiles(root, FileSystem.SYSTEM)
            val planned = PlannedFile(
                name = "err.pdf",
                source = FileSource.Whole(FileId("f3")),
                version = "v1",
                expectedBytes = 100L,
                resumable = true,
                kind = FileKind.Pdf,
            )
            val partPath = files.part(BookId("b3"), DownloadFormat.Text, "err.pdf")
            PartFile(
                files.file(BookId("b3"), DownloadFormat.Text, "err.pdf"),
                partPath,
                FileSystem.SYSTEM,
            ).begin("v1", files.folders)
            FileSystem.SYSTEM.sink(partPath).buffer().use { it.writeUtf8("stale") }

            fakeDownloadHandler = { _ -> FakeResponse(416, emptyMap(), ByteArray(0)) }
            val cut = newDownloader(files).fetch(BookId("b3"), DownloadFormat.Text, planned) {}
            assertEquals(FetchResult.Cut(0L, ApiError.Unexpected), cut)
            assertFalse(FileSystem.SYSTEM.exists(partPath))

            fakeDownloadHandler = { _ -> FakeResponse(404, emptyMap(), "missing".encodeToByteArray()) }
            val refused = newDownloader(files).fetch(BookId("b3"), DownloadFormat.Text, planned) {}
            assertEquals(FetchResult.Refused(DownloadFailure.Server(ApiError.NotFound)), refused)
        } finally {
            FileSystem.SYSTEM.deleteRecursively(root, mustExist = false)
            fakeDownloadHandler = null
        }
    }

    @Test
    fun rejectsNonPdfPayloadAndCreatesBackgroundConfiguration() = runTest {
        val root = tempRoot()
        try {
            fakeDownloadHandler = { _ ->
                FakeResponse(200, emptyMap(), "<html>error</html>".encodeToByteArray())
            }
            val files = DownloadFiles(root, FileSystem.SYSTEM)
            val planned = PlannedFile(
                name = "bad.pdf",
                source = FileSource.Whole(FileId("f4")),
                version = "v1",
                expectedBytes = 18L,
                resumable = false,
                kind = FileKind.Pdf,
            )
            val result = newDownloader(files).fetch(BookId("b4"), DownloadFormat.Text, planned) {}
            assertIs<FetchResult.Refused>(result)
            assertEquals(DownloadFailure.NotAnEpub, result.failure)

            val bgConfig = backgroundUrlSessionConfiguration("app.tfdn.lirelle.downloads.test")
            assertEquals("app.tfdn.lirelle.downloads.test", bgConfig.identifier)

            val request = buildDownloadNotificationRequest("download-done-b4", "Done", "Book downloaded")
            assertEquals("download-done-b4", request.identifier)
            assertEquals("Done", request.content.title)
            assertEquals("Book downloaded", request.content.body)
        } finally {
            FileSystem.SYSTEM.deleteRecursively(root, mustExist = false)
            fakeDownloadHandler = null
        }
    }

    @Test
    fun attachesUserAgentAndSessionAuthAndRetriesOnceAfter401() = runTest {
        val pdfBytes = "%PDF-1.5\n%authed-body\n".encodeToByteArray()
        val root = tempRoot()
        try {
            val observedAgents = mutableListOf<String?>()
            val observedAuths = mutableListOf<String?>()
            val observedUrls = mutableListOf<String?>()
            val sessionAuth = RefreshingTestAuthorizer()
            var attempt = 0
            fakeDownloadHandler = { request ->
                attempt++
                observedAgents += request.valueForHTTPHeaderField("User-Agent")
                observedAuths += request.valueForHTTPHeaderField("Authorization")
                observedUrls += request.URL?.absoluteString
                if (attempt == 1) {
                    FakeResponse(401, emptyMap(), "expired".encodeToByteArray())
                } else {
                    FakeResponse(200, mapOf("Content-Length" to pdfBytes.size.toString()), pdfBytes)
                }
            }

            val files = DownloadFiles(root, FileSystem.SYSTEM)
            val agent = UserAgent("Lirelle/test", "Lirelle/test (iOS 18; Test)")
            val downloader = newDownloader(files, agent, sessionAuth)
            val planned = PlannedFile(
                name = "authed.pdf",
                source = FileSource.Whole(FileId("f5")),
                version = "v1",
                expectedBytes = pdfBytes.size.toLong(),
                resumable = true,
                kind = FileKind.Pdf,
            )

            val result = downloader.fetch(BookId("b5"), DownloadFormat.Text, planned) {}

            assertEquals(FetchResult.Done, result)
            assertEquals("Bearer initial", sessionAuth.unauthorizedSeen)
            assertEquals(listOf<String?>(agent.value, agent.value), observedAgents)
            assertEquals(listOf<String?>("Bearer initial", "Bearer refreshed"), observedAuths)
            assertEquals(
                listOf<String?>(
                    "https://mock.lirelle.test/books/b5?rewritten=1",
                    "https://mock.lirelle.test/books/b5?rewritten=1",
                ),
                observedUrls,
            )
            val finalPath = files.file(BookId("b5"), DownloadFormat.Text, "authed.pdf")
            assertContentEquals(pdfBytes, FileSystem.SYSTEM.read(finalPath) { readByteArray() })
        } finally {
            FileSystem.SYSTEM.deleteRecursively(root, mustExist = false)
            fakeDownloadHandler = null
        }
    }

    private fun newDownloader(
        files: DownloadFiles,
        userAgent: UserAgent? = null,
        sessionAuthorizer: IosSessionAuthorizer? = null,
    ): IosUrlSessionDownloader {
        val config = NSURLSessionConfiguration.ephemeralSessionConfiguration().apply {
            protocolClasses = listOf(FakeDownloadUrlProtocol)
        }
        return IosUrlSessionDownloader(
            files = files,
            locations = DownloadLocations { bookId, _ -> "https://mock.lirelle.test/books/${bookId.value}" },
            configuration = config,
            freeBytes = { 1024L * 1024L * 1024L },
            userAgent = userAgent,
            sessionAuthorizer = sessionAuthorizer,
        )
    }

    private fun tempRoot(): Path = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "ios-dl-test-${Uuid.random()}"
}

private class RefreshingTestAuthorizer : IosSessionAuthorizer {
    private var currentToken = "Bearer initial"
    var unauthorizedSeen: String? = null
        private set

    override val serverUrl: String = "https://mock.lirelle.test"

    override suspend fun authHeader(): Pair<String, String> = "Authorization" to currentToken

    override suspend fun onUnauthorized(sentHeaderValue: String?): Boolean {
        unauthorizedSeen = sentHeaderValue
        currentToken = "Bearer refreshed"
        return true
    }

    override fun rewriteSameOriginUrl(url: URLBuilder) {
        url.parameters.append("rewritten", "1")
    }
}

private data class FakeResponse(
    val statusCode: Int,
    val headers: Map<String, String>,
    val body: ByteArray,
)

private var fakeDownloadHandler: ((NSURLRequest) -> FakeResponse)? = null

internal class FakeDownloadUrlProtocol : NSURLProtocol {

    @OverrideInit
    constructor(
        request: NSURLRequest,
        cachedResponse: NSCachedURLResponse?,
        client: NSURLProtocolClientProtocol?,
    ) : super(request, cachedResponse, client)

    override fun startLoading() {
        val url = request.URL ?: return
        val fake = fakeDownloadHandler?.invoke(request) ?: FakeResponse(500, emptyMap(), ByteArray(0))
        val nsHeaders = mutableMapOf<Any?, Any?>()
        fake.headers.forEach { (k, v) -> nsHeaders[k] = v }
        val response = NSHTTPURLResponse(
            uRL = url,
            statusCode = fake.statusCode.toLong(),
            HTTPVersion = "HTTP/1.1",
            headerFields = nsHeaders,
        )
        client?.URLProtocol(
            this,
            didReceiveResponse = response,
            cacheStoragePolicy = NSURLCacheStoragePolicy.NSURLCacheStorageNotAllowed,
        )
        if (fake.body.isNotEmpty()) {
            val data = fake.body.toNSData()
            client?.URLProtocol(this, didLoadData = data)
        }
        client?.URLProtocolDidFinishLoading(this)
    }

    override fun stopLoading() = Unit

    companion object : platform.Foundation.NSURLProtocolMeta() {
        override fun canInitWithRequest(request: NSURLRequest): Boolean =
            request.URL?.host == "mock.lirelle.test"

        override fun canonicalRequestForRequest(request: NSURLRequest): NSURLRequest = request
    }
}

private fun ByteArray.toNSData(): NSData {
    if (isEmpty()) return NSData()
    return usePinned { pinned ->
        NSData.create(bytes = pinned.addressOf(0), length = size.toULong())
    }
}
