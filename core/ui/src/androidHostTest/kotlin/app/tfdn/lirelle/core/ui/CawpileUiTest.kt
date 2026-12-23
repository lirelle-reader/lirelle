package app.tfdn.lirelle.core.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.tfdn.lirelle.core.designsystem.LirelleTheme
import app.tfdn.lirelle.core.library.model.CawpileRating
import app.tfdn.lirelle.core.library.model.CawpileScores
import app.tfdn.lirelle.core.library.model.CawpileSlot
import app.tfdn.lirelle.core.library.model.CawpileVariant
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CawpileUiTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun saveDisabledUntilAllSevenSlotsScoredAndPreservesAcrossVariantSwitch() {
        var saved: Pair<CawpileVariant, CawpileScores>? = null
        compose.setContent {
            LirelleTheme {
                CawpileEditorContent(
                    bookTitle = "La Horde du Contrevent",
                    saved = null,
                    currentStars = null,
                    halfStars = true,
                    saving = false,
                    error = false,
                    onSave = { v, s -> saved = v to s },
                    onRemove = {},
                    onMatch = {},
                    onDismiss = {},
                )
            }
        }

        compose.onNodeWithTag(CawpileSaveTag).performScrollTo().assertIsNotEnabled()
        CawpileSlot.entries.forEach { slot ->
            compose.onNodeWithTag(cawpileScoreButtonTag(slot, 8)).performScrollTo().performClick()
        }
        compose.onNodeWithTag(CawpileVariantNonFictionTag).performScrollTo().performClick()
        compose.onNodeWithTag(CawpileSaveTag).performScrollTo().assertIsEnabled().performClick()

        assertThat(saved).isEqualTo(
            CawpileVariant.NonFiction to CawpileScores(8, 8, 8, 8, 8, 8, 8),
        )
    }

    @Test
    fun divergedBannerOffersMatchAndRemoveCallsBack() {
        var matched = false
        var removed = false
        val existing = CawpileRating(CawpileVariant.Fiction, CawpileScores(9, 10, 9, 8, 9, 8, 9), 8.9)
        compose.setContent {
            LirelleTheme {
                CawpileEditorContent(
                    bookTitle = "La Horde du Contrevent",
                    saved = existing,
                    currentStars = 5.0f, // diverged from 4.5
                    halfStars = true,
                    saving = false,
                    error = false,
                    onSave = { _, _ -> },
                    onRemove = { removed = true },
                    onMatch = { matched = true },
                    onDismiss = {},
                )
            }
        }

        compose.onNodeWithTag(CawpileMatchTag).performScrollTo().performClick()
        compose.onNodeWithTag(CawpileRemoveTag).performScrollTo().performClick()

        assertThat(matched).isTrue()
        assertThat(removed).isTrue()
    }
}
