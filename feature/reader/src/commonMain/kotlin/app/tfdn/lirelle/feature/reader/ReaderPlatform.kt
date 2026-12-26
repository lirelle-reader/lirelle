@file:Suppress("TooManyFunctions")

package app.tfdn.lirelle.feature.reader

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SliderState
import androidx.compose.runtime.Composable
import app.tfdn.lirelle.core.downloads.model.DownloadFormat
import app.tfdn.lirelle.core.downloads.model.TextName
import kotlin.time.Clock
import kotlin.time.Instant

@Composable
internal expect fun formatLocaleInt(value: Int): String

@Composable
internal expect fun formatLocaleFloat(value: Float): String

@Composable
internal expect fun formatByteSize(bytes: Long): String

@Composable
internal expect fun formatSampleTime(hour: Int, minute: Int): String

@Composable
internal expect fun rememberTimeText(now: () -> Long = { Clock.System.now().toEpochMilliseconds() }): String?

@Composable
internal expect fun rememberBatteryPercent(): Int?

@Composable
internal expect fun ReaderBackHandler(enabled: Boolean = true, onBack: () -> Unit)

internal expect fun secureRandomHex(byteCount: Int): String

internal expect fun constantTimeEquals(a: String, b: String): Boolean

@Composable
internal expect fun rememberOpenExternalUrl(): (String) -> Unit

@Composable
internal expect fun isLandscapeOrientation(): Boolean

@Composable
internal expect fun rememberDayFormatter(): (at: Instant, now: Instant) -> String

@Composable
internal expect fun formatDeviceCopySummary(
    formats: Collection<DownloadFormat>,
    textName: TextName,
    bytes: Long,
): String

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal expect fun rememberSliderState(
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
): SliderState

@Composable
internal expect fun readerPageInsets(): WindowInsets

@Composable
internal expect fun systemAnimates(): Boolean

internal expect fun logReaderDebug(tag: String, message: String)

internal expect val supportsVolumeKeys: Boolean
