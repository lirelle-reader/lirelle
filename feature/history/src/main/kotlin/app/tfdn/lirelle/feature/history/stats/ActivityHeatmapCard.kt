package app.tfdn.lirelle.feature.history.stats

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.tfdn.lirelle.core.designsystem.WrappingLabel
import app.tfdn.lirelle.core.history.model.ActivityCalendar
import app.tfdn.lirelle.core.history.model.ActivityDayPoint
import app.tfdn.lirelle.feature.history.R
import java.time.Month as JavaMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.time.Clock
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.Month
import kotlinx.datetime.TimeZone
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.number
import kotlinx.datetime.plus
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.todayIn

private val HeatmapCardCorner = 14.dp
private val HeatmapLightEmpty = Color(0xFFEFECE3)
private val HeatmapLightLevel1 = Color(0xFFC9D4EE)
private val HeatmapLightLevel2 = Color(0xFF8FA2D6)
private val HeatmapLightLevel3 = Color(0xFF4D65A8)
private val HeatmapLightLevel4 = Color(0xFF1F2A55)
private val HeatmapDarkEmpty = Color(0xFF23283F)
private val HeatmapDarkLevel1 = Color(0xFF33406B)
private val HeatmapDarkLevel2 = Color(0xFF4F64A3)
private val HeatmapDarkLevel3 = Color(0xFF8DA2DC)
private val HeatmapDarkLevel4 = Color(0xFFF2B544)
private val HeatmapCellSize = 12.dp
private val HeatmapCellGap = 3.dp
private val HeatmapWeekStride = HeatmapCellSize + HeatmapCellGap
private val HeatmapMonthRowHeight = 16.dp
private val HeatmapAutoScrollOffset = 260.dp
private const val DaysInWeek = 7
private const val DarkSurfaceThreshold = 0.5f
private const val HeatmapLevel1Threshold = 900L
private const val HeatmapLevel2Threshold = 2700L
private const val HeatmapLevel3Threshold = 5400L

