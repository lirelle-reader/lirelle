package app.tfdn.lirelle.feature.history

import android.content.Context
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import app.tfdn.lirelle.core.designsystem.LirelleTheme
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ui.R as UiR
import com.google.common.truth.Truth.assertThat
import kotlinx.datetime.LocalDate
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h3000dp-xhdpi")
class ReadDetailScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun show(
        state: ReadDetailUiState,
        onSetRating: (Float?) -> Unit = {},
        onOpenBook: (BookId) -> Unit = {},
        removal: ReadDetailRemovalActions = ReadDetailRemovalActions(),
    ) {
        compose.setContent {
            LirelleTheme {
                ReadDetailScreen(
                    state = state,
                    onSetRating = onSetRating,
                    onOpenBook = onOpenBook,
                    onBack = {},
                    onRetryMarks = {},
                    removal = removal,
                )
            }
        }
    }

    private fun text(id: Int) = context.getString(id)

    private fun starDescription(value: String) = context.getString(UiR.string.star_rating_rate_action, value)

    @Test
    fun `shows the header, the stars, the metadata, the marks and the open button`() {
        show(detailState())

        compose.onNodeWithText("A Wizard of Earthsea").assertIsDisplayed()
        compose.onNodeWithContentDescription(starDescription("5")).assertIsDisplayed()
        compose.onNodeWithText(text(UiR.string.star_rating_whole_hint)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.read_detail_time)).assertIsDisplayed()
        compose.onNodeWithText("9 h").assertIsDisplayed()
        compose.onNodeWithText(text(R.string.read_detail_sessions)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.read_detail_highlights)).assertIsDisplayed()
        compose.onNodeWithText("To light a candle is to cast a shadow.").assertIsDisplayed()
        compose.onNodeWithText(text(R.string.read_detail_journal)).assertIsDisplayed()
        compose.onNodeWithText("The ending changed everything.").assertIsDisplayed()
        compose.onNodeWithText(text(R.string.read_detail_open_book)).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `a star reports its value`() {
        var stars: Float? = null
        show(detailState(), onSetRating = { stars = it })

        compose.onNodeWithContentDescription(starDescription("4")).performClick()

        assertThat(stars).isEqualTo(4f)
    }

    @Test
    fun `the stars are disabled while saving`() {
        var stars: Float? = null
        show(detailState(rating = RatingUi.Editable(stars = 3f, saving = true)), onSetRating = { stars = it })

        val star = compose.onNodeWithContentDescription(starDescription("4"))
        star.assertIsNotEnabled()
        star.performClick()

        assertThat(stars).isNull()
    }

    @Test
    fun `the stars are enabled when idle`() {
        show(detailState())

        compose.onNodeWithContentDescription(starDescription("1")).assertIsEnabled()
    }

    @Test
    fun `the open button reports the book`() {
        var opened: BookId? = null
        show(detailState(), onOpenBook = { opened = it })

        compose.onNodeWithText(text(R.string.read_detail_open_book)).performScrollTo().performClick()

        assertThat(opened).isEqualTo(BookId("book-1"))
    }

    @Test
    fun `a read without a book has no open button`() {
        show(detailState(record = readRecord(1, "A Wizard of Earthsea").copy(bookId = null)))

        compose.onAllNodesWithText(text(R.string.read_detail_open_book)).assertCountEquals(0)
    }

    @Test
    fun `hidden marks show neither section`() {
        show(detailState(marks = MarksUi.Hidden))

        compose.onAllNodesWithText(text(R.string.read_detail_highlights)).assertCountEquals(0)
        compose.onAllNodesWithText(text(R.string.read_detail_journal)).assertCountEquals(0)
    }

    @Test
    fun `with every capability off, a read shows its day and opens its book, nothing more`() {
        show(
            detailState(
                record = finishedBook("0BK1", "First Tide", LocalDate(2026, 11, 21)),
                rating = RatingUi.Hidden,
                marks = MarksUi.Hidden,
                capabilities = FinishedBooksOnly,
            ),
        )

        compose.onNodeWithText("First Tide").assertIsDisplayed()
        compose.onNodeWithText(text(R.string.read_detail_dates)).assertIsDisplayed()
        listOf(R.string.read_detail_time, R.string.read_detail_sessions, R.string.read_detail_read_number)
            .forEach { compose.onAllNodesWithText(text(it)).assertCountEquals(0) }
        compose.onAllNodesWithText(text(UiR.string.star_rating_whole_hint)).assertCountEquals(0)
        compose.onAllNodesWithText(text(R.string.read_detail_highlights)).assertCountEquals(0)
        compose.onNodeWithText(text(R.string.read_detail_open_book)).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `a hidden rating shows no stars`() {
        show(detailState(rating = RatingUi.Hidden))

        compose.onAllNodesWithContentDescription(starDescription("1")).assertCountEquals(0)
        compose.onAllNodesWithText(text(UiR.string.star_rating_whole_hint)).assertCountEquals(0)
    }

    @Test
    fun `blank-text comic page notes show their note and optional page number`() {
        val pageNotes = app.tfdn.lirelle.core.history.model.ReadMarks(
            highlights = listOf(
                app.tfdn.lirelle.core.history.model.Highlight(
                    id = app.tfdn.lirelle.core.ids.MarkId("1"),
                    text = "",
                    note = "Great panel lighting",
                    chapterTitle = null,
                    pageNumber = 12,
                ),
                app.tfdn.lirelle.core.history.model.Highlight(
                    id = app.tfdn.lirelle.core.ids.MarkId("2"),
                    text = "",
                    note = "Note without pageno",
                    chapterTitle = null,
                    pageNumber = null,
                ),
            ),
            highlightCount = 2,
            journal = emptyList(),
            journalCount = 0,
        )
        show(detailState(marks = MarksUi.Loaded(pageNotes)))

        compose.onNodeWithText("Great panel lighting").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Page 12").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Note without pageno").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `removed book shows remove button and error message without open button`() {
        var requested = 0
        val removedRecord = readRecord(1, "Gone Book").copy(bookId = null, removed = true)
        show(
            state = detailState(
                record = removedRecord,
                removal = RemovalUi.Available(error = true),
            ),
            removal = ReadDetailRemovalActions(onRequest = { requested++ }),
        )

        compose.onAllNodesWithText(text(R.string.read_detail_open_book)).assertCountEquals(0)
        compose.onNodeWithText(text(R.string.read_detail_removed)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.read_detail_remove_error)).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Remove").performScrollTo().performClick()
        assertThat(requested).isEqualTo(1)
    }

    @Test
    fun `remove confirmation dialog reports confirm and cancel`() {
        var confirmed = 0
        var dismissed = 0
        val removedRecord = readRecord(1, "Gone Book").copy(bookId = null, removed = true)
        show(
            state = detailState(
                record = removedRecord,
                removal = RemovalUi.Available(confirming = true),
            ),
            removal = ReadDetailRemovalActions(
                onConfirm = { confirmed++ },
                onDismiss = { dismissed++ },
            ),
        )

        compose.onNodeWithText(text(R.string.read_detail_remove_confirm_title)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.read_detail_remove_confirm_body)).assertIsDisplayed()
        compose.onNode(hasText(text(R.string.read_detail_remove_confirm_action)) and hasAnyAncestor(isDialog()))
            .performClick()
        compose.onNode(hasText(text(R.string.read_detail_remove_cancel)) and hasAnyAncestor(isDialog()))
            .performClick()
        assertThat(confirmed).isEqualTo(1)
        assertThat(dismissed).isEqualTo(1)
    }
}
