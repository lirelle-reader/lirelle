package app.tfdn.lirelle.source.audiobookshelf.listening.dto

import app.tfdn.lirelle.source.audiobookshelf.library.dto.AbsItemDto
import kotlinx.serialization.Serializable

// What Lirelle sends to Audiobookshelf when it listens, and what it reads of the answers. A body sent has no default
// values: `AbsJson` leaves a default out of what it writes, and every field of these is meant to go. An answer has
// defaults for what the server may leave out; the server's error texts are never read.

/** The audio part of a progress record, and nothing else: the ebook's place in the same record is left alone. */
@Serializable
internal data class AbsProgressWriteDto(
    val currentTime: Double,
    val duration: Double,
    val progress: Double,
    val lastUpdate: Long,
)

/** Listening sittings told as sessions played on the device (`POST api/session/local-all`), and that device. */
@Serializable
internal data class AbsLocalSessionsDto(
    val sessions: List<AbsLocalSessionDto>,
    val deviceInfo: AbsDeviceInfoDto,
)

/**
 * One sitting as a local session: dates in milliseconds since the epoch, times in seconds. The same [id] again
 * updates the same row of the server's history.
 */
@Serializable
internal data class AbsLocalSessionDto(
    val id: String,
    val libraryItemId: String,
    val mediaType: String,
    val displayTitle: String,
    val displayAuthor: String,
    val duration: Double,
    val playMethod: Int,
    val mediaPlayer: String,
    val startedAt: Long,
    val updatedAt: Long,
    val timeListening: Double,
    val currentTime: Double,
)

/** The device a sitting was heard on, as the server keeps it beside the session. */
@Serializable
internal data class AbsDeviceInfoDto(
    val deviceId: String,
    val clientName: String,
    val clientVersion: String,
    val manufacturer: String,
    val model: String,
    val sdkVersion: Int,
    val osName: String,
    val osVersion: String,
)

/** What the server made of each session sent: always answered 200, each session saying whether it was taken. */
@Serializable
internal data class AbsLocalResultsDto(val results: List<AbsLocalResultDto> = emptyList())

/** Whether the session [id] was taken, and whether it moved the record's place ([progressSynced]). */
@Serializable
internal data class AbsLocalResultDto(
    val id: String? = null,
    val success: Boolean = false,
    val progressSynced: Boolean? = null,
)

/**
 * The account's listening statistics (`GET api/me/listening-stats`), in seconds: in all, by item, and by day in the
 * server's time zone (`YYYY-MM-DD`). Only listening sessions feed them.
 */
@Serializable
internal data class AbsListeningStatsDto(
    val totalTime: Double = 0.0,
    val items: Map<String, AbsListenedItemDto> = emptyMap(),
    val days: Map<String, Double> = emptyMap(),
)

/** How long the account listened to one item, in seconds. */
@Serializable
internal data class AbsListenedItemDto(val timeListening: Double = 0.0)

/** The items asked by their ids (`POST api/items/batch/get`). */
@Serializable
internal data class AbsItemIdsDto(val libraryItemIds: List<String>)

/** The items asked by ids that the account may see and that are there. */
@Serializable
internal data class AbsItemsByIdDto(val libraryItems: List<AbsItemDto> = emptyList())

/** A bookmark to make or to rename: its time in seconds, which names it, and its title, never empty. */
@Serializable
internal data class AbsBookmarkWriteDto(val time: Double, val title: String)
