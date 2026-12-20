package app.tfdn.lirelle.feature.comics

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.tfdn.lirelle.core.ids.BookId
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.Flow

/**
 * Whether what lies under the system bars is dark: the reader's bars when they are over the pages, the ground
 * of the pages otherwise.
 *
 * @param barsOver whether the reader's bars are shown (always while the album opens).
 * @param bar the ground of the reader's bars.
 * @param page the ground of the pages.
 */
internal fun darkUnderSystemBars(barsOver: Boolean, bar: Color, page: Color): Boolean =
    (if (barsOver) bar else page).luminance() < DarkBelow

/** The luminance under which a ground is dark. The mid grey of the pages is: light icons read better on it. */
private const val DarkBelow = 0.5f

/**
 * What the reader has to know of the screen around it: the size of its window, at first and each time it
 * changes, whether it is in front, and whether the build is [debuggable].
 */
@Composable
internal fun ComicHostReports(host: ComicHostEvents, debuggable: Boolean = false) {
    LaunchedEffect(host, debuggable) { host.buildDebuggable(debuggable) }
    val size = LocalWindowInfo.current.containerSize
    val (width, height) = with(LocalDensity.current) { size.width.toDp() to size.height.toDp() }
    LaunchedEffect(host, width, height) { host.windowSize(width.value.roundToInt(), height.value.roundToInt()) }
    LifecycleResumeEffect(host) {
        host.onForeground()
        onPauseOrDispose { host.onBackground() }
    }
}

/** What the reader asks once: to be left, or the next album to be opened. */
@Composable
internal fun ComicReaderEvents(
    events: Flow<ComicReaderEvent>,
    onLeave: () -> Unit,
    onOpenNext: (bookId: BookId) -> Unit,
) {
    val leave by rememberUpdatedState(onLeave)
    val openNext by rememberUpdatedState(onOpenNext)
    LaunchedEffect(events) {
        events.collect { event ->
            when (event) {
                ComicReaderEvent.Leave -> leave()
                is ComicReaderEvent.OpenNext -> openNext(event.bookId)
            }
        }
    }
}
