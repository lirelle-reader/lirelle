package app.tfdn.lirelle.core.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import app.tfdn.lirelle.core.designsystem.LirelleTheme
import app.tfdn.lirelle.core.library.model.CawpileRating
import app.tfdn.lirelle.core.library.model.CawpileScores
import app.tfdn.lirelle.core.library.model.CawpileVariant
import app.tfdn.lirelle.core.testing.DeviceRule
import app.tfdn.lirelle.core.testing.assertAllTextFits
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.ParameterizedRobolectricTestRunner.Parameters
import org.robolectric.annotation.GraphicsMode

@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CawpileUiFitTest(screen: String, language: String, fontScale: Float) {

    @get:Rule(order = 0)
    val device = DeviceRule(qualifiers = "$language-$screen", fontScale = fontScale)

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `editor text fits without ellipsizing across phone and tablet up to 2x`() {
        val existing = CawpileRating(CawpileVariant.Fiction, CawpileScores(9, 10, 9, 8, 9, 8, 9), 8.9)
        compose.setContent {
            LirelleTheme {
                CawpileEditorContent(
                    bookTitle = "La Horde du Contrevent",
                    saved = existing,
                    currentStars = 5.0f,
                    halfStars = true,
                    saving = false,
                    error = false,
                    onSave = { _, _ -> },
                    onRemove = {},
                    onMatch = {},
                    onDismiss = {},
                    modifier = Modifier.padding(16.dp),
                )
            }
        }

        val wrapping = setOf(
            compose.activity.getString(R.string.cawpile_save),
            compose.activity.getString(R.string.cawpile_cancel),
            compose.activity.getString(R.string.cawpile_remove),
            compose.activity.getString(R.string.cawpile_match),
        )
        val texts = compose.assertAllTextFits(wrappingLabels = wrapping)
        assertThat(texts.filter { it.isEllipsized }).isEmpty()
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
