package app.tfdn.lirelle.feature.library.series

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tfdn.lirelle.core.designsystem.WrappingLabel
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.SeriesId
import app.tfdn.lirelle.core.library.model.Series
import app.tfdn.lirelle.core.library.model.SeriesUnitClass
import app.tfdn.lirelle.core.library.model.SeriesUnitCounts
import app.tfdn.lirelle.core.ui.BookCollection
import app.tfdn.lirelle.core.ui.DetailScaffold
import app.tfdn.lirelle.core.ui.FailedState
import app.tfdn.lirelle.core.ui.Loadable
import app.tfdn.lirelle.core.ui.LoadableContent
import app.tfdn.lirelle.core.ui.NotificationsQuestion
import app.tfdn.lirelle.core.ui.bookItemsOf
import app.tfdn.lirelle.core.ui.placeholderBookItems
import app.tfdn.lirelle.feature.library.books.PresentationButton
import app.tfdn.lirelle.feature.library.resources.Res
import app.tfdn.lirelle.feature.library.resources.series_breakdown_pair
import app.tfdn.lirelle.feature.library.resources.series_chapters_count
import app.tfdn.lirelle.feature.library.resources.series_download_button
import app.tfdn.lirelle.feature.library.resources.series_download_chapters
import app.tfdn.lirelle.feature.library.resources.series_download_issues
import app.tfdn.lirelle.feature.library.resources.series_download_volumes
import app.tfdn.lirelle.feature.library.resources.series_issues_count
import app.tfdn.lirelle.feature.library.resources.series_progress
import app.tfdn.lirelle.feature.library.resources.series_progress_chapters
import app.tfdn.lirelle.feature.library.resources.series_progress_issues
import app.tfdn.lirelle.feature.library.resources.series_progress_volumes
import app.tfdn.lirelle.feature.library.resources.series_progress_with_breakdown
import app.tfdn.lirelle.feature.library.resources.series_unit_all
import app.tfdn.lirelle.feature.library.resources.series_unit_chapters
import app.tfdn.lirelle.feature.library.resources.series_unit_chip_label
import app.tfdn.lirelle.feature.library.resources.series_unit_issues
import app.tfdn.lirelle.feature.library.resources.series_unit_volumes
import app.tfdn.lirelle.feature.library.resources.series_volumes_count
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import dev.zacsweers.metrox.viewmodel.metroViewModel
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

const val SeriesUnitAllChipTag = "series-unit-all"
const val SeriesUnitVolumesChipTag = "series-unit-volume"
const val SeriesUnitChaptersChipTag = "series-unit-chapter"

/**
 * A series: its authors, how much of it is read, the button that downloads it, optional unit filter chips for
 * mixed series (BookOrbit 3.11.0+), then its books in volume/run order.
 */
