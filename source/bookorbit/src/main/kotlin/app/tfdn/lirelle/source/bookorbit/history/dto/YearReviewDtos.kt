package app.tfdn.lirelle.source.bookorbit.history.dto

import kotlinx.serialization.Serializable

@Serializable
internal data class YearReviewTotalsDto(
    val booksFinished: Int = 0,
    val reads: Int = 0,
    val rereads: Int = 0,
    val pages: Int = 0,
    val totalSeconds: Double = 0.0,
    val readingSeconds: Double = 0.0,
    val listeningSeconds: Double = 0.0,
    val activeDays: Int = 0,
    val sessions: Int = 0,
    val booksOpened: Int = 0,
    val highlights: Int = 0,
    val notes: Int = 0,
)

@Serializable
internal data class YearReviewPreviousDto(
    val year: Int,
    val booksFinished: Int = 0,
    val totalSeconds: Double = 0.0,
)

@Serializable
internal data class YearReviewMonthDto(
    val month: Int,
    val seconds: Double = 0.0,
    val readingSeconds: Double = 0.0,
    val listeningSeconds: Double = 0.0,
    val booksFinished: Int = 0,
)

@Serializable
internal data class YearReviewStreakDto(
    val days: Int = 0,
    val startDay: String? = null,
    val endDay: String? = null,
)

@Serializable
internal data class YearReviewBookDto(
    val bookId: Long? = null,
    val title: String? = null,
    val authors: List<String> = emptyList(),
)

@Serializable
internal data class YearReviewTimedBookDto(
    val bookId: Long? = null,
    val title: String? = null,
    val authors: List<String> = emptyList(),
    val seconds: Double = 0.0,
)

@Serializable
internal data class YearReviewGenreDto(
    val name: String,
    val seconds: Double = 0.0,
    val books: Int = 0,
)

@Serializable
internal data class YearReviewAuthorDto(
    val authorId: Long? = null,
    val name: String = "",
    val seconds: Double = 0.0,
    val books: Int = 0,
)

@Serializable
internal data class YearReviewHighlightDto(
    val text: String,
    val note: String? = null,
    val chapterTitle: String? = null,
    val book: YearReviewBookDto? = null,
)

@Serializable
internal data class YearReviewPersonalityDto(
    val code: String,
)

@Serializable
internal data class YearReviewResponseDto(
    val year: Int,
    val partial: Boolean = false,
    val throughDay: String? = null,
    val totals: YearReviewTotalsDto = YearReviewTotalsDto(),
    val previousYear: YearReviewPreviousDto? = null,
    val months: List<YearReviewMonthDto> = emptyList(),
    val busiestMonth: Int? = null,
    val busiestWeekday: Int? = null,
    val busiestHour: Int? = null,
    val longestStreak: YearReviewStreakDto? = null,
    val topBooks: List<YearReviewTimedBookDto> = emptyList(),
    val topGenres: List<YearReviewGenreDto> = emptyList(),
    val topAuthors: List<YearReviewAuthorDto> = emptyList(),
    val highlight: YearReviewHighlightDto? = null,
    val personality: YearReviewPersonalityDto? = null,
)
