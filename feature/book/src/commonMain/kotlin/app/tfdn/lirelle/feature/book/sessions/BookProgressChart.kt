package app.tfdn.lirelle.feature.book.sessions

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.tfdn.lirelle.core.library.model.BookDailyMinutes
import app.tfdn.lirelle.core.library.model.BookProgressPoint
import app.tfdn.lirelle.core.library.model.BookSessionsStats
import app.tfdn.lirelle.feature.book.currentLocaleTag
import app.tfdn.lirelle.feature.book.formatShortDate
import app.tfdn.lirelle.feature.book.resources.Res
import app.tfdn.lirelle.feature.book.resources.sessions_chart_a11y
import app.tfdn.lirelle.feature.book.resources.sessions_chart_a11y_eta
import app.tfdn.lirelle.feature.book.resources.sessions_chart_legend_activity
import app.tfdn.lirelle.feature.book.resources.sessions_chart_legend_progress
import app.tfdn.lirelle.feature.book.resources.sessions_chart_legend_projection
import app.tfdn.lirelle.feature.book.resources.sessions_chart_projection_date
import app.tfdn.lirelle.feature.book.resources.sessions_chart_today
import kotlin.math.roundToInt
import kotlin.time.Clock
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.todayIn
import org.jetbrains.compose.resources.stringResource

private val ChartHeight = 104.dp
private val LightBarColor = Color(0xFF8FA2D6)
private val DarkBarColor = Color(0xFF4F64A3)
private val LightLineColor = Color(0xFF1F2A55)
private val DarkLineColor = Color(0xFFF2B544)
private val LightProjectionColor = Color(0xFFD69628)
private val DarkProjectionColor = Color(0xFFF2B544)
private const val DarkSurfaceThreshold = 0.5f
private const val MaxProjectionWidthFraction = 0.28f
private const val MinProjectionWidthFraction = 0.16f
private const val MidGridFraction = 0.5f
private const val BarSlotFillRatio = 0.65f
private const val BarMaxHeightFraction = 0.82f
private const val PercentScale = 100f

private data class ChartSeries(
    val firstDay: LocalDate,
    val lastRealDay: LocalDate,
    val daily: List<BookDailyMinutes>,
    val progress: List<BookProgressPoint>,
    val projectionDate: LocalDate?,
)

private data class ChartLayout(
    val firstDay: LocalDate,
    val realDays: Long,
    val realWidth: Float,
    val chartTop: Float,
    val chartBottom: Float,
    val chartHeight: Float,
)

private data class ChartPalette(
    val barColor: Color,
    val lineColor: Color,
    val projectionColor: Color,
    val gridColor: Color,
    val surfaceColor: Color,
    val projectionTint: Color,
)

/**
 * Combined daily activity histogram + progress curve + optional dashed completion projection to 100%.
 */
@Composable
internal fun BookProgressChart(
    stats: BookSessionsStats,
    estimate: BookPaceEstimate?,
    modifier: Modifier = Modifier,
) {
    val daily = stats.dailySummary.sortedBy { it.day }
    val progress = stats.progressPoints.sortedBy { it.day }
    if (daily.isEmpty() && progress.size < 2) return

    val localeTag = currentLocaleTag()
    val today = remember { Clock.System.todayIn(TimeZone.currentSystemDefault()) }
    val isDark = MaterialTheme.colorScheme.surface.luminance() < DarkSurfaceThreshold
    val palette = ChartPalette(
        barColor = if (isDark) DarkBarColor else LightBarColor,
        lineColor = if (isDark) DarkLineColor else LightLineColor,
        projectionColor = if (isDark) DarkProjectionColor else LightProjectionColor,
        gridColor = MaterialTheme.colorScheme.outlineVariant,
        surfaceColor = MaterialTheme.colorScheme.surface,
        projectionTint = (if (isDark) DarkProjectionColor else LightLineColor).copy(alpha = 0.08f),
    )

    val firstDay = listOfNotNull(daily.firstOrNull()?.day, progress.firstOrNull()?.day).minOrNull() ?: return
    val lastRealDay = listOfNotNull(daily.lastOrNull()?.day, progress.lastOrNull()?.day).maxOrNull() ?: return
    val projectionDate = estimate?.estimatedFinishDate?.takeIf { progress.isNotEmpty() && it > lastRealDay }
    val lastPercent = (stats.latestEndProgress ?: progress.lastOrNull()?.endProgress ?: 0.0).roundToInt()

    val a11yText = if (projectionDate != null) {
        stringResource(Res.string.sessions_chart_a11y_eta, lastPercent, formatShortDate(projectionDate, localeTag))
    } else {
        stringResource(Res.string.sessions_chart_a11y, lastPercent)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { contentDescription = a11yText },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val series = ChartSeries(firstDay, lastRealDay, daily, progress, projectionDate)
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(ChartHeight),
        ) {
            drawCombinedChart(series = series, palette = palette)
        }
        val projFraction = computeProjectionFraction(firstDay, lastRealDay, projectionDate)
        ChartAxisLabels(
            firstDay = firstDay,
            lastRealDay = lastRealDay,
            today = today,
            projectionDate = projectionDate,
            projectionFraction = projFraction,
            projectionColor = palette.projectionColor,
            localeTag = localeTag,
        )
        ChartLegendRow(
            hasBars = daily.isNotEmpty(),
            hasLine = progress.size >= 2,
            hasProjection = projectionDate != null,
            palette = palette,
        )
    }
}

