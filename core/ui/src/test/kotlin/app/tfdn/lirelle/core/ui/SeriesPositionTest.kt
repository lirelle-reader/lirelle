package app.tfdn.lirelle.core.ui

import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import app.tfdn.lirelle.core.designsystem.LirelleTheme
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.SeriesId
import app.tfdn.lirelle.core.library.model.NextVolume
import app.tfdn.lirelle.core.library.model.SeriesRef
import app.tfdn.lirelle.core.library.model.SeriesUnit
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en-w411dp-h891dp")
class SeriesPositionTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `cover badges and names format unclassified, volume, chapter, issue, and comic runs in English`() {
        val badges = mutableListOf<String?>()
        val lines = mutableListOf<String>()
        val spoken = mutableListOf<String?>()
        compose.setContent {
            LirelleTheme {
                badges += seriesCoverBadge("3", unit = null)
                badges += seriesCoverBadge("3", unit = SeriesUnit.Volume)
                badges += seriesCoverBadge("84", unit = SeriesUnit.Chapter)
                badges += seriesCoverBadge("5", unit = SeriesUnit.Chapter, volumeIndex = "2")
                badges += seriesCoverBadge("12", unit = SeriesUnit.Issue)
                badges += seriesCoverBadge("12", unit = SeriesUnit.Issue, volumeIndex = "2")

                lines += seriesNameWithPosition(SeriesRef(SeriesId("1"), "Dune", "3"))
                lines += seriesNameWithPosition(SeriesRef(SeriesId("2"), "Frieren", "3", SeriesUnit.Volume))
                lines += seriesNameWithPosition(SeriesRef(SeriesId("2"), "Frieren", "84", SeriesUnit.Chapter))
                lines += seriesNameWithPosition(SeriesRef(SeriesId("3"), "Batman", "12", SeriesUnit.Issue, "2"))

                spoken += seriesPositionSpoken("3", unit = null)
                spoken += seriesPositionSpoken("84", unit = SeriesUnit.Chapter)
                spoken += seriesPositionSpoken("12", unit = SeriesUnit.Issue, volumeIndex = "2")
            }
        }
        compose.waitForIdle()

        assertThat(badges).containsExactly("3", "Vol. 3", "Ch. 84", "Vol. 2 · Ch. 5", "#12", "v2 #12").inOrder()
        assertThat(lines).containsExactly("Dune #3", "Frieren · Vol. 3", "Frieren · Ch. 84", "Batman · v2 #12")
            .inOrder()
        assertThat(spoken).containsExactly("Volume 3", "Chapter 84", "Volume 2, Issue 12").inOrder()
    }

    @Test
    @Config(qualifiers = "fr-w411dp-h891dp")
    fun `cover badges, series lines, and spoken descriptions localize cleanly in French`() {
        val lines = mutableListOf<String>()
        val spoken = mutableListOf<String?>()
        compose.setContent {
            LirelleTheme {
                lines += seriesNameWithPosition(SeriesRef(SeriesId("1"), "Dune", "3"))
                lines += seriesNameWithPosition(SeriesRef(SeriesId("2"), "Frieren", "3", SeriesUnit.Volume))
                lines += seriesNameWithPosition(SeriesRef(SeriesId("3"), "Batman", "1", SeriesUnit.Issue, "2"))

                spoken += seriesPositionSpoken("3", unit = null)
                spoken += seriesPositionSpoken("84", unit = SeriesUnit.Chapter)
                spoken += seriesPositionSpoken("1", unit = SeriesUnit.Issue, volumeIndex = "2")
            }
        }
        compose.waitForIdle()

        assertThat(lines).containsExactly("Dune nº 3", "Frieren · Vol. 3", "Batman · v2 #1").inOrder()
        assertThat(spoken).containsExactly("Tome 3", "Chapitre 84", "Volume 2, Numéro 1").inOrder()
    }

    @Test
    fun `nextInSeriesSubtitle prefixes token unless title already contains it`() {
        val results = mutableListOf<String?>()
        compose.setContent {
            LirelleTheme {
                results += nextInSeriesSubtitle(NextVolume(BookId("1"), "Dune Messiah", "2"))
                results += nextInSeriesSubtitle(NextVolume(BookId("2"), "Gotham Girl", "2", SeriesUnit.Issue, "2"))
                results += nextInSeriesSubtitle(NextVolume(BookId("3"), "Frieren, Vol. 4", "4", SeriesUnit.Volume))
                results += nextInSeriesSubtitle(NextVolume(BookId("4"), null, "12", SeriesUnit.Chapter))
                Text("ok")
            }
        }
        compose.onNodeWithText("ok").assertIsDisplayed()

        assertThat(results).containsExactly(
            "Dune Messiah",
            "v2 #2 · Gotham Girl",
            "Frieren, Vol. 4",
            "Ch. 12",
        ).inOrder()
    }
}
