package app.tfdn.lirelle.feature.library.shelves

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.library.model.BookListSource
import app.tfdn.lirelle.core.ui.DetailScaffold
import app.tfdn.lirelle.feature.library.books.BookListScope
import app.tfdn.lirelle.feature.library.books.BookListScreen
import app.tfdn.lirelle.feature.library.books.BookListViewModel
import app.tfdn.lirelle.feature.library.resources.Res
import app.tfdn.lirelle.feature.library.resources.shelf_empty
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import org.jetbrains.compose.resources.stringResource

/** A collection or a smart list: its name, then its books with the sorts of the Books view. */
@Composable
fun ShelfScreen(
    source: BookListSource,
    name: String,
    onBack: () -> Unit,
    onOpenBook: (BookId) -> Unit,
    viewModel: BookListViewModel = assistedMetroViewModel<BookListViewModel, BookListViewModel.Factory>(
        key = "books-${BookListScope.shelf(source)}",
    ) { create(BookListScope.shelf(source)) },
    modifier: Modifier = Modifier,
) {
    DetailScaffold(title = name, onBack = onBack, modifier = modifier) {
        BookListScreen(
            scope = BookListScope.shelf(source),
            onOpenBook = onOpenBook,
            emptyText = stringResource(Res.string.shelf_empty),
            viewModel = viewModel,
        )
    }
}
