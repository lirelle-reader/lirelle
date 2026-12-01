package app.tfdn.lirelle.feature.library.series

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import app.tfdn.lirelle.core.designsystem.LirelleTheme
import app.tfdn.lirelle.core.downloads.DownloadSurroundings
import app.tfdn.lirelle.core.ids.SeriesId
import app.tfdn.lirelle.core.library.model.Series
import app.tfdn.lirelle.core.library.model.SeriesBooks
import app.tfdn.lirelle.core.library.model.SeriesRef
import app.tfdn.lirelle.core.library.model.SeriesUnit
import app.tfdn.lirelle.core.library.model.SeriesUnitCounts
import app.tfdn.lirelle.core.library.net.NetworkState
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.core.testing.DeviceRule
import app.tfdn.lirelle.core.testing.FakeLibraryRepository
import app.tfdn.lirelle.core.testing.InMemoryLibraryPreferences
import app.tfdn.lirelle.core.testing.assertAllTextFits
import app.tfdn.lirelle.core.testing.sampleBook
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.ParameterizedRobolectricTestRunner.Parameters
import org.robolectric.annotation.GraphicsMode

/** Mixed series unit filter chips, progress heading, and scoped download button fit at every width and text size. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SeriesUnitsTextFitTest(screenSize: String, language: String, fontScale: Float) {

    @get:Rule(order = 0)
    val device = DeviceRule(qualifiers = "$language-$screenSize", fontScale = fontScale)

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `mixed series heading, filter chips, and scoped download button never overflow`() {
        val library = FakeLibraryRepository()
        val series = Series(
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
        val books = listOf(
            sampleBook("1", title = "Frieren").copy(
                coverUrl = "https://example.invalid/1.jpg",
                series = SeriesRef(SeriesId("4"), "Frieren", "1", SeriesUnit.Volume),
            ),
            sampleBook("2", title = "Aureole").copy(
                coverUrl = "https://example.invalid/2.jpg",
                series = SeriesRef(SeriesId("4"), "Frieren", "120", SeriesUnit.Chapter),
            ),
        )
        library.seriesBooksByUnit = { ApiResult.Success(SeriesBooks(series, books)) }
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
        val viewModel = SeriesViewModel("4", library, InMemoryLibraryPreferences())

        compose.setContent {
            LirelleTheme {
                SeriesScreen(
                    seriesId = SeriesId("4"),
                    onBack = {},
                    onOpenBook = {},
                    viewModel = viewModel,
                    downloads = downloadVm,
                )
            }
        }
        compose.waitForIdle()
        compose.assertAllTextFits()

        compose.onNodeWithTag(SeriesUnitChaptersChipTag).performClick()
        compose.waitForIdle()
        compose.assertAllTextFits()
    }

    companion object {
        @JvmStatic
        @Parameters(name = "{0} {1} x{2}")
        fun cases(): List<Array<Any>> = listOf("w320dp-h640dp", "w411dp-h891dp", "w1280dp-h800dp").flatMap { screen ->
            listOf("en", "fr").flatMap { language ->
                listOf(1.0f, 2.0f).map { scale -> arrayOf<Any>(screen, language, scale) }
            }
        }
    }
}
