package app.tfdn.lirelle.source.bookorbit.library

import app.tfdn.lirelle.core.library.model.BookJournalDraft
import app.tfdn.lirelle.core.library.model.BookJournalStatus
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.source.bookorbit.network.AccountApi
import app.tfdn.lirelle.source.bookorbit.network.ApiJson
import app.tfdn.lirelle.source.bookorbit.network.ApiProvider
import app.tfdn.lirelle.source.bookorbit.network.ErrorMapper
import app.tfdn.lirelle.source.bookorbit.network.ServerFeatures
import app.tfdn.lirelle.source.bookorbit.network.bookIdOf
import app.tfdn.lirelle.source.bookorbit.network.testing.enqueueJson
import app.tfdn.lirelle.source.bookorbit.network.testing.pathText
import app.tfdn.lirelle.source.bookorbit.network.testing.serverUrl
import com.google.common.truth.Truth.assertThat
import kotlin.time.Instant
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Before
import org.junit.Test

class DefaultBookJournalRepositoryTest {

    private val server = MockWebServer()
    private lateinit var features: ServerFeatures
    private lateinit var repository: DefaultBookJournalRepository

    private val bookId = bookIdOf(42)
    private val clientId = "11111111-2222-4333-8444-555555555555"

    @Before
    fun setUp() {
        server.start()
        val client = OkHttpClient()
        val errors = ErrorMapper(ApiJson)
        features = ServerFeatures(
            api = ApiProvider(client, ApiJson, AccountApi::class.java),
            errors = errors,
            serverUrl = { server.serverUrl },
        )
        repository = DefaultBookJournalRepository(
            api = ApiProvider(client, ApiJson, BookJournalApi::class.java),
            errors = errors,
            features = features,
            serverUrl = { server.serverUrl },
        )
    }

    @After
    fun tearDown() {
        server.close()
    }

    private fun entryJson(deletedAt: String? = null, quote: String? = "A quote") = """
        {
          "id": 7,
          "clientId": "$clientId",
          "bookId": 42,
          "body": "Great chapter",
          "quote": ${quote?.let { "\"$it\"" } ?: "null"},
          "chapterTitle": "Chapter 3",
          "positionPercent": 42.5,
          "cfi": null,
          "positionSeconds": null,
          "createdAt": "2026-12-14T21:14:00.000Z",
          "updatedAt": "2026-12-14T21:14:00.000Z",
          "deletedAt": ${deletedAt?.let { "\"$it\"" } ?: "null"}
        }
    """.trimIndent()

    private suspend fun unlockServer() {
        server.enqueueJson("""{"settings":{}}""")
        assertThat(repository.supportsJournal()).isTrue()
        server.takeRequest()
    }

    @Test
    fun `list queries active and trashed entries`() = runBlocking {
        unlockServer()
        server.enqueueJson("[${entryJson()}]")
        server.enqueueJson("[${entryJson(deletedAt = "2026-12-15T08:00:00.000Z")}]")

        val active = repository.list(bookId, BookJournalStatus.Active) as ApiResult.Success
        val trashed = repository.list(bookId, BookJournalStatus.Trashed) as ApiResult.Success

        assertThat(active.value).hasSize(1)
        assertThat(active.value.first().body).isEqualTo("Great chapter")
        assertThat(active.value.first().positionPercent).isEqualTo(42.5)
        assertThat(active.value.first().deletedAt).isNull()
        assertThat(trashed.value.first().deletedAt).isEqualTo(Instant.parse("2026-12-15T08:00:00.000Z"))

        assertThat(server.takeRequest().target).isEqualTo("/api/v1/books/42/journal?status=active")
        assertThat(server.takeRequest().target).isEqualTo("/api/v1/books/42/journal?status=trashed")
    }

    @Test
    fun `create sends clientId, trimmed fields, and captured position`() = runBlocking {
        unlockServer()
        server.enqueueJson(entryJson(), code = 201)
        val createdAt = Instant.parse("2026-12-14T21:14:00Z")

        val result = repository.create(
            bookId = bookId,
            clientId = clientId,
            draft = BookJournalDraft(body = "  Great chapter  ", quote = "  A quote ", positionPercent = 42.5),
            createdAt = createdAt,
        ) as ApiResult.Success

        assertThat(result.value.clientId).isEqualTo(clientId)
        val req = server.takeRequest()
        assertThat(req.method).isEqualTo("POST")
        assertThat(req.pathText()).isEqualTo("/api/v1/books/42/journal")
        val payload = req.body!!.utf8()
        assertThat(payload).contains("\"clientId\":\"$clientId\"")
        assertThat(payload).contains("\"body\":\"Great chapter\"")
        assertThat(payload).contains("\"quote\":\"A quote\"")
        assertThat(payload).contains("\"positionPercent\":42.5")
    }

    @Test
    fun `update explicitly sends null quote when cleared`() = runBlocking {
        unlockServer()
        server.enqueueJson(entryJson(quote = null))

        val result = repository.update(bookId, clientId, body = "Updated", quote = "   ") as ApiResult.Success

        assertThat(result.value.quote).isNull()
        val req = server.takeRequest()
        assertThat(req.method).isEqualTo("PATCH")
        assertThat(req.pathText()).isEqualTo("/api/v1/books/42/journal/$clientId")
        val payload = req.body!!.utf8()
        assertThat(payload).contains("\"body\":\"Updated\"")
        assertThat(payload).contains("\"quote\":null")
    }

    @Test
    fun `trash, restore, and purge hit the expected routes`() = runBlocking {
        unlockServer()
        server.enqueue(MockResponse.Builder().code(204).build())
        server.enqueueJson(entryJson())
        server.enqueue(MockResponse.Builder().code(204).build())

        assertThat(repository.trash(bookId, clientId)).isEqualTo(ApiResult.Success(Unit))
        assertThat(repository.restore(bookId, clientId)).isInstanceOf(ApiResult.Success::class.java)
        assertThat(repository.purge(bookId, clientId)).isEqualTo(ApiResult.Success(Unit))

        val trashReq = server.takeRequest()
        assertThat(trashReq.method).isEqualTo("DELETE")
        assertThat(trashReq.pathText()).isEqualTo("/api/v1/books/42/journal/$clientId")

        val restoreReq = server.takeRequest()
        assertThat(restoreReq.method).isEqualTo("POST")
        assertThat(restoreReq.pathText()).isEqualTo("/api/v1/books/42/journal/$clientId/restore")

        val purgeReq = server.takeRequest()
        assertThat(purgeReq.method).isEqualTo("DELETE")
        assertThat(purgeReq.pathText()).isEqualTo("/api/v1/books/42/journal/$clientId/permanent")
    }

    @Test
    fun `403 APP_ATTEST_REQUIRED on a journal call marks attested routes locked and blocks later requests`() =
        runBlocking {
            unlockServer()

            server.enqueueJson(
                """{"statusCode":403,"message":"App attestation required","errorCode":"APP_ATTEST_REQUIRED"}""",
                code = 403,
            )
            val result = repository.list(bookId)
            val countAfterRefusal = server.requestCount

            assertThat(result).isEqualTo(ApiResult.Failure(ApiError.Unexpected))
            assertThat(repository.supportsJournal()).isFalse()
            assertThat(repository.trash(bookId, clientId)).isEqualTo(ApiResult.Failure(ApiError.Unexpected))
            assertThat(server.requestCount).isEqualTo(countAfterRefusal)
        }
}
