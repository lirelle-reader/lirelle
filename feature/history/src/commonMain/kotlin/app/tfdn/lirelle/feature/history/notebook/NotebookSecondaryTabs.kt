package app.tfdn.lirelle.feature.history.notebook

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.tfdn.lirelle.core.designsystem.WrappingLabel
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.library.model.NotebookBookLabel
import app.tfdn.lirelle.core.library.model.NotebookBookRow
import app.tfdn.lirelle.core.library.model.NotebookColorCount
import app.tfdn.lirelle.feature.history.resources.Res
import app.tfdn.lirelle.feature.history.resources.notebook_book_entries_count
import app.tfdn.lirelle.feature.history.resources.notebook_book_open
import app.tfdn.lirelle.feature.history.resources.notebook_books_empty
import app.tfdn.lirelle.feature.history.resources.notebook_error_load
import app.tfdn.lirelle.feature.history.resources.notebook_load_more
import app.tfdn.lirelle.feature.history.resources.notebook_on_this_day_empty
import app.tfdn.lirelle.feature.history.resources.notebook_retry
import app.tfdn.lirelle.feature.history.resources.notebook_review_empty
import app.tfdn.lirelle.feature.history.resources.notebook_review_heading
import app.tfdn.lirelle.feature.history.resources.notebook_review_next
import app.tfdn.lirelle.feature.history.resources.notebook_review_previous
import app.tfdn.lirelle.feature.history.resources.notebook_review_shuffle
import app.tfdn.lirelle.feature.history.resources.notebook_review_shuffled_heading
import org.jetbrains.compose.resources.stringResource

private val TabContentMaxWidth = 720.dp

@Composable
internal fun NotebookBooksTab(
    state: NotebookUiState,
    onSelectBook: (NotebookBookLabel) -> Unit,
    onOpenBook: (BookId) -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        when {
            state.booksLoading && state.books.isEmpty() -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                CircularProgressIndicator()
            }
            state.booksError && state.books.isEmpty() -> NotebookErrorBlock(onRetry)
            state.books.isEmpty() -> NotebookEmptyBlock(stringResource(Res.string.notebook_books_empty))
            else -> LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = TabContentMaxWidth),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(state.books, key = { it.book.id.value }) { row ->
                    NotebookBookCard(row, onSelectBook, onOpenBook)
                }
                if (state.booksNextCursor != null) {
                    item(key = "load-more-books") {
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            OutlinedButton(onClick = onLoadMore, enabled = !state.booksLoadingMore) {
                                WrappingLabel(stringResource(Res.string.notebook_load_more))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NotebookBookCard(
    row: NotebookBookRow,
    onSelectBook: (NotebookBookLabel) -> Unit,
    onOpenBook: (BookId) -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable { onSelectBook(row.book) },
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = row.book.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    row.book.author?.takeIf { it.isNotBlank() }?.let { author ->
                        Text(
                            text = author,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Text(
                    text = stringResource(Res.string.notebook_book_entries_count, row.totalEntries),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            if (row.colors.isNotEmpty()) {
                ColorMixBar(row.colors)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = formatNotebookDate(row.lastActivityAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = { onOpenBook(row.book.id) }) {
                    WrappingLabel(stringResource(Res.string.notebook_book_open))
                }
            }
        }
    }
}

@Composable
private fun ColorMixBar(colors: List<NotebookColorCount>) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(3.dp)),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        colors.forEach { item ->
            if (item.count > 0) {
                Box(
                    modifier = Modifier
                        .weight(item.count.toFloat())
                        .height(6.dp)
                        .background(parseHexColor(item.color)),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NotebookReviewTab(
    state: NotebookUiState,
    onStep: (Int) -> Unit,
    onShuffle: () -> Unit,
    onOpenBook: (BookId) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val deck = state.reviewDeck
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        when {
            state.reviewLoading && deck == null -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                CircularProgressIndicator()
            }
            state.reviewError && deck == null -> NotebookErrorBlock(onRetry)
            deck == null || deck.items.isEmpty() -> Box(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = stringResource(Res.string.notebook_review_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(onClick = onShuffle, enabled = !state.reviewLoading) {
                        Icon(Icons.Rounded.Shuffle, contentDescription = null)
                        WrappingLabel(stringResource(Res.string.notebook_review_shuffle))
                    }
                }
            }
            else -> {
                val index = state.reviewIndex.coerceIn(0, deck.items.lastIndex)
                val current = deck.items[index]
                val book = deck.books[current.bookId]
                Column(
                    modifier = Modifier
                        .widthIn(max = TabContentMaxWidth)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val headingRes = if (state.reviewShuffled) {
                            Res.string.notebook_review_shuffled_heading
                        } else {
                            Res.string.notebook_review_heading
                        }
                        Text(
                            text = stringResource(headingRes, index + 1, deck.items.size),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedButton(onClick = onShuffle, enabled = !state.reviewLoading) {
                            Icon(Icons.Rounded.Shuffle, contentDescription = null)
                            WrappingLabel(stringResource(Res.string.notebook_review_shuffle))
                        }
                    }

                    NotebookEntryCard(
                        entry = current,
                        book = book,
                        colorNames = state.colorNames,
                        onOpenBook = onOpenBook,
                    )

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = { onStep(-1) },
                            enabled = index > 0,
                        ) {
                            WrappingLabel(stringResource(Res.string.notebook_review_previous))
                        }
                        Button(
                            onClick = { onStep(1) },
                            enabled = index < deck.items.lastIndex,
                        ) {
                            WrappingLabel(stringResource(Res.string.notebook_review_next))
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun NotebookOnThisDayTab(
    state: NotebookUiState,
    onOpenBook: (BookId) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val data = state.onThisDay
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        when {
            state.onThisDayLoading && data == null -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                CircularProgressIndicator()
            }
            state.onThisDayError && data == null -> NotebookErrorBlock(onRetry)
            data == null || data.years.isEmpty() -> {
                NotebookEmptyBlock(stringResource(Res.string.notebook_on_this_day_empty))
            }
            else -> LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = TabContentMaxWidth),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                data.years.forEach { group ->
                    item(key = "year-${group.year}") {
                        Text(
                            text = group.year.toString(),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.semantics { heading() },
                        )
                    }
                    items(group.items, key = { "${group.year}-${it.key}" }) { entry ->
                        NotebookEntryCard(
                            entry = entry,
                            book = data.books[entry.bookId],
                            colorNames = state.colorNames,
                            onOpenBook = onOpenBook,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun NotebookErrorBlock(onRetry: () -> Unit) {
    Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(text = stringResource(Res.string.notebook_error_load), style = MaterialTheme.typography.bodyLarge)
            OutlinedButton(onClick = onRetry) {
                WrappingLabel(stringResource(Res.string.notebook_retry))
            }
        }
    }
}

@Composable
internal fun NotebookEmptyBlock(message: String) {
    Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