private fun computeProjectionFraction(
    firstDay: LocalDate,
    lastRealDay: LocalDate,
    projectionDate: LocalDate?,
): Float {
    val proj = projectionDate ?: return 0f
    val realDays = (firstDay.daysUntil(lastRealDay).toLong() + 1L).coerceAtLeast(1L)
    val projDays = lastRealDay.daysUntil(proj).toLong().coerceAtLeast(1L)
    return (projDays.toFloat() / (realDays + projDays).toFloat())
        .coerceIn(MinProjectionWidthFraction, MaxProjectionWidthFraction)
}

private fun DrawScope.drawCombinedChart(series: ChartSeries, palette: ChartPalette) {
    val chartTop = 10.dp.toPx()
    val chartBottom = size.height - 6.dp.toPx()
    val chartHeight = (chartBottom - chartTop).coerceAtLeast(1f)

    val realDays = (series.firstDay.daysUntil(series.lastRealDay).toLong() + 1L).coerceAtLeast(1L)
    val projFraction = computeProjectionFraction(series.firstDay, series.lastRealDay, series.projectionDate)
    val realWidth = size.width * (1f - projFraction)

    val gridDash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))
    drawLine(palette.gridColor, Offset(0f, chartTop), Offset(size.width, chartTop), pathEffect = gridDash)
    drawLine(
        palette.gridColor.copy(alpha = MidGridFraction),
        Offset(0f, chartTop + chartHeight * MidGridFraction),
        Offset(size.width, chartTop + chartHeight * MidGridFraction),
        pathEffect = gridDash,
    )
    drawLine(palette.gridColor, Offset(0f, chartBottom), Offset(size.width, chartBottom))

    if (series.projectionDate != null) {
        drawRoundRect(
            color = palette.projectionTint,
            topLeft = Offset(realWidth, chartTop),
            size = Size(size.width - realWidth, chartHeight),
            cornerRadius = CornerRadius(4.dp.toPx()),
        )
    }

    val layout = ChartLayout(series.firstDay, realDays, realWidth, chartTop, chartBottom, chartHeight)
    drawHistogramBars(layout, series.daily, palette.barColor)
    drawProgressAndProjection(layout, series.progress, series.projectionDate != null, palette)
}

private fun dayToX(day: LocalDate, layout: ChartLayout): Float {
    val dayIdx = layout.firstDay.daysUntil(day).toLong().coerceIn(0L, layout.realDays - 1L)
    return if (layout.realDays == 1L) {
        layout.realWidth * MidGridFraction
    } else {
        (dayIdx + MidGridFraction) * (layout.realWidth / layout.realDays.toFloat())
    }
}

