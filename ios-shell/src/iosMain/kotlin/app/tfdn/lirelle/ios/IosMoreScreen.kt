package app.tfdn.lirelle.ios

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.ReadId
import app.tfdn.lirelle.feature.history.HistoryRoute
import app.tfdn.lirelle.feature.history.ReadDetailRoute
import app.tfdn.lirelle.feature.history.achievements.AchievementsRoute
import app.tfdn.lirelle.feature.history.notebook.NotebookRoute
import app.tfdn.lirelle.ios.resources.Res
import app.tfdn.lirelle.ios.resources.more_achievements
import app.tfdn.lirelle.ios.resources.more_achievements_description
import app.tfdn.lirelle.ios.resources.more_achievements_progress
import app.tfdn.lirelle.ios.resources.more_history
import app.tfdn.lirelle.ios.resources.more_history_description
import app.tfdn.lirelle.ios.resources.more_notebook
import app.tfdn.lirelle.ios.resources.more_notebook_description
import app.tfdn.lirelle.ios.resources.more_notebook_progress
import app.tfdn.lirelle.ios.resources.sign_out
import app.tfdn.lirelle.ios.resources.sign_out_description
import app.tfdn.lirelle.ios.resources.tab_more
import dev.zacsweers.metrox.viewmodel.metroViewModel
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.stringResource

private val MoreContentMaxWidth = 600.dp
private const val PercentFactor = 100f

/** iOS More tab hosting reading history, notebook, achievements, and sign-out until Account/Settings land. */
@Composable
internal fun IosMoreRoute(
    onOpenHistory: () -> Unit,
    onOpenNotebook: () -> Unit,
    onOpenAchievements: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: IosMoreViewModel = metroViewModel(),
) {
    val notebook by viewModel.notebook.collectAsStateWithLifecycle()
    val achievements by viewModel.achievements.collectAsStateWithLifecycle()

    LaunchedEffect(viewModel) {
        viewModel.refreshNotebook()
        viewModel.refreshAchievements()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .safeDrawingPadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = MoreContentMaxWidth)
                .verticalScroll(rememberScrollState()),
        ) {
            Text(
                text = stringResource(Res.string.tab_more),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier
                    .padding(horizontal = 16.dp, vertical = 24.dp)
                    .semantics { heading() },
            )
            if (viewModel.history) {
                MoreRow(
                    icon = Icons.Outlined.History,
                    name = stringResource(Res.string.more_history),
                    about = stringResource(Res.string.more_history_description),
                    onClick = onOpenHistory,
                )
            }
            if (notebook.supported) {
                val summary = notebook.summary
                val supporting = if (summary != null) {
                    stringResource(Res.string.more_notebook_progress, summary.first, summary.second)
                } else {
                    stringResource(Res.string.more_notebook_description)
                }
                MoreRow(
                    icon = Icons.Outlined.Bookmarks,
                    name = stringResource(Res.string.more_notebook),
                    about = supporting,
                    onClick = onOpenNotebook,
                )
            }
            if (achievements.supported) {
                val progress = achievements.progress
                val supporting = if (progress != null && progress.second > 0) {
                    val (earned, total) = progress
                    val percent = ((earned.toFloat() / total.toFloat()) * PercentFactor).roundToInt()
                    stringResource(Res.string.more_achievements_progress, earned, total, percent)
                } else {
                    stringResource(Res.string.more_achievements_description)
                }
                MoreRow(
                    icon = Icons.Outlined.EmojiEvents,
                    name = stringResource(Res.string.more_achievements),
                    about = supporting,
                    onClick = onOpenAchievements,
                )
            }
            MoreRow(
                icon = Icons.AutoMirrored.Outlined.Logout,
                name = stringResource(Res.string.sign_out),
                about = stringResource(Res.string.sign_out_description),
                onClick = onSignOut,
            )
        }
    }
}

@Composable
private fun MoreRow(icon: ImageVector, name: String, about: String, onClick: () -> Unit) {
    ListItem(
        leadingContent = { Icon(icon, contentDescription = null) },
        headlineContent = { Text(name) },
        supportingContent = { Text(about) },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

@Composable
internal fun HistoryDetailHost(
    route: IosDetailRoute.HistoryArea,
    onBack: () -> Unit,
    onOpenBook: (BookId) -> Unit,
    onOpenRead: (ReadId, BookId?) -> Unit,
    onOpenAchievements: () -> Unit,
) {
    when (route) {
        IosDetailRoute.HistoryArea.History -> HistoryRoute(
            onOpenRead = onOpenRead,
            onBack = onBack,
            onOpenAchievements = onOpenAchievements,
        )
        is IosDetailRoute.HistoryArea.ReadDetail -> {
            val readOwner = remember(route) { ScopedViewModelStoreOwner() }
            DisposableEffect(readOwner) {
                onDispose { readOwner.viewModelStore.clear() }
            }
            CompositionLocalProvider(LocalViewModelStoreOwner provides readOwner) {
                ReadDetailRoute(
                    readId = route.readId,
                    bookId = route.bookId,
                    onOpenBook = onOpenBook,
                    onBack = onBack,
                )
            }
        }
        IosDetailRoute.HistoryArea.Notebook -> NotebookRoute(
            onBack = onBack,
            onOpenBook = onOpenBook,
        )
        IosDetailRoute.HistoryArea.Achievements -> AchievementsRoute(
            onBack = onBack,
            onOpenBook = onOpenBook,
        )
    }
}
