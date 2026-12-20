package app.tfdn.lirelle.feature.comics

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SliderState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.tfdn.lirelle.core.downloads.model.DownloadFormat
import app.tfdn.lirelle.core.downloads.model.TextName
import kotlin.time.Instant

/**
 * What the comics reader does to its window while it is shown, all of it undone when it is left: the screen
 * stays on, and on Android the system bars are hidden while the reader's own bars are, and shown with them.
 *
 * @param barsOver whether the reader's bars are over the pages (always while the album opens).
 * @param darkGround whether what lies under the system bars is dark ([darkUnderSystemBars]).
 */
@Composable
internal expect fun ComicWindowEffects(barsOver: Boolean, darkGround: Boolean)

/** Whether the current build is debuggable: settings then offer to draw panel zones. */
@Composable
internal expect fun isBuildDebuggable(): Boolean

/** Platform back handler: intercepts system back on Android; no-op on iOS. */
@Composable
internal expect fun ComicsBackHandler(enabled: Boolean = true, onBack: () -> Unit)

/**
 * Whether the system animates what moves: false when the user turned animations off (or Reduce Motion on iOS),
 * for a spread that then goes to its stops at once. Read once, when the page view is first shown.
 */
@Composable
internal expect fun systemAnimates(): Boolean

/** Logs a debug message for panel-cutting diagnostics in debuggable builds. */
internal expect fun logPanelDebug(tag: String, message: String)

/** Formats a whole number using the device's current locale (e.g. `1,000` or `1 000`). */
@Composable
internal expect fun formatComicInt(value: Int): String

/** Formats the downloaded formats and byte size summary shown in the end-of-album device row. */
@Composable
internal expect fun formatComicDeviceCopySummary(
    formats: Collection<DownloadFormat>,
    textName: TextName,
    bytes: Long,
): String

/** Remembers a locale-aware day formatter for note timestamps. */
@Composable
internal expect fun rememberComicDayFormatter(): (at: Instant, now: Instant) -> String

/** Platform-bridged Material 3 slider with custom [thumb] and [track] (differs between Android M3 and CMP M3). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal expect fun ComicPlatformSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier,
    enabled: Boolean,
    onValueChangeFinished: () -> Unit,
    thumb: @Composable (SliderState) -> Unit,
    track: @Composable (SliderState) -> Unit,
)
