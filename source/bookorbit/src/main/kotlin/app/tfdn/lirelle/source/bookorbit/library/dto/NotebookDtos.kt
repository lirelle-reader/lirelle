package app.tfdn.lirelle.source.bookorbit.library.dto

import kotlinx.serialization.Serializable

@Serializable
internal data class NotebookBookLabelDto(
    val id: Long,
    val title: String? = null,
    val author: String? = null,
    val hasCover: Boolean = false,
    val coverVersion: String? = null,
    val coverAspectRatio: String? = null,
    val readFileFormat: String? = null,
    val hasAudio: Boolean = false,
)

@Serializable
internal data class NotebookColorCountDto(
    val color: String,
    val count: Int = 0,
)

@Serializable
internal data class NotebookOriginCountDto(
    val origin: String,
    val count: Int = 0,
)

@Serializable
internal data class NotebookOverviewDto(
    val total: Int = 0,
    val highlights: Int = 0,
    val journal: Int = 0,
    val bookmarks: Int = 0,
    val reviews: Int = 0,
    val starred: Int = 0,
    val withNotes: Int = 0,
    val approximate: Int = 0,
    val books: Int = 0,
    val colors: List<NotebookColorCountDto> = emptyList(),
    val origins: List<NotebookOriginCountDto> = emptyList(),
)

/** Flat union DTO matching all 4 Notebook entry kinds (`highlight`, `journal`, `bookmark`, `review`). */
@Serializable
internal data class NotebookEntryDto(
    val kind: String,
    val id: Long,
    val bookId: Long,
    val clientId: String? = null,
    val createdAt: String,
    val updatedAt: String,
    // Highlight fields
    val text: String? = null,
    val color: String? = null,
    val style: String? = null,
    val note: String? = null,
    val chapterTitle: String? = null,
    val origin: String? = null,
    val starredAt: String? = null,
    // Journal / Review fields
    val body: String? = null,
    val quote: String? = null,
    val positionPercent: Double? = null,
    val positionSeconds: Double? = null,
    // Bookmark fields
    val title: String? = null,
    // Review fields
    val rating: Double? = null,
)

@Serializable
internal data class NotebookEntriesResponseDto(
    val items: List<NotebookEntryDto> = emptyList(),
    val books: Map<String, NotebookBookLabelDto> = emptyMap(),
    val nextCursor: String? = null,
)

@Serializable
internal data class NotebookBookRowDto(
    val book: NotebookBookLabelDto,
    val highlights: Int = 0,
    val journal: Int = 0,
    val bookmarks: Int = 0,
    val hasReview: Boolean = false,
    val colors: List<NotebookColorCountDto> = emptyList(),
    val lastActivityAt: String,
    val latest: NotebookEntryDto? = null,
)

@Serializable
internal data class NotebookBooksResponseDto(
    val items: List<NotebookBookRowDto> = emptyList(),
    val nextCursor: String? = null,
)

@Serializable
internal data class NotebookReviewResponseDto(
    val items: List<NotebookEntryDto> = emptyList(),
    val books: Map<String, NotebookBookLabelDto> = emptyMap(),
)

@Serializable
internal data class NotebookOnThisDayYearDto(
    val year: Int,
    val items: List<NotebookEntryDto> = emptyList(),
)

@Serializable
internal data class NotebookOnThisDayResponseDto(
    val date: String,
    val years: List<NotebookOnThisDayYearDto> = emptyList(),
    val books: Map<String, NotebookBookLabelDto> = emptyMap(),
)

@Serializable
internal data class AnnotationColorNamesPayloadDto(
    val names: Map<String, String> = emptyMap(),
)

@Serializable
internal data class AnnotationColorNamesDto(
    val settings: AnnotationColorNamesPayloadDto = AnnotationColorNamesPayloadDto(),
)
