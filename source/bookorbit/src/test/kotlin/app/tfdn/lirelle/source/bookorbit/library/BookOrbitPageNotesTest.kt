package app.tfdn.lirelle.source.bookorbit.library

import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.ids.MarkId
import app.tfdn.lirelle.core.library.model.NewHighlight
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.source.bookorbit.library.testing.bodyText
import app.tfdn.lirelle.source.bookorbit.library.testing.enqueueJson
import app.tfdn.lirelle.source.bookorbit.library.testing.serverUrl
import app.tfdn.lirelle.source.bookorbit.network.AccountApi
import app.tfdn.lirelle.source.bookorbit.network.ApiJson
import app.tfdn.lirelle.source.bookorbit.network.ApiProvider
import app.tfdn.lirelle.source.bookorbit.network.ErrorMapper
import app.tfdn.lirelle.source.bookorbit.network.ServerFeatures
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Before
import org.junit.Test

/** BookOrbit 3.11.0 comic/DjVu page notes wire contract and server version gating. */
class BookOrbitPageNotesTest {

    private val server = MockWebServer()
    private lateinit var repository: DefaultMarksRepository

    @Before
    fun setUp() {
        server.start()
        val client = OkHttpClient()
        val errors = ErrorMapper(ApiJson)
        val features = ServerFeatures(
            api = ApiProvider(client, ApiJson, AccountApi::class.java),
            errors = errors,
            serverUrl = { server.serverUrl },
        )
        repository = DefaultMarksRepository(
            api = ApiProvider(client, ApiJson, MarksApi::class.java),
            errors = errors,
            serverUrl = { server.serverUrl },
            features = features,
        )
    }

    @After
    fun tearDown() {
        server.close()
    }

    @Test
    fun `versionAtLeast accepts 3_11_0 and newer and rejects older or malformed strings`() {
        assertThat(ServerFeatures.versionAtLeast("3.10.9", 3, 11)).isFalse()
        assertThat(ServerFeatures.versionAtLeast("3.11.0", 3, 11)).isTrue()
        assertThat(ServerFeatures.versionAtLeast("3.11.2-rc1", 3, 11)).isTrue()
        assertThat(ServerFeatures.versionAtLeast("v3.12.0", 3, 11)).isTrue()
        assertThat(ServerFeatures.versionAtLeast("4.0.0", 3, 11)).isTrue()
        assertThat(ServerFeatures.versionAtLeast("2.99.0", 3, 11)).isFalse()
        assertThat(ServerFeatures.versionAtLeast("", 3, 11)).isFalse()
        assertThat(ServerFeatures.versionAtLeast("unknown", 3, 11)).isFalse()
    }

    @Test
    fun `supportsPageNotes returns true on BookOrbit 3_11_0 and false on 3_10_0 or failure`() = runBlocking {
        server.enqueueJson("""{"version":"3.11.0","features":[]}""")
        assertThat(repository.supportsPageNotes()).isTrue()

        // Fresh repository against 3.10.0
        val client = OkHttpClient()
        val errors = ErrorMapper(ApiJson)
        val older = DefaultMarksRepository(
            api = ApiProvider(client, ApiJson, MarksApi::class.java),
            errors = errors,
            serverUrl = { server.serverUrl },
            features = ServerFeatures(
                api = ApiProvider(client, ApiJson, AccountApi::class.java),
                errors = errors,
                serverUrl = { server.serverUrl },
            ),
        )
        server.enqueueJson("""{"version":"3.10.4","features":["book-editions"]}""")
        assertThat(older.supportsPageNotes()).isFalse()

        // Fresh repository when app-info fails
        val broken = DefaultMarksRepository(
            api = ApiProvider(client, ApiJson, MarksApi::class.java),
            errors = errors,
            serverUrl = { server.serverUrl },
            features = ServerFeatures(
                api = ApiProvider(client, ApiJson, AccountApi::class.java),
                errors = errors,
                serverUrl = { server.serverUrl },
            ),
        )
        server.enqueue(MockResponse.Builder().code(500).body("error").build())
        assertThat(broken.supportsPageNotes()).isFalse()
    }

    @Test
    fun `addHighlight sends page object without cfi for page notes and parses page in response`() = runBlocking {
        server.enqueueJson(
            """{
              "id": 77,
              "cfi": null,
              "page": {"page": 4},
              "pageno": 5,
              "text": "",
              "color": "#38BDF8",
              "style": "highlight",
              "note": "Great splash page",
              "origin": "web",
              "createdAt": "2026-12-01T10:00:00Z"
            }""",
        )

        val created = (
            repository.addHighlight(
                BookId("12"),
                NewHighlight(
                    cfi = null,
                    fileId = FileId("42"),
                    text = "",
                    color = "#38BDF8",
                    note = "Great splash page",
                    chapterTitle = null,
                    page = 4,
                ),
            ) as ApiResult.Success
        ).value

        val sent = Json.parseToJsonElement(server.takeRequest().bodyText()).jsonObject
        assertThat(sent.containsKey("cfi")).isFalse()
        assertThat(sent["page"]!!.jsonObject["page"]!!.jsonPrimitive.int).isEqualTo(4)
        assertThat(sent["bookFileId"]!!.jsonPrimitive.int).isEqualTo(42)
        assertThat(sent["text"]!!.jsonPrimitive.content).isEqualTo("")
        assertThat(sent["note"]!!.jsonPrimitive.content).isEqualTo("Great splash page")
        assertThat(sent["color"]!!.jsonPrimitive.content).isEqualTo("#38BDF8")

        assertThat(created.id).isEqualTo(MarkId("77"))
        assertThat(created.cfi).isNull()
        assertThat(created.page).isEqualTo(4)
        assertThat(created.note).isEqualTo("Great splash page")
    }

    @Test
    fun `highlights parses page only from page field and leaves pageno-only highlights with null page`() = runBlocking {
        server.enqueueJson(
            """[
              {
                "id": 1, "cfi": null, "page": {"page": 11}, "pageno": 12,
                "text": "", "color": "#FACC15", "style": "highlight", "note": "Comic panel",
                "createdAt": "2026-12-01T10:00:00Z"
              },
              {
                "id": 2, "cfi": "epubcfi(/6/4!/4/2,/1:0,/1:5)", "page": null, "pageno": 8,
                "text": "Quoted text", "color": "#4ADE80", "style": "highlight", "note": null,
                "createdAt": "2026-12-01T10:01:00Z"
              }
            ]""",
        )

        val list = (repository.highlights(BookId("12"), FileId("42")) as ApiResult.Success).value

        assertThat(list).hasSize(2)
        assertThat(list[0].page).isEqualTo(11)
        assertThat(list[0].cfi).isNull()
        assertThat(list[1].page).isNull()
        assertThat(list[1].cfi).isEqualTo("epubcfi(/6/4!/4/2,/1:0,/1:5)")
    }
}