private fun DrawScope.drawHistogramBars(
    layout: ChartLayout,
    daily: List<BookDailyMinutes>,
    barColor: Color,
) {
    val maxMinutes = daily.maxOfOrNull { it.totalMinutes }?.takeIf { it > 0 } ?: return
    val slotWidth = (layout.realWidth / layout.realDays.toFloat()).coerceAtLeast(4.dp.toPx())
    val barWidth = (slotWidth * BarSlotFillRatio).coerceIn(3.dp.toPx(), 20.dp.toPx())
    val radius = CornerRadius(3.dp.toPx())

    daily.forEach { entry ->
        if (entry.totalMinutes <= 0) return@forEach
        val centerX = dayToX(entry.day, layout)
        val h = (entry.totalMinutes.toFloat() / maxMinutes.toFloat()) * (layout.chartHeight * BarMaxHeightFraction)
        val left = (centerX - barWidth / 2f).coerceIn(0f, layout.realWidth - barWidth)
        drawRoundRect(
            color = barColor,
            topLeft = Offset(left, layout.chartBottom - h),
            size = Size(barWidth, h.coerceAtLeast(3.dp.toPx())),
            cornerRadius = radius,
        )
    }
}

private fun DrawScope.drawProgressAndProjection(
    layout: ChartLayout,
    progress: List<BookProgressPoint>,
    hasProjection: Boolean,
    palette: ChartPalette,
) {
    if (progress.isEmpty()) return
    val offsets = progress.map { pt ->
        val x = dayToX(pt.day, layout)
        val y = layout.chartBottom - (pt.endProgress.toFloat() / PercentScale).coerceIn(0f, 1f) * layout.chartHeight
        Offset(x, y)
    }

    if (offsets.size >= 2) {
        val path = Path().apply {
            moveTo(offsets.first().x, offsets.first().y)
            offsets.drop(1).forEach { lineTo(it.x, it.y) }
        }
        drawPath(
            path = path,
            color = palette.lineColor,
            style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }

    val lastPt = offsets.last()
    if (hasProjection) {
        val targetPt = Offset(size.width - 6.dp.toPx(), layout.chartTop)
        drawLine(
            color = palette.projectionColor,
            start = lastPt,
            end = targetPt,
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx())),
        )
        drawCircle(color = palette.surfaceColor, radius = 4.dp.toPx(), center = targetPt)
        drawCircle(
            color = palette.projectionColor,
            radius = 4.dp.toPx(),
            center = targetPt,
            style = Stroke(width = 2.dp.toPx()),
        )
    }

    drawCircle(color = palette.lineColor, radius = 4.dp.toPx(), center = lastPt)
}

@Suppress("LongParameterList")
@Composable
private fun ChartAxisLabels(
    firstDay: LocalDate,
    lastRealDay: LocalDate,
    today: LocalDate,
    projectionDate: LocalDate?,
    projectionFraction: Float,
    projectionColor: Color,
    localeTag: String,
) {
    val endLabel = if (lastRealDay == today) {
        stringResource(Res.string.sessions_chart_today)
    } else {
        formatShortDate(lastRealDay, localeTag)
    }
    Row(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.weight((1f - projectionFraction).coerceAtLeast(MidGridFraction)),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = formatShortDate(firstDay, localeTag),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = endLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        if (projectionDate != null && projectionFraction > 0f) {
            Box(
                modifier = Modifier.weight(projectionFraction),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Text(
                    text = stringResource(
                        Res.string.sessions_chart_projection_date,
                        formatShortDate(projectionDate, localeTag),
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = projectionColor,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChartLegendRow(
    hasBars: Boolean,
    hasLine: Boolean,
    hasProjection: Boolean,
    palette: ChartPalette,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (hasBars) {
            LegendItem(
                indicator = { Box(Modifier.size(8.dp).clip(CircleShape).background(palette.barColor)) },
                label = stringResource(Res.string.sessions_chart_legend_activity),
            )
        }
        if (hasLine) {
            LegendItem(
                indicator = { Box(Modifier.width(14.dp).height(2.dp).background(palette.lineColor)) },
                label = stringResource(Res.string.sessions_chart_legend_progress),
            )
        }
        if (hasProjection) {
            LegendItem(
                indicator = {
                    Canvas(Modifier.width(14.dp).height(2.dp)) {
                        drawLine(
                            color = palette.projectionColor,
                            start = Offset(0f, size.height / 2f),
                            end = Offset(size.width, size.height / 2f),
                            strokeWidth = 2.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.dp.toPx())),
                        )
                    }
                },
                label = stringResource(Res.string.sessions_chart_legend_projection),
            )
        }
    }
}

@Composable
private fun LegendItem(indicator: @Composable () -> Unit, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        indicator()
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
