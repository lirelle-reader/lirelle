package app.tfdn.lirelle.source.bookorbit.library

import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.SeriesId
import app.tfdn.lirelle.core.library.model.NextVolume
import app.tfdn.lirelle.core.library.model.SeriesRef
import app.tfdn.lirelle.core.library.model.SeriesUnit
import app.tfdn.lirelle.core.library.model.SeriesUnitClass
import app.tfdn.lirelle.core.library.model.SeriesUnitCounts
import app.tfdn.lirelle.core.library.model.VolumeGroup
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.source.bookorbit.library.testing.enqueueJson
import app.tfdn.lirelle.source.bookorbit.library.testing.serverUrl
import app.tfdn.lirelle.source.bookorbit.library.testing.target
import app.tfdn.lirelle.source.bookorbit.network.AccountApi
import app.tfdn.lirelle.source.bookorbit.network.ApiJson
import app.tfdn.lirelle.source.bookorbit.network.ApiProvider
import app.tfdn.lirelle.source.bookorbit.network.ErrorMapper
import app.tfdn.lirelle.source.bookorbit.network.ServerFeatures
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Before
import org.junit.Test

/** BookOrbit 3.11.0 `series-units` and `series-runs` wire behaviour across library, reader, and audio. */
class BookOrbitSeriesUnitsTest {

