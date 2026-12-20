package app.tfdn.lirelle.feature.comics

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.tfdn.lirelle.core.comics.settings.Direction
import app.tfdn.lirelle.feature.comics.notes.ComicNoteMarker
import app.tfdn.lirelle.feature.comics.notes.parseNoteColour
import kotlin.math.roundToInt
import app.tfdn.lirelle.feature.comics.resources.Res
import app.tfdn.lirelle.feature.comics.resources.comics_slider
import app.tfdn.lirelle.feature.comics.resources.comics_slider_value
import app.tfdn.lirelle.feature.comics.resources.comics_slider_value_two

const val ComicSliderTag = "comic-slider"

/** The thumb of the slider. */
const val ComicSliderThumbTag = "comic-slider-thumb"

/** The coloured page-note markers drawn along the slider track. */
const val ComicSliderMarkersTag = "comic-slider-markers"

private val TrackHeight = 4.dp
private val ThumbSize = 20.dp
private val MarkerRadius = 3.5.dp
private val MarkerRingWidth = 1.dp
private const val DisabledAlpha = 0.38f

/**
 * The slider over the pages of the album. Dragged, its thumb stays under the finger, between two pages as well,
 * and it tells the reader the nearest page each time it changes ([ComicNavigation.previewPage]), which the bar
 * then names; let go, the reader goes to that page ([ComicNavigation.goTo]) and the thumb stands on it. It runs
 * in the reading direction: from the right in an album read right to left. A screen reader hears "Page" and
 * "12 of 48", and moves it page by page, as the arrow keys do.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PageSlider(state: ComicReaderUiState, navigation: ComicNavigation, modifier: Modifier = Modifier) {
    val last = (state.pageCount - 1).coerceAtLeast(0)
    // Where the finger is, in pages, from the first move to the release: the reader's own preview comes after it.
    var dragged by remember { mutableStateOf<Float?>(null) }
    val page = dragged?.roundToInt() ?: state.previewPage ?: state.spread?.first ?: 0
    val name = stringResource(Res.string.comics_slider)
    val value = state.label?.let { sliderValue(it) }.orEmpty()
    val enabled = last > 0
    val accent = MaterialTheme.colorScheme.primary
    val direction =
        if (state.settings.direction == Direction.RightToLeft) LayoutDirection.Rtl else LayoutDirection.Ltr
    val pages = 0f..last.coerceAtLeast(1).toFloat()
    val steps = (last - 1).coerceAtLeast(0)
    // No steps: the thumb follows the finger between two pages.
    val sliderValue = dragged ?: page.toFloat()

    val markers = remember(state.notes.items, state.pageCount) { state.notes.markers(state.pageCount) }

    CompositionLocalProvider(LocalLayoutDirection provides direction) {
        Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            ComicPlatformSlider(
                value = sliderValue,
                onValueChange = {
                    val nearest = it.roundToInt().coerceIn(0, last)
                    if (nearest != dragged?.roundToInt()) navigation.previewPage(nearest)
                    dragged = it
                },
                valueRange = pages,
                modifier = Modifier
                    .testTag(ComicSliderTag)
                    .onPreviewKeyEvent { event ->
                        val to = keyStep(event.key, direction)?.let { (page + it).coerceIn(0, last) }
                        if (to != null && event.type == KeyEventType.KeyDown) {
                            navigation.previewPage(to)
                            navigation.goTo(to)
                        }
                        to != null
                    }
                    .semantics {
                        contentDescription = name
                        stateDescription = value
                        // A page at a time, wherever the thumb is between two of them.
                        progressBarRangeInfo = ProgressBarRangeInfo(page.toFloat(), pages, steps)
                    },
                enabled = enabled,
                onValueChangeFinished = {
                    dragged?.let { navigation.goTo(it.roundToInt().coerceIn(0, last)) }
                    dragged = null
                },
                thumb = { SliderThumb(accent, enabled) },
                track = { SliderTrack(it, enabled) },
            )
            if (enabled && markers.isNotEmpty()) {
                SliderNoteMarkers(
                    markers = markers,
                    lastPage = last,
                    rtl = direction == LayoutDirection.Rtl,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(ThumbSize)
                        .testTag(ComicSliderMarkersTag),
                )
            }
        }
    }
}

@Composable
private fun SliderThumb(accent: androidx.compose.ui.graphics.Color, enabled: Boolean) {
    Box(
        Modifier
            .size(ThumbSize)
            .testTag(ComicSliderThumbTag)
            .background(if (enabled) accent else accent.copy(alpha = DisabledAlpha), CircleShape),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SliderTrack(sliderState: SliderState, enabled: Boolean) {
    SliderDefaults.Track(
        sliderState = sliderState,
        modifier = Modifier.height(TrackHeight),
        enabled = enabled,
        drawStopIndicator = null,
        thumbTrackGapSize = 0.dp,
        trackInsideCornerSize = 0.dp,
    )
}

/** Small coloured dots placed just above the slider track at each noted page, matching thumb travel. */
@Composable
private fun SliderNoteMarkers(
    markers: List<ComicNoteMarker>,
    lastPage: Int,
    rtl: Boolean,
    modifier: Modifier = Modifier,
) {
    val ring = MaterialTheme.colorScheme.surface
    Canvas(modifier = modifier) {
        if (lastPage <= 0) return@Canvas
        val inset = (ThumbSize / 2).toPx()
        val span = (size.width - inset * 2).coerceAtLeast(0f)
        val radius = MarkerRadius.toPx()
        val ringWidth = MarkerRingWidth.toPx()
        val y = radius + ringWidth
        markers.forEach { marker ->
            val fraction = (marker.page.toFloat() / lastPage).coerceIn(0f, 1f)
            val x = if (rtl) size.width - inset - span * fraction else inset + span * fraction
            val centre = Offset(x, y)
            drawCircle(color = parseNoteColour(marker.color), radius = radius, center = centre)
            drawCircle(color = ring, radius = radius, center = centre, style = Stroke(width = ringWidth))
        }
    }
}

/**
 * How many pages an arrow key moves the slider by, null for another key: the arrow at the end of the reading
 * direction and the one up go forward.
 */
private fun keyStep(key: Key, direction: LayoutDirection): Int? {
    val towardsEnd = if (direction == LayoutDirection.Rtl) Key.DirectionLeft else Key.DirectionRight
    val towardsStart = if (direction == LayoutDirection.Rtl) Key.DirectionRight else Key.DirectionLeft
    return when (key) {
        towardsEnd, Key.DirectionUp -> 1
        towardsStart, Key.DirectionDown -> -1
        else -> null
    }
}

/** "12 of 48", or "12-13 of 48" with two pages. */
@Composable
private fun sliderValue(label: PageLabel): String = when (val last = label.last) {
    null -> stringResource(Res.string.comics_slider_value, label.first, label.count)
    else -> stringResource(Res.string.comics_slider_value_two, label.first, last, label.count)
}
