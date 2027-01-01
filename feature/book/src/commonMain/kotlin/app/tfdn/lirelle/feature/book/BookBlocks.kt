package app.tfdn.lirelle.feature.book

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.tfdn.lirelle.core.designsystem.WrappingLabel
import app.tfdn.lirelle.core.library.model.BookDetail
import app.tfdn.lirelle.core.library.model.BookReading
import app.tfdn.lirelle.core.library.model.ReadState
import app.tfdn.lirelle.core.ui.CawpileChip
import app.tfdn.lirelle.core.ui.CollapsibleText
import app.tfdn.lirelle.core.ui.resources.Res as UiRes
import app.tfdn.lirelle.core.ui.resources.story_guide_title
import app.tfdn.lirelle.feature.book.resources.Res
import app.tfdn.lirelle.feature.book.resources.detail_added
import app.tfdn.lirelle.feature.book.resources.detail_collections
import app.tfdn.lirelle.feature.book.resources.detail_isbn
import app.tfdn.lirelle.feature.book.resources.detail_library
import app.tfdn.lirelle.feature.book.resources.detail_narrators
import app.tfdn.lirelle.feature.book.resources.detail_publisher
import app.tfdn.lirelle.feature.book.resources.fact_pages
import app.tfdn.lirelle.feature.book.resources.fact_rating
import app.tfdn.lirelle.feature.book.resources.fact_rating_description
import app.tfdn.lirelle.feature.book.resources.fact_rating_edit_description
import app.tfdn.lirelle.feature.book.resources.fact_rating_rate
import app.tfdn.lirelle.feature.book.resources.fact_rating_rate_description
import app.tfdn.lirelle.feature.book.resources.read_state_abandoned
import app.tfdn.lirelle.feature.book.resources.read_state_read
import app.tfdn.lirelle.feature.book.resources.read_state_reading
import app.tfdn.lirelle.feature.book.resources.read_state_unread
import app.tfdn.lirelle.feature.book.resources.read_state_want_to_read
import app.tfdn.lirelle.feature.book.resources.reading_last_read
import app.tfdn.lirelle.feature.book.resources.reading_page
import app.tfdn.lirelle.feature.book.resources.reading_progress
import app.tfdn.lirelle.feature.book.resources.reading_progress_value
import app.tfdn.lirelle.feature.book.resources.reading_sessions
import app.tfdn.lirelle.feature.book.resources.reading_started
import app.tfdn.lirelle.feature.book.resources.reading_status
import app.tfdn.lirelle.feature.book.resources.reading_time
import app.tfdn.lirelle.feature.book.resources.reading_view_sessions
import app.tfdn.lirelle.feature.book.resources.section_about
import app.tfdn.lirelle.feature.book.resources.section_details
import app.tfdn.lirelle.feature.book.resources.section_reading
import app.tfdn.lirelle.feature.book.sessions.ReadingViewSessionsTag
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

// ---------- 3. Facts ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FactsBlock(
    book: BookDetail,
    ratings: Boolean = true,
    onEditRating: (() -> Unit)? = null,
    showCawpile: Boolean = false,
    onEditCawpile: (() -> Unit)? = null,
) {
    val locale = currentLocaleTag()
    val rating = book.rating?.takeIf { ratings }?.let { ratingText(it, locale) }
    val editable = ratings && onEditRating != null
    val visibleCawpile = ratings && showCawpile && (onEditCawpile != null || book.cawpile != null)
    val facts = bookFactLabels(book, locale)
    val hasRatings = editable || rating != null || visibleCawpile
    if (!hasRatings && facts.isEmpty()) return
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        RatingFactChips(
            book = book,
            rating = rating,
            onEditRating = onEditRating.takeIf { editable },
            visibleCawpile = visibleCawpile,
            onEditCawpile = onEditCawpile,
        )
        facts.forEach { Label(it) }
    }
}