    private val server = MockWebServer()
    private lateinit var library: DefaultLibraryRepository
    private lateinit var reader: DefaultReaderRepository
    private lateinit var audio: DefaultAudioRepository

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
        audio = DefaultAudioRepository(
            api = ApiProvider(client, ApiJson, AudioApi::class.java),
            errors = errors,
            serverUrl = { server.serverUrl },
        )
        library = DefaultLibraryRepository(
            api = ApiProvider(client, ApiJson, LibraryApi::class.java),
            errors = errors,
            features = features,
            serverUrl = { server.serverUrl },
            audio = audio,
        )
        reader = DefaultReaderRepository(
            api = ApiProvider(client, ApiJson, ReaderApi::class.java),
            errors = errors,
            features = features,
            serverUrl = { server.serverUrl },
        )
    }

    @After
    fun tearDown() {
        server.close()
    }

    @Test
    fun `series summaries parse unitCounts and chapterReadCount without double-counting chapter-only series`() =
        runBlocking {
            server.enqueueJson(
                """{
                  "items": [
                    {
                      "id": 1, "name": "Frieren", "bookCount": 14, "readCount": 9,
                      "ownedVolumeCount": 7, "readVolumeCount": 5,
                      "unitCounts": {"volume": 7, "chapter": 5, "issue": 0},
                      "chapterReadCount": 3
                    },
                    {
                      "id": 2, "name": "Batman", "bookCount": 8, "readCount": 4,
                      "ownedVolumeCount": 8, "readVolumeCount": 4,
                      "unitCounts": {"volume": 0, "chapter": 0, "issue": 8},
                      "chapterReadCount": 4
                    }
                  ],
                  "total": 2
                }""",
            )

            val list = (library.series() as ApiResult.Success).value

            val mixed = list[0]
            assertThat(mixed.unitCounts).isEqualTo(SeriesUnitCounts(volumes = 7, chapters = 5, issues = 0))
            assertThat(mixed.ownedVolumes).isEqualTo(7)
            assertThat(mixed.readVolumes).isEqualTo(5)
            assertThat(mixed.ownedChapters).isEqualTo(5)
            assertThat(mixed.readChapters).isEqualTo(3)
            assertThat(mixed.bookCount).isEqualTo(12)
            assertThat(mixed.readCount).isEqualTo(8)

            val issuesOnly = list[1]
            assertThat(issuesOnly.unitCounts).isEqualTo(SeriesUnitCounts(volumes = 0, chapters = 0, issues = 8))
            assertThat(issuesOnly.ownedVolumes).isEqualTo(0)
            assertThat(issuesOnly.ownedChapters).isEqualTo(8)
            assertThat(issuesOnly.readChapters).isEqualTo(4)
            assertThat(issuesOnly.bookCount).isEqualTo(8)
            assertThat(issuesOnly.readCount).isEqualTo(4)
        }

    @Test
    fun `seriesBooks sends unit query parameter when server announces series-units and maps card units and runs`() =
        runBlocking {
            server.enqueueJson("""{"version":"3.11.0","features":["series-units","series-runs"]}""")
            server.enqueueJson(
                """{
                  "items": [
                    {
                      "id": 101, "title": "Gotham Girl", "seriesId": 2, "seriesName": "Batman",
                      "seriesIndex": "2", "seriesUnit": "issue", "seriesVolumeIndex": "2"
                    }
                  ],
                  "total": 1,
                  "seriesInfo": {
                    "id": 2, "name": "Batman", "bookCount": 6, "readCount": 2,
                    "ownedVolumeCount": 2, "readVolumeCount": 1,
                    "unitCounts": {"volume": 2, "chapter": 0, "issue": 4},
                    "chapterReadCount": 1
                  }
                }""",
            )

            val result = (library.seriesBooks(SeriesId("2"), SeriesUnitClass.Chapter) as ApiResult.Success).value

            assertThat(server.takeRequest().target()).isEqualTo("/api/v1/app-info")
            assertThat(server.takeRequest().target())
                .isEqualTo("/api/v1/series/2/books?sort=seriesIndex&order=asc&page=0&size=100&unit=chapter")
            assertThat(result.series.unitCounts).isEqualTo(SeriesUnitCounts(volumes = 2, chapters = 0, issues = 4))
            assertThat(result.series.bookCount).isEqualTo(6)
            assertThat(result.series.readCount).isEqualTo(2)
            assertThat(result.books.single().series)
                .isEqualTo(SeriesRef(SeriesId("2"), "Batman", "2", SeriesUnit.Issue, "2"))
        }

    @Test
    fun `seriesBooks omits unit query parameter and filters locally when series-units is unavailable`() =
        runBlocking<Unit> {
        server.enqueueJson("""{"version":"3.10.0","features":[]}""")
        server.enqueueJson(
            """{
              "items": [
                {"id": 10, "title": "Vol 1", "seriesId": 2, "seriesName": "Batman", "seriesIndex": "1", "seriesUnit": "volume"},
                {"id": 11, "title": "Iss 1", "seriesId": 2, "seriesName": "Batman", "seriesIndex": "1", "seriesUnit": "issue"}
              ],
              "total": 2,
              "seriesInfo": {"id": 2, "name": "Batman", "bookCount": 2, "readCount": 0}
            }""",
        )

        val result = (library.seriesBooks(SeriesId("2"), SeriesUnitClass.Volume) as ApiResult.Success).value

        assertThat(server.takeRequest().target()).isEqualTo("/api/v1/app-info")
        assertThat(server.takeRequest().target())
            .isEqualTo("/api/v1/series/2/books?sort=seriesIndex&order=asc&page=0&size=100")
        assertThat(result.books.map { it.id }).containsExactly(BookId("10"))
    }

    @Test
    fun `book detail resolves primary series unit and run from seriesMemberships`() = runBlocking {
        server.enqueueJson(
            """{
              "id": 42, "addedAt": "2026-12-01T10:00:00Z", "title": "Je suis Gotham",
              "seriesId": 9, "seriesName": "Batman", "seriesIndex": "1",
              "seriesMemberships": [
                {"seriesId": 3, "seriesName": "DC", "seriesIndex": "50", "unit": "volume", "displayOrder": 0},
                {"seriesId": 9, "seriesName": "Batman", "seriesIndex": "1", "unit": "issue", "volumeIndex": "2", "displayOrder": 1}
              ]
            }""",
        )
        server.enqueueJson("""{"version":"3.11.0","features":["series-units","series-runs"]}""")

        val detail = (library.book(BookId("42")) as ApiResult.Success).value

        assertThat(detail.series).isEqualTo(SeriesRef(SeriesId("9"), "Batman", "1", SeriesUnit.Issue, "2"))
    }

    @Test
    fun `reader and audio nextVolume parse seriesUnit and seriesVolumeIndex`() = runBlocking {
        val body = """{"next":{"bookId":15,"title":"Gotham Girl","seriesIndex":"2",""" +
            """"seriesUnit":"issue","seriesVolumeIndex":"2"}}"""
        server.enqueueJson(body)
        server.enqueueJson(body)

        val readerNext = (reader.nextVolume(SeriesId("9"), BookId("14"), VolumeGroup.Comics) as ApiResult.Success).value
        val audioNext = (audio.nextAudioVolume(SeriesId("9"), BookId("14")) as ApiResult.Success).value

        val expected = NextVolume(BookId("15"), "Gotham Girl", "2", SeriesUnit.Issue, "2")
        assertThat(readerNext).isEqualTo(expected)
        assertThat(audioNext).isEqualTo(expected)
    }
}
