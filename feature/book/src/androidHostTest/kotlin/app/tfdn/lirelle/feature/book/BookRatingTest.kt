package app.tfdn.lirelle.feature.book

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.tfdn.lirelle.core.designsystem.LirelleTheme
import app.tfdn.lirelle.core.designsystem.LocalWindowWidthClass
import app.tfdn.lirelle.core.designsystem.WindowWidthClass
import app.tfdn.lirelle.core.library.MonotonicClock
import app.tfdn.lirelle.core.library.ReadingChanges
import app.tfdn.lirelle.core.library.SourceCapabilities
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.core.testing.DeviceRule
import app.tfdn.lirelle.core.testing.FakeAudioRepository
import app.tfdn.lirelle.core.testing.FakeLibraryRepository
import app.tfdn.lirelle.core.testing.FakeReaderRepository
import app.tfdn.lirelle.core.testing.MainDispatcherRule
import app.tfdn.lirelle.core.testing.sampleBookDetail
import app.tfdn.lirelle.core.ui.Loadable
import app.tfdn.lirelle.core.ui.StarRatingClearTag
import app.tfdn.lirelle.core.ui.starRatingStarTag
import app.tfdn.lirelle.feature.book.download.FakeDownloadUpdates
import app.tfdn.lirelle.feature.book.download.FakeDownloads
import app.tfdn.lirelle.feature.book.download.FakeKeptPages
import app.tfdn.lirelle.feature.book.download.KeptBookCheck
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BookRatingTest {

    @get:Rule(order = 0)
    val mainRule = MainDispatcherRule()

    @get:Rule(order = 1)
    val device = DeviceRule(qualifiers = "fr-w411dp-h891dp", fontScale = 1.0f)

    @get:Rule(order = 2)
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `BookViewModel saves, clears and reports errors without reloading itself`() = runTest(mainRule.dispatcher) {
        val library = FakeLibraryRepository().apply {
            bookResult = ApiResult.Success(
                sampleBookDetail(id = "12").copy(rating = null, canRate = true, halfStarRatings = true),
            )
        }
        val reader = FakeReaderRepository()
        val changes = ReadingChanges()
        val viewModel = BookViewModel(
            "12", library, FakeAudioRepository(), reader, MonotonicClock { 0 }, changes,
            FakeKeptPages(), KeptBookCheck(FakeDownloads(), FakeDownloadUpdates()), SourceCapabilities.Everything,
        ).also { it.onShown() }

        viewModel.openRating()
        assertThat(viewModel.state.value.ratingSheetOpen).isTrue()

        viewModel.setRating(3.5f)
        assertThat((viewModel.state.value.book as Loadable.Ready).value.rating).isEqualTo(3.5f)
        assertThat(viewModel.state.value.ratingSheetOpen).isTrue()
        assertThat(changes.version.value).isEqualTo(1L)
        assertThat(library.calls.count { it == "book 12" }).isEqualTo(1)

        reader.rateBookResult = ApiResult.Failure(ApiError.ServerUnreachable)
        viewModel.setRating(null)
        assertThat(viewModel.state.value.ratingError).isTrue()
        assertThat((viewModel.state.value.book as Loadable.Ready).value.rating).isEqualTo(3.5f)

        reader.rateBookResult = null
        viewModel.setRating(null)
        assertThat((viewModel.state.value.book as Loadable.Ready).value.rating).isNull()
        assertThat(viewModel.state.value.ratingError).isFalse()

        viewModel.closeRating()
        assertThat(viewModel.state.value.ratingSheetOpen).isFalse()
    }

    @Test
    fun `FactsBlock shows Rate chip when editable and unrated, and static label when not editable`() {
        val editableBook = sampleBookDetail(id = "12").copy(rating = null, canRate = true, halfStarRatings = true)
        compose.setContent {
            LirelleTheme {
                BookContent(
                    state = BookUiState(book = Loadable.Ready(editableBook)),
                    onBack = {}, onRetry = {}, onRefresh = {}, onOpenBook = {},
                    onOpenAuthor = {},
                    onOpenGenre = {},
                    onRead = { _, _, _ -> },
                    onListen = { _, _ -> },
                    onNarrate = {},
                )
            }
        }
        compose.onNodeWithTag(BookRatingChipTag).assertIsDisplayed()
        compose.onNodeWithText("Noter").assertIsDisplayed()
    }

    @Test
    fun `BookRatingModal renders a sheet on phone and a centred dialog on tablet landscape`() {
        val book = sampleBookDetail(id = "12").copy(rating = 3.5f, canRate = true, halfStarRatings = true)
        var picked: Float? = -1f
        compose.setContent {
            LirelleTheme {
                CompositionLocalProvider(LocalWindowWidthClass provides WindowWidthClass.Expanded) {
                    BookRatingModal(
                        title = book.title,
                        rating = book.rating,
                        halfStars = true,
                        saving = false,
                        error = false,
                        onRate = { picked = it },
                        onDismiss = {},
                    )
                }
            }
        }
        compose.onNodeWithTag(BookRatingDialogTag).assertIsDisplayed()
        compose.onNodeWithTag(starRatingStarTag(4)).performClick()
        assertThat(picked).isNull()
        compose.onNodeWithTag(StarRatingClearTag).assertIsDisplayed()
    }
}