@Composable
private fun bookFactLabels(book: BookDetail, locale: String): List<String> {
    val published = listOfNotNull(book.publishedYear?.toString(), book.publisher).joinToString(" · ")
    return listOfNotNull(
        book.pageCount?.let { pluralStringResource(Res.plurals.fact_pages, it, it) },
        published.takeIf { it.isNotEmpty() },
        book.language?.takeIf { it.isNotBlank() }?.let { languageName(it, locale) },
    )
}

@Composable
private fun RatingFactChips(
    book: BookDetail,
    rating: String?,
    onEditRating: (() -> Unit)?,
    visibleCawpile: Boolean,
    onEditCawpile: (() -> Unit)?,
) {
    if (onEditRating != null) {
        RatingChip(rating = rating, onClick = onEditRating)
    } else if (rating != null) {
        val description = stringResource(Res.string.fact_rating_description, rating)
        Label(
            text = stringResource(Res.string.fact_rating, rating),
            modifier = Modifier.semantics { contentDescription = description },
            leading = { Icon(Icons.Outlined.Star, contentDescription = null) },
        )
    }
    if (visibleCawpile) {
        CawpileChip(
            cawpile = book.cawpile,
            currentStars = book.rating,
            halfStars = book.cawpileHalfStars,
            onClick = onEditCawpile,
            compactEmptyLabel = true,
        )
    }
}

/** Interactive rating chip in [FactsBlock], styled with an outline like [GenreLink] to signal clickability. */
@Composable
private fun RatingChip(rating: String?, onClick: () -> Unit) {
    val description = if (rating != null) {
        stringResource(Res.string.fact_rating_edit_description, rating)
    } else {
        stringResource(Res.string.fact_rating_rate_description)
    }
    val label = rating?.let { stringResource(Res.string.fact_rating, it) }
        ?: stringResource(Res.string.fact_rating_rate)
    Surface(
        onClick = onClick,
        modifier = Modifier
            .testTag(BookRatingChipTag)
            .semantics { contentDescription = description },
        shape = RoundedCornerShape(8.dp),
        color = if (rating != null) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.primary,
        border = BorderStroke(
            width = 1.dp,
            color = if (rating != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = if (rating != null) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                contentDescription = null,
            )
            Text(text = label, style = MaterialTheme.typography.labelLarge)
        }
    }
}

// ---------- 4. My reading ----------

internal fun ReadState.labelRes(): StringResource = when (this) {
    ReadState.Unread -> Res.string.read_state_unread
    ReadState.WantToRead -> Res.string.read_state_want_to_read
    ReadState.Reading -> Res.string.read_state_reading
    ReadState.Read -> Res.string.read_state_read
    ReadState.Abandoned -> Res.string.read_state_abandoned
}

internal const val ReadingPageTag = "book-reading-page"
internal const val ReadingStoryGuideTag = "book-story-guide"

/**
 * Not shown for a book that was never opened and has no status of interest. Under the bar, the page a comic
 * is at: its number alone, the server giving no count of pages here.
 *
 * @param positionNote on a page built without the server, the progress is the device's position: what says so.
 * @param sessions false for a source without reading sessions: no time read, no sessions, and they alone do not
 *   make the block shown.
 */