@Composable
internal fun HeatmapCard(
    calendar: ActivityCalendar,
    loading: Boolean,
    onSelectYear: (Int) -> Unit,
    onOpenDay: (LocalDate) -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(StatsHeatmapTag),
        shape = RoundedCornerShape(HeatmapCardCorner),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            HeatmapHeader(calendar = calendar, loading = loading, onSelectYear = onSelectYear)
            HeatmapGrid(calendar = calendar, onOpenDay = onOpenDay)
            Text(
                text = stringResource(R.string.stats_calendar_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HeatmapHeader(
    calendar: ActivityCalendar,
    loading: Boolean,
    onSelectYear: (Int) -> Unit,
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.stats_calendar_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() },
        )
        if (calendar.availableYears.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                calendar.availableYears.forEach { year ->
                    FilterChip(
                        selected = year == calendar.year,
                        onClick = { onSelectYear(year) },
                        enabled = !loading,
                        label = { WrappingLabel(year.toString()) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun HeatmapGrid(
    calendar: ActivityCalendar,
    onOpenDay: (LocalDate) -> Unit,
) {
    val byDate = remember(calendar.days) { calendar.days.associateBy { it.day } }
    val weeks = remember(calendar.year) { buildCalendarWeeks(calendar.year) }
    val today = remember { Clock.System.todayIn(TimeZone.currentSystemDefault()) }
    val isDark = MaterialTheme.colorScheme.surface.luminance() < DarkSurfaceThreshold
    val locale = LocalLocale.current.platformLocale
    val scrollState = rememberScrollState()
    val density = LocalDensity.current
    var scrolledForYear by remember(calendar.year) { mutableStateOf(false) }

    LaunchedEffect(calendar.year, scrollState.maxValue) {
        if (!scrolledForYear && scrollState.maxValue > 0) {
            val targetWeek = findTargetWeekIndex(calendar, weeks, today)
            val stridePx = with(density) { HeatmapWeekStride.toPx() }
            val viewportHintPx = with(density) { HeatmapAutoScrollOffset.toPx() }
            val targetPx = ((targetWeek + 1) * stridePx - viewportHintPx).roundToInt()
            scrollState.scrollTo(targetPx.coerceIn(0, scrollState.maxValue))
            scrolledForYear = true
        }
    }

    val monthStarts = remember(weeks, locale) { buildMonthStarts(weeks, locale) }
    val dateFormatter = remember(locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale) }
    val totalGridWidth = HeatmapWeekStride * weeks.size

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(scrollState),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .width(totalGridWidth)
                .height(HeatmapMonthRowHeight),
        ) {
            monthStarts.forEach { (weekIdx, label) ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.offset(x = HeatmapWeekStride * weekIdx),
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(HeatmapCellGap)) {
            weeks.forEach { week ->
                Column(verticalArrangement = Arrangement.spacedBy(HeatmapCellGap)) {
                    week.forEach { date ->
                        HeatmapDayCell(
                            date = date,
                            point = date?.let(byDate::get),
                            isToday = date == today,
                            isDark = isDark,
                            dateFormatter = dateFormatter,
                            onOpenDay = onOpenDay,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HeatmapDayCell(
    date: LocalDate?,
    point: ActivityDayPoint?,
    isToday: Boolean,
    isDark: Boolean,
    dateFormatter: DateTimeFormatter,
    onOpenDay: (LocalDate) -> Unit,
) {
    if (date == null) {
        Box(Modifier.size(HeatmapCellSize))
        return
    }
    val cellShape = RoundedCornerShape(3.dp)
    val borderMod = if (isToday) {
        Modifier.border(width = 1.5.dp, color = MaterialTheme.colorScheme.onSurface, shape = cellShape)
    } else {
        Modifier
    }
    val cellDescription = stringResource(
        R.string.stats_day_a11y,
        date.toJavaLocalDate().format(dateFormatter),
        formatStatsDuration(point?.totalSeconds ?: 0L),
    )
    Box(
        modifier = Modifier
            .size(HeatmapCellSize)
            .clip(cellShape)
            .background(heatmapColor(point, isDark))
            .then(borderMod)
            .semantics { contentDescription = cellDescription }
            .clickable { onOpenDay(date) },
    )
}

private fun findTargetWeekIndex(
    calendar: ActivityCalendar,
    weeks: List<List<LocalDate?>>,
    today: LocalDate,
): Int {
    val targetDate = if (calendar.year == today.year) {
        today
    } else {
        calendar.days.lastOrNull { it.totalSeconds > 0L }?.day
            ?: LocalDate(calendar.year, Month.DECEMBER, 1)
    }
    return weeks.indexOfFirst { week -> targetDate in week }
        .takeIf { it >= 0 } ?: weeks.lastIndex.coerceAtLeast(0)
}

private fun buildMonthStarts(
    weeks: List<List<LocalDate?>>,
    locale: Locale,
): List<Pair<Int, String>> = buildList {
    var lastMonth: Month? = null
    weeks.forEachIndexed { idx, week ->
        val firstOfMonth = week.filterNotNull().firstOrNull { it.day == 1 }
        val month = firstOfMonth?.month ?: if (idx == 0) week.filterNotNull().firstOrNull()?.month else null
        if (month != null && month != lastMonth) {
            add(idx to JavaMonth.of(month.number).getDisplayName(TextStyle.SHORT, locale).trimEnd('.'))
            lastMonth = month
        }
    }
}

private fun heatmapColor(point: ActivityDayPoint?, isDark: Boolean): Color {
    val seconds = point?.totalSeconds ?: 0L
    return if (isDark) {
        when {
            seconds <= 0L -> HeatmapDarkEmpty
            seconds < HeatmapLevel1Threshold -> HeatmapDarkLevel1
            seconds < HeatmapLevel2Threshold -> HeatmapDarkLevel2
            seconds < HeatmapLevel3Threshold -> HeatmapDarkLevel3
            else -> HeatmapDarkLevel4
        }
    } else {
        when {
            seconds <= 0L -> HeatmapLightEmpty
            seconds < HeatmapLevel1Threshold -> HeatmapLightLevel1
            seconds < HeatmapLevel2Threshold -> HeatmapLightLevel2
            seconds < HeatmapLevel3Threshold -> HeatmapLightLevel3
            else -> HeatmapLightLevel4
        }
    }
}

private const val LastDayOfDecember = 31

private fun buildCalendarWeeks(year: Int): List<List<LocalDate?>> {
    val start = LocalDate(year, Month.JANUARY, 1)
    val end = LocalDate(year, Month.DECEMBER, LastDayOfDecember)
    val leadingBlanks = (start.dayOfWeek.isoDayNumber - DayOfWeek.MONDAY.isoDayNumber + DaysInWeek) % DaysInWeek
    val cells = mutableListOf<LocalDate?>()
    repeat(leadingBlanks) { cells.add(null) }
    var cursor = start
    while (cursor <= end) {
        cells.add(cursor)
        cursor = cursor.plus(1, DateTimeUnit.DAY)
    }
    while (cells.size % DaysInWeek != 0) cells.add(null)
    return cells.chunked(DaysInWeek)
}
