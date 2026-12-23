package app.tfdn.lirelle.source.bookorbit.library

import app.tfdn.lirelle.core.history.ReadRecordCache
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.ReadId
import app.tfdn.lirelle.core.library.model.CawpileRating
import app.tfdn.lirelle.core.library.model.CawpileScores
import app.tfdn.lirelle.core.library.model.CawpileVariant
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.source.bookorbit.history.BookOrbitHistoryRepository
import app.tfdn.lirelle.source.bookorbit.history.HistoryApi
import app.tfdn.lirelle.source.bookorbit.library.testing.bodyText
import app.tfdn.lirelle.source.bookorbit.library.testing.enqueueJson
import app.tfdn.lirelle.source.bookorbit.library.testing.serverUrl
import app.tfdn.lirelle.source.bookorbit.library.testing.target
import app.tfdn.lirelle.source.bookorbit.network.AccountApi
import app.tfdn.lirelle.source.bookorbit.network.ApiJson
import app.tfdn.lirelle.source.bookorbit.network.ApiProvider
import app.tfdn.lirelle.source.bookorbit.network.ErrorMapper
import app.tfdn.lirelle.source.bookorbit.network.ServerFeatures
import app.tfdn.lirelle.source.bookorbit.network.dto.AuthUserDto
import app.tfdn.lirelle.source.bookorbit.network.toProfile
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Before
import org.junit.Test

class BookOrbitCawpileTest {

    private val server = MockWebServer()
    private val client = OkHttpClient()
    private val errors = ErrorMapper(ApiJson)
    private var cawpileSetting = true

    private lateinit var features: ServerFeatures
    private lateinit var readerRepo: DefaultReaderRepository
    private lateinit var historyRepo: BookOrbitHistoryRepository

    @Before
    fun setUp() {
        server.start()
        features = ServerFeatures(
            api = ApiProvider(client, ApiJson, create = ::AccountApi),
            errors = errors,
            serverUrl = { server.serverUrl },
        )
        readerRepo = DefaultReaderRepository(
            api = ApiProvider(client, ApiJson, create = ::ReaderApi),
            errors = errors,
            features = features,
            serverUrl = { server.serverUrl },
            cawpileRatingsEnabled = { cawpileSetting },
        )
        historyRepo = BookOrbitHistoryRepository(
            api = ApiProvider(client, ApiJson, create = ::HistoryApi),
            errors = errors,
            features = features,
            serverUrl = { server.serverUrl },
            cache = ReadRecordCache(),
            cawpileRatingsEnabled = { cawpileSetting },
        )
    }

    @After
    fun tearDown() {
        server.close()
    }

    @Test
    fun authUserDtoMapsCawpileSetting() {
        val enabled = ApiJson.decodeFromString<AuthUserDto>(
            """{"id":8,"username":"Test","name":"Orbit","settings":{"cawpileRatings":true}}""",
        )
        val disabled = ApiJson.decodeFromString<AuthUserDto>(
            """{"id":8,"username":"Test","name":"Orbit","settings":{"cawpileRatings":false}}""",
        )
        val absent = ApiJson.decodeFromString<AuthUserDto>(
            """{"id":8,"username":"Test","name":"Orbit"}""",
        )
        assertThat(enabled.toProfile().cawpileRatings).isTrue()
        assertThat(disabled.toProfile().cawpileRatings).isFalse()
        assertThat(absent.toProfile().cawpileRatings).isFalse()
    }

    @Test
    fun saveAndDeleteBookCawpileRoundTripsWhenEnabled() = runBlocking {
        server.enqueueJson("""{"version":"3.13.0","features":["cawpile-ratings","cawpile-half-stars"]}""")
        server.enqueueJson(
            """{
                "rating": 5,
                "ratingExact": 4.5,
                "cawpile": {
                    "variant": "fiction",
                    "scores": {"c":9,"a":10,"w":9,"p":8,"i":9,"l":8,"e":9},
                    "score": 8.9
                }
            }""",
        )
        val scores = CawpileScores(9, 10, 9, 8, 9, 8, 9)
        val saved = readerRepo.saveBookCawpile(BookId("42"), CawpileVariant.Fiction, scores)
        assertThat(saved).isInstanceOf(ApiResult.Success::class.java)
        val result = (saved as ApiResult.Success).value
        assertThat(result.rating).isEqualTo(4.5f)
        assertThat(result.cawpile).isEqualTo(CawpileRating(CawpileVariant.Fiction, scores, 8.9))

        server.takeRequest() // app-info
        val put = server.takeRequest()
        assertThat(put.method).isEqualTo("PUT")
        assertThat(put.target).isEqualTo("/api/v1/books/42/cawpile")
        assertThat(put.bodyText()).contains(""""variant":"fiction"""")
        assertThat(put.bodyText()).contains(""""a":10""")

        server.enqueueJson("""{"rating": 5, "ratingExact": 4.5, "cawpile": null}""")
        val deleted = readerRepo.deleteBookCawpile(BookId("42"))
        assertThat((deleted as ApiResult.Success).value.rating).isEqualTo(4.5f)
        assertThat(deleted.value.cawpile).isNull()
        val del = server.takeRequest()
        assertThat(del.method).isEqualTo("DELETE")
        assertThat(del.target).isEqualTo("/api/v1/books/42/cawpile")
    }

    @Test
    fun bookCawpileBlockedWhenUserSettingOff() = runBlocking {
        cawpileSetting = false
        val saved = readerRepo.saveBookCawpile(
            BookId("42"),
            CawpileVariant.NonFiction,
            CawpileScores(8, 8, 8, 8, 8, 8, 8),
        )
        assertThat(saved).isEqualTo(ApiResult.Failure(ApiError.NotFound))
        assertThat(server.requestCount).isEqualTo(0)
    }

    @Test
    fun historySaveAndDeleteCawpileRoundTrips() = runBlocking {
        server.enqueueJson("""{"version":"3.13.0","features":["cawpile-ratings","cawpile-half-stars"]}""")
        server.enqueueJson(
            """{
                "rating": 4,
                "ratingExact": 4.0,
                "bookRatingChanged": true,
                "cawpile": {
                    "variant": "nonfiction",
                    "scores": {"c":8,"a":8,"w":8,"p":8,"i":8,"l":8,"e":8},
                    "score": 8.0
                }
            }""",
        )
        val scores = CawpileScores(8, 8, 8, 8, 8, 8, 8)
        val saved = historyRepo.saveCawpile(ReadId("99"), CawpileVariant.NonFiction, scores)
        val value = (saved as ApiResult.Success).value
        assertThat(value.rating).isEqualTo(4.0f)
        assertThat(value.bookRatingChanged).isTrue()
        assertThat(value.cawpile).isEqualTo(CawpileRating(CawpileVariant.NonFiction, scores, 8.0))

        server.takeRequest() // app-info
        val put = server.takeRequest()
        assertThat(put.method).isEqualTo("PUT")
        assertThat(put.target).isEqualTo("/api/v1/reading-history/99/cawpile")

        server.enqueueJson("""{"rating": 4, "ratingExact": 4.0, "bookRatingChanged": false, "cawpile": null}""")
        val deleted = historyRepo.deleteCawpile(ReadId("99"))
        assertThat((deleted as ApiResult.Success).value.cawpile).isNull()
        val del = server.takeRequest()
        assertThat(del.method).isEqualTo("DELETE")
        assertThat(del.target).isEqualTo("/api/v1/reading-history/99/cawpile")
    }
}
