package app.tfdn.lirelle.source.bookorbit.library

import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.source.bookorbit.network.AccountApi
import app.tfdn.lirelle.source.bookorbit.network.ApiJson
import app.tfdn.lirelle.source.bookorbit.network.ApiProvider
import app.tfdn.lirelle.source.bookorbit.network.ErrorMapper
import app.tfdn.lirelle.source.bookorbit.network.ServerFeatures
import app.tfdn.lirelle.source.bookorbit.network.bookIdOf
import app.tfdn.lirelle.source.bookorbit.network.fileIdOf
import app.tfdn.lirelle.source.bookorbit.network.testing.enqueueJson
import app.tfdn.lirelle.source.bookorbit.network.testing.pathText
import app.tfdn.lirelle.source.bookorbit.network.testing.serverUrl
import com.google.common.truth.Truth.assertThat
import java.util.Base64
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Before
import org.junit.Test

class DefaultTtsRepositoryTest {

    private val server = MockWebServer()
    private lateinit var features: ServerFeatures
    private lateinit var repository: DefaultTtsRepository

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
        repository = DefaultTtsRepository(
            api = ApiProvider(client, ApiJson, TtsApi::class.java),
            errors = errors,
            features = features,
            serverUrl = { server.serverUrl },
        )
    }

    @After
    fun tearDown() {
        server.close()
    }

    private fun enqueueAttestedOpen() {
        server.enqueueJson("""{"features":["attestedRoutes"]}""")
    }

    @Test
    fun `supportsTts returns true when attested routes are open and provider exists`() = runBlocking {
        enqueueAttestedOpen()
        server.enqueueJson("""[{"id":"kokoro","name":"Kokoro","type":"openai-compatible"}]""")

        assertThat(repository.supportsTts()).isTrue()
        server.takeRequest()
        assertThat(server.takeRequest().pathText()).isEqualTo("/api/v1/tts/providers")
    }

    @Test
    fun `supportsTts returns false when no provider is configured`() = runBlocking {
        enqueueAttestedOpen()
        server.enqueueJson("""[]""")

        assertThat(repository.supportsTts()).isFalse()
    }

    @Test
    fun `synthesizeCaptioned decodes base64 audio and word timings`() = runBlocking {
        enqueueAttestedOpen()
        val raw = byteArrayOf(0x49, 0x44, 0x33, 0x03)
        val b64 = Base64.getEncoder().encodeToString(raw)
        server.enqueueJson(
            """
            {
              "audio": "$b64",
              "format": "mp3",
              "words": [
                {"word": "Hello", "startTime": 0.0, "endTime": 0.35},
                {"word": "world", "startTime": 0.4, "endTime": 0.8}
              ]
            }
            """.trimIndent(),
        )

        val result = repository.synthesizeCaptioned("Hello world", "kokoro", "af_heart", 1.25)
        assertThat(result).isInstanceOf(ApiResult.Success::class.java)
        val speech = (result as ApiResult.Success).value
        assertThat(speech.audioBytes).isEqualTo(raw)
        assertThat(speech.format).isEqualTo("mp3")
        assertThat(speech.words).hasSize(2)
        assertThat(speech.words[0].word).isEqualTo("Hello")
        assertThat(speech.words[1].endTimeSec).isWithin(0.001).of(0.8)
    }

    @Test
    fun `chapterText and preferences round-trip cleanly`() = runBlocking {
        enqueueAttestedOpen()
        server.enqueueJson(
            """{"chapterIndex":2,"sentences":[{"index":0,"text":"First."},{"index":1,"text":"Second."}]}""",
        )
        server.enqueueJson("""{"providerId":"kokoro","voiceId":"ff_siwis","speed":1.2,"isBookOverride":true}""")

        val chapter = (repository.chapterText(fileIdOf(7), 2) as ApiResult.Success).value
        assertThat(chapter.chapterIndex).isEqualTo(2)
        assertThat(chapter.blocks.map { it.text }).containsExactly("First.", "Second.").inOrder()

        val prefs = (repository.bookPreferences(bookIdOf(12)) as ApiResult.Success).value
        assertThat(prefs.voiceId).isEqualTo("ff_siwis")
        assertThat(prefs.speed).isWithin(0.001).of(1.2)
    }

    @Test
    fun `403 APP_ATTEST_REQUIRED marks attested routes locked`() = runBlocking {
        enqueueAttestedOpen()
        server.enqueueJson(
            """{"statusCode":403,"message":"App attestation required","errorCode":"APP_ATTEST_REQUIRED"}""",
            code = 403,
        )

        val result = repository.synthesizeCaptioned("Hi", "kokoro", "af_heart", 1.0)
        assertThat(result).isInstanceOf(ApiResult.Failure::class.java)
        assertThat(features.supportsAttestedRoutes()).isFalse()
    }
}
