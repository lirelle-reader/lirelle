package app.tfdn.lirelle.feature.player

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.tfdn.lirelle.core.designsystem.LirelleTheme
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.feature.player.controller.PlayerUiState
import app.tfdn.lirelle.feature.player.service.CastConnectionStatus
import app.tfdn.lirelle.feature.player.service.CastDeviceSummary
import app.tfdn.lirelle.feature.player.service.CastSessionExtras
import com.google.common.truth.Truth.assertThat
import androidx.compose.runtime.mutableStateOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CastSheetTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun pickerShowsDevicesAndConnectsOnTap() {
        var discoveryStarted = false
        var connectedId: String? = null
        val devices = (1..12).map { i ->
            CastDeviceSummary(id = "dev-$i", friendlyName = "Speaker $i", modelName = "Nest Audio")
        }
        val state = PlayerUiState(
            bookId = BookId("1"),
            title = "Project Hail Mary",
            cast = CastSessionExtras(discovering = true, devices = devices),
        )
        val actions = object : CastActions {
            override fun startCastDiscovery() {
                discoveryStarted = true
            }

            override fun connectCast(deviceId: String) {
                connectedId = deviceId
            }
        }

        rule.setContent {
            LirelleTheme {
                CastSheet(state = state, actions = actions, onDismiss = {})
            }
        }

        assertThat(discoveryStarted).isTrue()
        rule.onNodeWithText("Speaker 1").assertIsDisplayed().performClick()
        assertThat(connectedId).isEqualTo("dev-1")
    }

    @Test
    fun connectedSheetAllowsSwitchingAndStopping() {
        var disconnected = false
        val devices = listOf(
            CastDeviceSummary("tv-1", "Salon TV", "Chromecast", hasVideo = true),
            CastDeviceSummary("spk-1", "Cuisine", "Nest Audio"),
            CastDeviceSummary("spk-2", "Bureau", "Nest Mini"),
        )
        val state = PlayerUiState(
            bookId = BookId("1"),
            title = "Project Hail Mary",
            cast = CastSessionExtras(
                status = CastConnectionStatus.Connected,
                deviceId = "tv-1",
                deviceName = "Salon TV",
                volume = 0.65f,
                devices = devices,
            ),
        )
        val actions = object : CastActions {
            override fun disconnectCast() {
                disconnected = true
            }
        }

        rule.setContent {
            LirelleTheme {
                CastSheet(state = state, actions = actions, onDismiss = {})
            }
        }

        rule.onNodeWithText("Salon TV").assertIsDisplayed()
        rule.onNodeWithTag(CastVolumeSliderTag).assertIsDisplayed()
        rule.onNodeWithTag(CastSwitchButtonTag).assertIsDisplayed().performClick()
        rule.onNodeWithText("Cuisine").assertIsDisplayed()
        rule.onNodeWithText("Salon TV").assertIsDisplayed()

        // Navigate back to connected view and stop casting.
        rule.onNodeWithContentDescription("Back").performClick()
        rule.onNodeWithTag(CastStopButtonTag).performClick()
        assertThat(disconnected).isTrue()
    }

    @Test
    fun miniPlayerShowsActiveCastDevice() {
        val state = PlayerUiState(
            bookId = BookId("1"),
            title = "Project Hail Mary",
            chapterTitle = "Chapter 7",
            cast = CastSessionExtras(
                status = CastConnectionStatus.Connected,
                deviceId = "tv-1",
                deviceName = "Salon TV",
            ),
        )
        rule.setContent {
            LirelleTheme {
                MiniPlayerContent(
                    state = state,
                    onOpenPlayer = {},
                    onPlayPause = {},
                    onBack = {},
                    onRate = {},
                )
            }
        }
        rule.onNodeWithText("Salon TV · Chapter 7").assertIsDisplayed()
    }

    @Test
    fun castButtonHiddenOffLocalNetworkUnlessActive() {
        val uiState = mutableStateOf(
            PlayerUiState(
                bookId = BookId("1"),
                title = "Project Hail Mary",
                castAvailable = false,
            ),
        )
        rule.setContent {
            LirelleTheme {
                PlayerContent(
                    state = uiState.value,
                    actions = RecordingActions(),
                    onMinimise = {},
                    onOpenBook = {},
                    onOpenSettings = {},
                )
            }
        }
        rule.onNodeWithTag(PlayerCastButtonTag).assertDoesNotExist()

        uiState.value = uiState.value.copy(castAvailable = true)
        rule.onNodeWithTag(PlayerCastButtonTag).assertIsDisplayed()

        uiState.value = uiState.value.copy(
            castAvailable = false,
            cast = CastSessionExtras(
                status = CastConnectionStatus.Connected,
                deviceId = "tv-1",
                deviceName = "Salon TV",
            ),
        )
        rule.onNodeWithTag(PlayerCastButtonTag).assertIsDisplayed()
    }
}
