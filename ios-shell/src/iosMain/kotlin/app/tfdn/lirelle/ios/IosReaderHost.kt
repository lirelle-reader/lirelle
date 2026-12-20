package app.tfdn.lirelle.ios

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import app.tfdn.lirelle.core.designsystem.SingleLineLabel
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.feature.reader.EndPanelSheet
import app.tfdn.lirelle.feature.reader.ReaderScreen
import app.tfdn.lirelle.feature.reader.ReaderSheets
import app.tfdn.lirelle.feature.reader.ReaderViewModel
import app.tfdn.lirelle.ios.resources.Res
import app.tfdn.lirelle.ios.resources.reader_coming_soon_close
import app.tfdn.lirelle.ios.resources.reader_coming_soon_message
import app.tfdn.lirelle.ios.resources.reader_coming_soon_title
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun ReaderDetailHost(
    route: IosDetailRoute.Reader,
    onBack: () -> Unit,
    onOpenBook: (BookId) -> Unit,
) {
    val readerOwner = remember(route) { ScopedViewModelStoreOwner() }
    DisposableEffect(readerOwner) {
        onDispose { readerOwner.viewModelStore.clear() }
    }
    CompositionLocalProvider(LocalViewModelStoreOwner provides readerOwner) {
        ReaderScreen(
            viewModel = assistedMetroViewModel<ReaderViewModel, ReaderViewModel.Factory>(
                key = "reader-${route.bookId}-${route.fromStart}",
            ) { create(route.bookId.value, route.fromStart, narrate = false) },
            onLeave = onBack,
            onOpenBook = { bookId ->
                onBack()
                onOpenBook(bookId)
            },
            sheets = { state, actions -> ReaderSheets(state, actions) },
            endPanel = { state, actions ->
                state.endPanel?.let { EndPanelSheet(it, state.title, state.colours, actions) }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReaderComingSoonSheet(onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(Res.string.reader_coming_soon_title),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = stringResource(Res.string.reader_coming_soon_message),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = onDismiss,
                modifier = Modifier.align(Alignment.End),
            ) {
                SingleLineLabel(stringResource(Res.string.reader_coming_soon_close))
            }
        }
    }
}
