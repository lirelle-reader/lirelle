package app.tfdn.lirelle.feature.library.series

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.tfdn.lirelle.core.designsystem.LirelleTheme
import app.tfdn.lirelle.core.downloads.DownloadSurroundings
import app.tfdn.lirelle.core.ids.SeriesId
import app.tfdn.lirelle.core.library.model.ReadState
import app.tfdn.lirelle.core.library.model.Series
import app.tfdn.lirelle.core.library.model.SeriesBooks
import app.tfdn.lirelle.core.library.model.SeriesRef
import app.tfdn.lirelle.core.library.model.SeriesUnit
import app.tfdn.lirelle.core.library.model.SeriesUnitClass
import app.tfdn.lirelle.core.library.model.SeriesUnitCounts
import app.tfdn.lirelle.core.library.net.NetworkState
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.core.testing.FakeLibraryRepository
import app.tfdn.lirelle.core.testing.InMemoryLibraryPreferences
import app.tfdn.lirelle.core.testing.sampleBook
import app.tfdn.lirelle.core.testing.sampleSeries
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en-w411dp-h891dp")
class SeriesUnitsScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val library = FakeLibraryRepository()

    private fun openSeries(seriesId: String = "4") {
        val downloads = FakeSeriesDownloads()
        val surroundings = DownloadSurroundings(
            network = MutableStateFlow(NetworkState(online = true, unmetered = true)),
            canDownload = MutableStateFlow(true),
            settings = FakeSeriesSettings(),
            freeBytes = { 41 * Gb },
        )
        val downloadVm = SeriesDownloadViewModel(
            repository = SeriesRepository(library),
            downloads = downloads,
            surroundings = surroundings,
            kept = FakeKeptData(downloads.calls),
        )
        val viewModel = SeriesViewModel(seriesId, library, InMemoryLibraryPreferences())
        compose.setContent {
            LirelleTheme {
                SeriesScreen(
                    seriesId = SeriesId(seriesId),
                    onBack = {},
                    onOpenBook = {},
                    viewModel = viewModel,
                    downloads = downloadVm,
                )
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun `unclassified series hides unit filter chips`() {
        library.seriesBooksResult = ApiResult.Success(
            SeriesBooks(sampleSeries("4", name = "Dune", books = 3, read = 1), listOf(sampleBook("1"))),
        )

        openSeries()

        compose.onNodeWithText("1 of 3 read").assertIsDisplayed()
        compose.onAllNodesWithTag(SeriesUnitAllChipTag).assertCountEquals(0)
        compose.onAllNodesWithTag(SeriesUnitVolumesChipTag).assertCountEquals(0)
        compose.onAllNodesWithTag(SeriesUnitChaptersChipTag).assertCountEquals(0)
    }

    @Test
    fun `mixed manga series filters by unit, caches tabs, and scopes progress and download button`() {
        val mixed = Series(
            id = SeriesId("4"),
            name = "Frieren",
            authors = listOf("Kanehito Yamada"),
            bookCount = 12,
            readCount = 8,
            coverUrls = emptyList(),
            lastAddedAt = null,
            unitCounts = SeriesUnitCounts(volumes = 7, chapters = 5, issues = 0),
            ownedVolumes = 7,
            readVolumes = 5,
            ownedChapters = 5,
            readChapters = 3,
        )
        val vol = sampleBook("1", title = "Beyond Journey's End", readState = ReadState.Read).copy(
            series = SeriesRef(SeriesId("4"), "Frieren", "1", SeriesUnit.Volume),
        )
        val ch = sampleBook("2", title = "Dawn over Aureole").copy(
            series = SeriesRef(SeriesId("4"), "Frieren", "120", SeriesUnit.Chapter),
        )
        library.seriesBooksByUnit = { unit ->
            when (unit) {
                null -> ApiResult.Success(SeriesBooks(mixed, listOf(vol, ch)))
                SeriesUnitClass.Volume -> ApiResult.Success(SeriesBooks(mixed, listOf(vol)))
                SeriesUnitClass.Chapter -> ApiResult.Success(SeriesBooks(mixed, listOf(ch)))
            }
        }

        openSeries()

        compose.onNodeWithText("8 of 12 read · 7 volumes, 5 chapters").assertIsDisplayed()
        compose.onNodeWithContentDescription("Download the series").assertIsDisplayed()
        compose.onNodeWithText("All · 12").assertIsDisplayed()
        compose.onNodeWithText("Volumes · 7").assertIsDisplayed()
        compose.onNodeWithText("Chapters · 5").assertIsDisplayed()

        compose.onNodeWithTag(SeriesUnitVolumesChipTag).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("5 of 7 volumes read").assertIsDisplayed()
        compose.onNodeWithContentDescription("Download volumes").assertIsDisplayed()
        compose.onNodeWithTag("book-1").assertIsDisplayed()
        compose.onNodeWithTag("book-2").assertDoesNotExist()

        compose.onNodeWithTag(SeriesUnitChaptersChipTag).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("3 of 5 chapters read").assertIsDisplayed()
        compose.onNodeWithContentDescription("Download chapters").assertIsDisplayed()
        compose.onNodeWithTag("book-2").assertIsDisplayed()
        compose.onNodeWithTag("book-1").assertDoesNotExist()

        // Returning to All uses the in-memory cache without re-querying the server.
        compose.onNodeWithTag(SeriesUnitAllChipTag).performClick()
        compose.waitForIdle()
        assertThat(library.calls).containsExactly(
            "seriesBooks 4",
            "seriesBooks 4 volume",
            "seriesBooks 4 chapter",
        ).inOrder()
    }

    @Test
    fun `mixed issue-majority series labels the chapter tab Issues and download button Download issues`() {
        val comics = Series(
            id = SeriesId("9"),
            name = "Batman",
            authors = listOf("Scott Snyder"),
            bookCount = 8,
            readCount = 4,
            coverUrls = emptyList(),
            lastAddedAt = null,
            unitCounts = SeriesUnitCounts(volumes = 2, chapters = 0, issues = 6),
            ownedVolumes = 2,
            readVolumes = 2,
            ownedChapters = 6,
            readChapters = 2,
        )
        val issue = sampleBook("10", title = "I Am Gotham").copy(
            series = SeriesRef(SeriesId("9"), "Batman", "1", SeriesUnit.Issue, "2"),
        )
        library.seriesBooksByUnit = { ApiResult.Success(SeriesBooks(comics, listOf(issue))) }

        openSeries("9")

        compose.onNodeWithText("Issues · 6").assertIsDisplayed()
        compose.onNodeWithTag(SeriesUnitChaptersChipTag).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("2 of 6 issues read").assertIsDisplayed()
        compose.onNodeWithContentDescription("Download issues").assertIsDisplayed()

        // Opening the download confirmation sheet matches the active unit tab heading.
        compose.onNodeWithContentDescription("Download issues").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(SeriesSheetTag).assertIsDisplayed()
        compose.onNodeWithText("Download issues").assertIsDisplayed()
    }

    @Test
    fun `SeriesTile keeps uniform progress on mixed series and unit-specific progress on issue-only series`() {
        val mixed = Series(
            id = SeriesId("4"),
            name = "Frieren",
            authors = listOf("Kanehito Yamada"),
            bookCount = 12,
            readCount = 8,
            coverUrls = emptyList(),
            lastAddedAt = null,
            unitCounts = SeriesUnitCounts(volumes = 7, chapters = 5, issues = 0),
            ownedVolumes = 7,
            readVolumes = 5,
            ownedChapters = 5,
            readChapters = 3,
        )
        val issuesOnly = Series(
            id = SeriesId("9"),
            name = "Batman",
            authors = listOf("Scott Snyder"),
            bookCount = 8,
            readCount = 4,
            coverUrls = emptyList(),
            lastAddedAt = null,
            unitCounts = SeriesUnitCounts(volumes = 0, chapters = 0, issues = 8),
            ownedVolumes = 0,
            readVolumes = 0,
            ownedChapters = 8,
            readChapters = 4,
        )
        compose.setContent {
            LirelleTheme {
                SeriesTile(mixed, showCounts = true, onClick = {})
                SeriesTile(issuesOnly, showCounts = true, onClick = {})
            }
        }

        compose.onNodeWithText("8 of 12 read").assertIsDisplayed()
        compose.onNodeWithText("4 of 8 issues read").assertIsDisplayed()
    }

    @Test
    fun `delayed unit switch disables download button until the matching books arrive`() {
        val mixed = Series(
            id = SeriesId("4"),
            name = "Frieren",
            authors = listOf("Kanehito Yamada"),
            bookCount = 2,
            readCount = 0,
            coverUrls = emptyList(),
            lastAddedAt = null,
            unitCounts = SeriesUnitCounts(volumes = 1, chapters = 1, issues = 0),
            ownedVolumes = 1,
            readVolumes = 0,
            ownedChapters = 1,
            readChapters = 0,
        )
        val vol = sampleBook("1", title = "Vol 1").copy(
            series = SeriesRef(SeriesId("4"), "Frieren", "1", SeriesUnit.Volume),
        )
        val ch = sampleBook("2", title = "Ch 1").copy(
            series = SeriesRef(SeriesId("4"), "Frieren", "1", SeriesUnit.Chapter),
        )
        val pendingVolumes = CompletableDeferred<ApiResult<SeriesBooks>>()
        library.seriesBooksByUnit = { unit ->
            when (unit) {
                null -> ApiResult.Success(SeriesBooks(mixed, listOf(vol, ch)))
                SeriesUnitClass.Volume -> pendingVolumes.await()
                SeriesUnitClass.Chapter -> ApiResult.Success(SeriesBooks(mixed, listOf(ch)))
            }
        }

        openSeries()

        compose.onNodeWithTag(SeriesDownloadButtonTag).assertIsEnabled()
        compose.onNodeWithTag(SeriesUnitVolumesChipTag).performClick()
        compose.waitForIdle()

        // While Volumes is in flight, disable the download button so stale All books are not offered as Volumes.
        compose.onNodeWithTag(SeriesDownloadButtonTag).assertIsNotEnabled()
        compose.onNodeWithContentDescription("Download the series").assertIsDisplayed()

        pendingVolumes.complete(ApiResult.Success(SeriesBooks(mixed, listOf(vol))))
        compose.waitForIdle()
        compose.onNodeWithTag(SeriesDownloadButtonTag).assertIsEnabled()
        compose.onNodeWithContentDescription("Download volumes").assertIsDisplayed()
    }

    @Test
    fun `failed unit switch keeps filter chips accessible to return to cached tabs or retry`() {
        val mixed = Series(
            id = SeriesId("4"),
            name = "Frieren",
            authors = listOf("Kanehito Yamada"),
            bookCount = 2,
            readCount = 0,
            coverUrls = emptyList(),
            lastAddedAt = null,
            unitCounts = SeriesUnitCounts(volumes = 1, chapters = 1, issues = 0),
            ownedVolumes = 1,
            readVolumes = 0,
            ownedChapters = 1,
            readChapters = 0,
        )
        val vol = sampleBook("1", title = "Vol 1").copy(
            series = SeriesRef(SeriesId("4"), "Frieren", "1", SeriesUnit.Volume),
        )
        val ch = sampleBook("2", title = "Ch 1").copy(
            series = SeriesRef(SeriesId("4"), "Frieren", "1", SeriesUnit.Chapter),
        )
        var failChapters = true
        library.seriesBooksByUnit = { unit ->
            when (unit) {
                null -> ApiResult.Success(SeriesBooks(mixed, listOf(vol, ch)))
                SeriesUnitClass.Volume -> ApiResult.Success(SeriesBooks(mixed, listOf(vol)))
                SeriesUnitClass.Chapter -> if (failChapters) {
                    ApiResult.Failure(ApiError.ServerUnreachable)
                } else {
                    ApiResult.Success(SeriesBooks(mixed, listOf(ch)))
                }
            }
        }

        openSeries()

        compose.onNodeWithTag(SeriesUnitChaptersChipTag).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(SeriesUnitAllChipTag).assertIsDisplayed()
        compose.onNodeWithTag(SeriesDownloadButtonTag).assertIsNotEnabled()

        // Switching back to cached All restores the ready tab without another network request.
        compose.onNodeWithTag(SeriesUnitAllChipTag).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(SeriesDownloadButtonTag).assertIsEnabled()

        // Retrying Chapters once the server recovers loads the Chapters tab.
        failChapters = false
        compose.onNodeWithTag(SeriesUnitChaptersChipTag).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(SeriesDownloadButtonTag).assertIsEnabled()
        compose.onNodeWithContentDescription("Download chapters").assertIsDisplayed()
    }
}
