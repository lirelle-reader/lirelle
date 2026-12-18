package app.tfdn.lirelle.core.history.model

import app.tfdn.lirelle.core.ids.BookId
import kotlinx.datetime.LocalDate

/** Annual reading totals in a [YearReview]. */
data class YearReviewTotals(
    val booksFinished: Int,
    val reads: Int,
    val rereads: Int,
    val pages: Int,
    val totalSeconds: Long,
    val readingSeconds: Long,
    val listeningSeconds: Long,
    val activeDays: Int,
    val sessions: Int,
    val booksOpened: Int,
    val highlights: Int,
    val notes: Int,
)

/** Previous year comparison summary when the reader had activity the year before. */
data class YearReviewPrevious(
    val year: Int,
    val booksFinished: Int,
    val totalSeconds: Long,
)

/** One month (1..12) of reading and listening activity in a [YearReview]. */
data class YearReviewMonth(
    val month: Int,
    val totalSeconds: Long,
    val readingSeconds: Long,
    val listeningSeconds: Long,
    val booksFinished: Int,
)

/** Longest consecutive reading streak recorded during the reviewed year. */
data class YearReviewStreak(
    val days: Int,
    val startDay: LocalDate?,
    val endDay: LocalDate?,
)

/** One ranked book by time spent in a [YearReview]. */
data class YearReviewBookEntry(
    val bookId: BookId?,
    val title: String?,
    val authors: List<String>,
    val totalSeconds: Long,
)

/** One ranked genre in a [YearReview]. */
data class YearReviewGenreEntry(
    val name: String,
    val totalSeconds: Long,
    val books: Int,
)

/** One ranked author in a [YearReview]. */
data class YearReviewAuthorEntry(
    val name: String,
    val totalSeconds: Long,
    val books: Int,
)

/** Featured highlight of the year in a [YearReview]. */
data class YearReviewHighlight(
    val text: String,
    val note: String?,
    val chapterTitle: String?,
    val bookTitle: String?,
    val bookAuthors: List<String>,
)

/** Full annual retrospective returned by the server for one calendar year. */
data class YearReview(
    val year: Int,
    val partial: Boolean,
    val throughDay: LocalDate?,
    val totals: YearReviewTotals,
    val previousYear: YearReviewPrevious?,
    val months: List<YearReviewMonth>,
    val busiestMonth: Int?,
    val busiestWeekday: Int?,
    val busiestHour: Int?,
    val longestStreak: YearReviewStreak?,
    val topBooks: List<YearReviewBookEntry>,
    val topGenres: List<YearReviewGenreEntry>,
    val topAuthors: List<YearReviewAuthorEntry>,
    val highlight: YearReviewHighlight?,
    val personalityCode: String?,
)
