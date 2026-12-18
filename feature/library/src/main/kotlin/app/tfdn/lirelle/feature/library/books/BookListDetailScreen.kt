package app.tfdn.lirelle.feature.library.books

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ui.DetailScaffold
import app.tfdn.lirelle.feature.library.R
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel

/** A list of books on its own screen: the books of a genre, of a search, of a row of Home. */
@Composable
fun BookListDetailScreen(
    title: String,
    scope: BookListScope,
    onBack: () -> Unit,
    onOpenBook: (BookId) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: BookListViewModel = assistedMetroViewModel<BookListViewModel, BookListViewModel.Factory>(
        key = "books-$scope",
    ) { create(scope) },
) {
    // No title in the bar, where it would be cut: a genre or a searched text can be long, so it
    // is the first thing of the list, where it wraps.
    DetailScaffold(title = null, onBack = onBack, modifier = modifier, compactBar = true) {
        BookListScreen(
            scope = scope,
            onOpenBook = onOpenBook,
            emptyText = stringResource(R.string.books_empty_scope),
            heading = title,
            viewModel = viewModel,
        )
    }
}