@Composable
internal fun ReadingBlock(
    book: BookDetail,
    reading: BookReading?,
    positionNote: StringResource? = null,
    sessions: Boolean = true,
    readState: ReadState? = book.readState,
    onOpenSessions: (() -> Unit)? = null,
    onOpenStoryGuide: (() -> Unit)? = null,
) {
    val status = readState?.takeIf { it != ReadState.Unread }
    val hasReading = if (sessions) reading?.hasAny == true else reading?.progressPercent != null
    val hasReadingFacts = hasReading || status != null || book.startedAt != null
    if (!hasReadingFacts && onOpenStoryGuide == null) return
    val locale = currentLocaleTag()
    Section(Res.string.section_reading, tag = "book-reading") {
        ReadingProgressDetails(reading = reading, positionNote = positionNote)
        status?.let { Fact(Res.string.reading_status, stringResource(it.labelRes())) }
        reading?.lastReadAt?.let { Fact(Res.string.reading_last_read, dateText(it, locale)) }
        if (sessions) {
            reading?.totalSeconds?.takeIf { it > 0 }?.let { Fact(Res.string.reading_time, durationText(it)) }
            reading?.sessionCount?.takeIf { it > 0 }?.let { Fact(Res.string.reading_sessions, it.toString()) }
        }
        book.startedAt?.let { Fact(Res.string.reading_started, dateText(it, locale)) }
        ReadingActionsRow(
            sessions = sessions,
            reading = reading,
            onOpenSessions = onOpenSessions,
            onOpenStoryGuide = onOpenStoryGuide,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReadingActionsRow(
    sessions: Boolean,
    reading: BookReading?,
    onOpenSessions: (() -> Unit)?,
    onOpenStoryGuide: (() -> Unit)?,
) {
    val showSessions = sessions && onOpenSessions != null && (reading?.sessionCount ?: 0) > 0
    if (!showSessions && onOpenStoryGuide == null) return
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (showSessions && onOpenSessions != null) {
            OutlinedButton(
                onClick = onOpenSessions,
                modifier = Modifier.testTag(ReadingViewSessionsTag),
            ) {
                WrappingLabel(stringResource(Res.string.reading_view_sessions))
            }
        }
        if (onOpenStoryGuide != null) {
            OutlinedButton(
                onClick = onOpenStoryGuide,
                modifier = Modifier.testTag(ReadingStoryGuideTag),
            ) {
                Icon(
                    imageVector = Icons.Outlined.AutoStories,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                WrappingLabel(stringResource(UiRes.string.story_guide_title))
            }
        }
    }
}

@Composable
private fun ReadingProgressDetails(reading: BookReading?, positionNote: StringResource?) {
    val percent = reading?.progressPercent ?: return
    Fact(Res.string.reading_progress, stringResource(Res.string.reading_progress_value, percent))
    LinearProgressIndicator(
        progress = { percent / PercentMax },
        modifier = Modifier.fillMaxWidth(),
        // No dot at the end of the track: it reads as progress.
        drawStopIndicator = {},
    )
    reading.page?.let { page ->
        Text(
            text = stringResource(Res.string.reading_page, page),
            modifier = Modifier.testTag(ReadingPageTag),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
        )
    }
    if (positionNote != null) {
        Text(
            text = stringResource(positionNote),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

private const val PercentMax = 100f

// ---------- 5. About ----------

/** @param genres false for a source without genres: no genre chips. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AboutBlock(book: BookDetail, onOpenGenre: (String) -> Unit, genres: Boolean = true) {
    val summary = book.description?.takeIf { it.isNotBlank() }
    val shownGenres = book.genres.takeIf { genres }.orEmpty()
    if (summary == null && shownGenres.isEmpty()) return
    Section(Res.string.section_about, tag = "book-about") {
        summary?.let { CollapsibleText(html = it) }
        if (shownGenres.isNotEmpty()) {
            // No space between the lines: the touch target of a genre already extends past its outline.
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                shownGenres.forEach { genre -> GenreLink(genre, onOpen = { onOpenGenre(genre) }) }
            }
        }
    }
}

// ---------- 7. Details ----------

@Composable
internal fun DetailsBlock(book: BookDetail) {
    val locale = currentLocaleTag()
    Section(Res.string.section_details, tag = "book-details") {
        book.publisher?.let { Fact(Res.string.detail_publisher, it) }
        if (book.narrators.isNotEmpty()) Fact(Res.string.detail_narrators, book.narrators.joinToString())
        book.isbn?.let { Fact(Res.string.detail_isbn, it) }
        if (book.libraryName.isNotBlank()) Fact(Res.string.detail_library, book.libraryName)
        book.addedAt?.let { Fact(Res.string.detail_added, dateText(it, locale)) }
        if (book.collections.isNotEmpty()) Fact(Res.string.detail_collections, book.collections.joinToString())
    }
}
