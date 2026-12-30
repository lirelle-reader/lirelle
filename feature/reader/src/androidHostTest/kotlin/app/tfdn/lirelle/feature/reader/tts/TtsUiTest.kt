package app.tfdn.lirelle.feature.reader.tts

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import app.tfdn.lirelle.core.designsystem.LirelleTheme
import app.tfdn.lirelle.core.designsystem.LocalWindowWidthClass
import app.tfdn.lirelle.core.designsystem.WindowWidthClass
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.library.model.LocalTtsProviderId
import app.tfdn.lirelle.core.library.model.TtsVoice
import app.tfdn.lirelle.core.library.model.TtsVoiceQuality
import app.tfdn.lirelle.core.testing.DeviceRule
import app.tfdn.lirelle.core.testing.assertAllTextFits
import app.tfdn.lirelle.feature.player.tts.TtsSessionState
import app.tfdn.lirelle.feature.player.tts.TtsSource
import app.tfdn.lirelle.feature.player.tts.TtsStatus
import app.tfdn.lirelle.feature.reader.RecordingActions
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.ParameterizedRobolectricTestRunner.Parameters
import org.robolectric.annotation.GraphicsMode

@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TtsUiTest(
    private val width: String,
    language: String,
    fontScale: Float,
    private val widthClass: WindowWidthClass,
) {

    @get:Rule(order = 0)
    val device = DeviceRule(qualifiers = "$language-$width", fontScale = fontScale)

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<ComponentActivity>()

    private fun sampleSession(
        status: TtsStatus = TtsStatus.Playing,
        source: TtsSource = TtsSource.Server,
        serverAvailable: Boolean = true,
        localAvailable: Boolean = true,
        voices: List<TtsVoice> = listOf(
            TtsVoice("ff_siwis", "Siwis", "ff_siwis", "French", "fr-FR", "Female", "kokoro", "Kokoro"),
            TtsVoice("af_heart", "Heart", "af_heart", "English", "en-US", "Female", "kokoro", "Kokoro"),
        ),
    ) = TtsSessionState(
        bookId = BookId("12"),
        fileId = FileId("1"),
        title = "The Name of the Wind",
        coverUrl = null,
        chapterIndex = 0,
        blockIndex = 1,
        blockCount = 24,
        blockText = "It was night again.",
        status = status,
        speed = 1.1,
        providerId = "kokoro",
        voiceId = voices.firstOrNull()?.id,
        voiceName = "Siwis (French)",
        voices = voices,
        source = source,
        serverAvailable = serverAvailable,
        localAvailable = localAvailable,
        bookLanguage = "fr",
    )

    @Test
    fun `tts overlay fits in playing loading error and detached states`() {
        val actions = RecordingActions()
        val states = listOf(
            ReaderTtsUi(available = true, session = sampleSession(TtsStatus.Playing), following = false),
            ReaderTtsUi(available = true, session = sampleSession(TtsStatus.Loading), following = true),
            ReaderTtsUi(available = true, session = sampleSession(TtsStatus.Error), following = true),
        )
        var current by mutableStateOf(states.first())
        compose.setContent {
            CompositionLocalProvider(LocalWindowWidthClass provides widthClass) {
                LirelleTheme {
                    ReaderTtsOverlay(tts = current, actions = actions)
                }
            }
        }
        states.forEach { state ->
            compose.runOnIdle { current = state }
            compose.assertAllTextFits(unbreakable = setOf("Siwis (French)"))
        }
    }

    @Test
    fun `controls tts dock fits in playing loading and error states`() {
        val actions = RecordingActions()
        val sessions = listOf(
            sampleSession(TtsStatus.Playing),
            sampleSession(TtsStatus.Loading),
            sampleSession(TtsStatus.Error),
        )
        var current by mutableStateOf(sessions.first())
        compose.setContent {
            CompositionLocalProvider(LocalWindowWidthClass provides widthClass) {
                LirelleTheme {
                    ControlsTtsDock(session = current, actions = actions)
                }
            }
        }
        sessions.forEach { session ->
            compose.runOnIdle { current = session }
            compose.assertAllTextFits(unbreakable = setOf("Siwis (French)"))
        }
    }

    @Test
    fun `tts settings sheet fits on phone and tablet`() {
        val actions = RecordingActions()
        val session = sampleSession()
        compose.setContent {
            CompositionLocalProvider(LocalWindowWidthClass provides widthClass) {
                LirelleTheme {
                    TtsSettingsSheet(session = session, actions = actions)
                }
            }
        }
        compose.assertAllTextFits(unbreakable = setOf("Siwis", "Heart", "fr-FR · Kokoro", "en-US · Kokoro"))
    }

    @Test
    fun `tts settings sheet with local voices and quality metadata fits`() {
        val actions = RecordingActions()
        val localVoices = listOf(
            TtsVoice(
                "local-fr",
                "Thomas",
                "Thomas",
                "French",
                "fr-FR",
                "Male",
                LocalTtsProviderId,
                "Device",
                isLocal = true,
                quality = TtsVoiceQuality.Enhanced,
            ),
            TtsVoice(
                "local-en",
                "Samantha",
                "Samantha",
                "English",
                "en-US",
                "Female",
                LocalTtsProviderId,
                "Device",
                isLocal = true,
                requiresNetwork = true,
                quality = TtsVoiceQuality.Premium,
            ),
        )
        val session = sampleSession(source = TtsSource.Local, voices = localVoices)
        compose.setContent {
            CompositionLocalProvider(LocalWindowWidthClass provides widthClass) {
                LirelleTheme {
                    TtsSettingsSheet(session = session, actions = actions)
                }
            }
        }
        compose.assertAllTextFits(unbreakable = setOf("Thomas", "Samantha"))
    }

    companion object {
        @JvmStatic
        @Parameters(name = "{0} {1} scale={2}")
        fun cases(): List<Array<Any>> = listOf(
            arrayOf("w360dp-h640dp", "en", 1.0f, WindowWidthClass.Compact),
            arrayOf("w360dp-h640dp", "fr", 2.0f, WindowWidthClass.Compact),
            arrayOf("w900dp-h600dp", "fr", 1.5f, WindowWidthClass.Expanded),
        )
    }
}
