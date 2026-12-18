package app.tfdn.lirelle.source.bookorbit.library.dto

import kotlinx.serialization.Serializable

@Serializable
internal data class BookJournalEntryDto(
    val id: Long = 0,
    val clientId: String,
    val bookId: Long,
    val body: String,
    val quote: String? = null,
    val chapterTitle: String? = null,
    val positionPercent: Double? = null,
    val cfi: String? = null,
    val positionSeconds: Double? = null,
    val createdAt: String,
    val updatedAt: String,
    val deletedAt: String? = null,
)

@Serializable
internal data class CreateBookJournalEntryRequest(
    val clientId: String,
    val body: String,
    val quote: String? = null,
    val chapterTitle: String? = null,
    val positionPercent: Double? = null,
    val cfi: String? = null,
    val positionSeconds: Double? = null,
    val createdAt: String? = null,
)
