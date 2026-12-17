package app.tfdn.lirelle.source.bookorbit.library

import app.tfdn.lirelle.core.library.model.AchievementRarity
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.source.bookorbit.network.AccountApi
import app.tfdn.lirelle.source.bookorbit.network.ApiProvider
import app.tfdn.lirelle.source.bookorbit.network.ErrorMapper
import app.tfdn.lirelle.source.bookorbit.network.ServerFeatures
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Before
import org.junit.Test

class DefaultAchievementsRepositoryTest {

    private lateinit var server: MockWebServer
    private lateinit var features: ServerFeatures
    private lateinit var repo: DefaultAchievementsRepository

    private val json = Json { ignoreUnknownKeys = true }

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        val client = OkHttpClient()
        val errors = ErrorMapper(json)
        val url = { server.url("/").toString().trimEnd('/') }
        features = ServerFeatures(
            api = ApiProvider(client, json, AccountApi::class.java),
            errors = errors,
            serverUrl = url,
        )
        val api = ApiProvider(client, json, AchievementsApi::class.java)
        repo = DefaultAchievementsRepository(
            api = api,
            errors = errors,
            features = features,
            json = json,
            serverUrl = url,
            acceptLanguage = { "fr-FR" },
        )
    }

    @After
    fun tearDown() {
        server.close()
    }

    @Test
    fun `catalogue sends Accept-Language and parses categories rarities and context book`() = runTest {
        server.enqueue(
            MockResponse(
                body = """
                {
                  "totalEarned": 1,
                  "totalAvailable": 2,
                  "countingFrom": null,
                  "categories": [
                    {
                      "key": "reading",
                      "label": "Lecture",
                      "earnedCount": 1,
                      "totalCount": 2,
                      "achievements": [
                        {
                          "key": "books_finished_1",
                          "groupKey": "books_finished",
                          "tier": 1,
                          "category": "reading",
                          "name": "Premier livre",
                          "description": "Terminer un premier livre",
                          "iconName": "book-open",
                          "rarity": "legendary",
                          "threshold": 1,
                          "hidden": false,
                          "sortOrder": 1,
                          "earned": true,
                          "awardedAt": "2026-08-24T09:09:21.098Z",
                          "contextBookId": 1077,
                          "contextBookTitle": "Colony One Mars",
                          "currentProgress": null
                        }
                      ]
                    }
                  ]
                }
                """.trimIndent(),
            ),
        )

        val result = repo.catalogue() as ApiResult.Success
        val req = server.takeRequest()
        assertThat(req.headers["Accept-Language"]).isEqualTo("fr-FR")
        assertThat(result.value.totalEarned).isEqualTo(1)
        val item = result.value.categories.single().achievements.single()
        assertThat(item.rarity).isEqualTo(AchievementRarity.Legendary)
        assertThat(item.contextBookId?.value).isEqualTo("1077")
        assertThat(item.contextBookTitle).isEqualTo("Colony One Mars")
    }

    @Test
    fun `hints parses book pairs and scalar values`() = runTest {
        server.enqueue(
            MockResponse(
                body = """
                {
                  "hints": [
                    {
                      "key": "critic_3",
                      "kind": "unrated_finished",
                      "count": 29,
                      "bookIds": [1285, 1281],
                      "bookTitles": ["Le Nom du vent", "La Peur du sage"],
                      "values": {"etaDays": 12}
                    }
                  ]
                }
                """.trimIndent(),
            ),
        )

        val result = repo.hints() as ApiResult.Success
        val hint = result.value.single()
        assertThat(hint.kind).isEqualTo("unrated_finished")
        assertThat(hint.count).isEqualTo(29)
        assertThat(hint.books).hasSize(2)
        assertThat(hint.books.first().title).isEqualTo("Le Nom du vent")
        assertThat(hint.values["etaDays"]).isEqualTo("12")
    }

    @Test
    fun `claimCelebration handles empty null response and 403 app attest lock silently`() = runTest {
        server.enqueue(MockResponse(body = """{"serverVersion":"3.13.0"}"""))
        server.enqueue(MockResponse(body = "null"))
        val none = repo.claimCelebration() as ApiResult.Success
        assertThat(none.value).isNull()

        server.enqueue(
            MockResponse(
                code = 403,
                body = """{"statusCode":403,"errorCode":"APP_ATTEST_REQUIRED","message":"locked"}""",
            ),
        )
        val locked = repo.claimCelebration() as ApiResult.Success
        assertThat(locked.value).isNull()
        assertThat(features.supportsAttestedRoutes()).isFalse()
        // Subsequent call short-circuits without hitting the server.
        val countBefore = server.requestCount
        assertThat((repo.claimCelebration() as ApiResult.Success).value).isNull()
        assertThat(server.requestCount).isEqualTo(countBefore)
    }

    @Test
    fun `404 on catalogue marks achievements unsupported for older servers`() = runTest {
        server.enqueue(MockResponse(code = 404))
        val res = repo.catalogue() as ApiResult.Failure
        assertThat(res.error).isEqualTo(ApiError.NotFound)
        assertThat(repo.supported).isFalse()
    }
}