@Composable
fun SeriesScreen(
    seriesId: SeriesId,
    onBack: () -> Unit,
    onOpenBook: (BookId) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SeriesViewModel = assistedMetroViewModel<SeriesViewModel, SeriesViewModel.Factory>(
        key = "series-$seriesId",
    ) { create(seriesId.value) },
    downloads: SeriesDownloadViewModel = metroViewModel<SeriesDownloadViewModel>(key = "series-download-$seriesId"),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val download by downloads.state.collectAsStateWithLifecycle()
    // The books of the series shown (scoped to the active unit tab) are what its download offers.
    val shown = (state.content as? Loadable.Ready)?.value
    val downloadReady = !state.unitLoading && state.loadedUnit == state.selectedUnit
    LaunchedEffect(shown) { shown?.let(downloads::show) }
    NotificationsQuestion(download.askNotifications, downloads::notificationsHandled)
    DetailScaffold(
        // No title until the name is known: an empty one would be an empty heading.
        title = (state.content as? Loadable.Ready)?.value?.series?.name,
        onBack = onBack,
        modifier = modifier,
        actions = { PresentationButton(state.presentation, viewModel::onPresentation) },
    ) {
        LoadableContent(
            state = state.content,
            onRetry = viewModel::load,
            loading = { BookCollection(placeholderBookItems(), state.presentation, onOpenBook = {}) },
        ) { content ->
            BookCollection(
                items = bookItemsOf(content.books),
                presentation = state.presentation,
                onOpenBook = onOpenBook,
                showSeriesIndex = true,
                header = {
                    item(key = "heading") {
                        Column(
                            modifier = Modifier.padding(bottom = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            SeriesHeading(content.series, state.loadedUnit)
                            SeriesDownloadBlock(
                                state = download,
                                onClick = downloads::onButton,
                                labelRes = downloadLabelRes(state.loadedUnit, content.series.unitCounts),
                                enabled = downloadReady,
                            )
                            content.series.unitCounts?.takeIf { it.isMixed }?.let { counts ->
                                SeriesUnitFilterRow(
                                    counts = counts,
                                    selected = state.selectedUnit,
                                    onSelect = viewModel::onUnit,
                                )
                            }
                            if (state.unitLoading) {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                            state.unitError?.let { error ->
                                FailedState(error, onRetry = viewModel::retryUnit)
                            }
                        }
                    }
                },
            )
        }
    }
    if (downloadReady) {
        download.sheet?.let { sheet ->
            SeriesDownloadSheet(
                sheet = sheet,
                onDismiss = downloads::closeSheet,
                onRetry = downloads::retry,
                onConfirm = downloads::confirm,
                titleRes = downloadLabelRes(state.loadedUnit, shown?.series?.unitCounts),
            )
        }
    }
}

@Composable
private fun SeriesHeading(series: Series, selectedUnit: SeriesUnitClass?) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (series.authors.isNotEmpty()) {
            Text(series.authors.joinToString(), style = MaterialTheme.typography.bodyLarge)
        }
        Text(
            text = seriesHeadingProgress(series, selectedUnit),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LinearProgressIndicator(
            progress = { series.progressFor(selectedUnit) },
            modifier = Modifier.fillMaxWidth(),
            // No dot at the end of the track: on an unread series it reads as progress.
            drawStopIndicator = {},
        )
    }
}

@Composable
private fun seriesHeadingProgress(series: Series, selectedUnit: SeriesUnitClass?): String {
    val counts = series.unitCounts
    val prefersIssues = counts?.prefersIssues == true
    val (read, total) = series.countsFor(selectedUnit)
    return when {
        selectedUnit == SeriesUnitClass.Volume -> stringResource(Res.string.series_progress_volumes, read, total)
        selectedUnit == SeriesUnitClass.Chapter -> stringResource(
            if (prefersIssues) Res.string.series_progress_issues else Res.string.series_progress_chapters,
            read,
            total,
        )
        counts == null || !counts.hasChaptersOrIssues -> stringResource(Res.string.series_progress, read, total)
        counts.isChapterOnly -> stringResource(
            if (prefersIssues) Res.string.series_progress_issues else Res.string.series_progress_chapters,
            read,
            total,
        )
        else -> {
            val base = stringResource(Res.string.series_progress, read, total)
            val volumes = pluralStringResource(Res.plurals.series_volumes_count, counts.volumes, counts.volumes)
            val chaptersRes = if (prefersIssues) Res.plurals.series_issues_count else Res.plurals.series_chapters_count
            val chapters = pluralStringResource(chaptersRes, counts.chapterAndIssueCount, counts.chapterAndIssueCount)
            val breakdown = stringResource(Res.string.series_breakdown_pair, volumes, chapters)
            stringResource(Res.string.series_progress_with_breakdown, base, breakdown)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SeriesUnitFilterRow(
    counts: SeriesUnitCounts,
    selected: SeriesUnitClass?,
    onSelect: (SeriesUnitClass?) -> Unit,
) {
    val chapterLabel = stringResource(
        if (counts.prefersIssues) Res.string.series_unit_issues else Res.string.series_unit_chapters,
    )
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        val allLabel = stringResource(Res.string.series_unit_all)
        val volumesLabel = stringResource(Res.string.series_unit_volumes)
        UnitChip(
            tag = SeriesUnitAllChipTag,
            label = stringResource(Res.string.series_unit_chip_label, allLabel, counts.totalCount),
            selected = selected == null,
            onClick = { onSelect(null) },
        )
        UnitChip(
            tag = SeriesUnitVolumesChipTag,
            label = stringResource(Res.string.series_unit_chip_label, volumesLabel, counts.volumes),
            selected = selected == SeriesUnitClass.Volume,
            onClick = { onSelect(SeriesUnitClass.Volume) },
        )
        UnitChip(
            tag = SeriesUnitChaptersChipTag,
            label = stringResource(Res.string.series_unit_chip_label, chapterLabel, counts.chapterAndIssueCount),
            selected = selected == SeriesUnitClass.Chapter,
            onClick = { onSelect(SeriesUnitClass.Chapter) },
        )
    }
}

@Composable
private fun UnitChip(tag: String, label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        modifier = Modifier.testTag(tag),
        label = { WrappingLabel(label) },
        leadingIcon = if (selected) {
            {
                Icon(
                    imageVector = Icons.Outlined.Check,
                    contentDescription = null,
                    modifier = Modifier.size(FilterChipDefaults.IconSize),
                )
            }
        } else {
            null
        },
    )
}

private fun downloadLabelRes(selectedUnit: SeriesUnitClass?, counts: SeriesUnitCounts?): StringResource =
    when (selectedUnit) {
        null -> Res.string.series_download_button
        SeriesUnitClass.Volume -> Res.string.series_download_volumes
        SeriesUnitClass.Chapter -> if (counts?.prefersIssues == true) {
            Res.string.series_download_issues
        } else {
            Res.string.series_download_chapters
        }
    }
