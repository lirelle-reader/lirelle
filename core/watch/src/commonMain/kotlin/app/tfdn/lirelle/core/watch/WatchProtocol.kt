package app.tfdn.lirelle.core.watch

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Current wire protocol version spoken between the phone app and the smartwatch companion app. */
const val WatchProtocolVersion: Int = 1

/** Dedicated Bluetooth Classic RFCOMM Service UUID (SPP) for 100 % FOSS phone-to-watch communication. */
const val LirelleWatchRfcommUuid: String = "7b9a2f40-5c1e-4b88-9a3d-1e4c6f8a2b10"

/** SDP service name advertised over Bluetooth Classic RFCOMM. */
const val LirelleWatchRfcommServiceName: String = "LirelleWatch"

/** Shared JSON codec for phone ↔ watch wire frames and watch-side persisted manifests. */
val WatchProtocolJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    classDiscriminator = "type"
}

/** Kind of audio content stored and played on the watch. */
@Serializable
enum class WatchAudioKind {
    @SerialName("audiobook")
    Audiobook,

    @SerialName("media_overlay")
    MediaOverlay,
}

/** One audio track in a [WatchBookManifest]. */
@Serializable
data class WatchTrack(
    val index: Int,
    val filename: String,
    val mimeType: String,
    val sizeBytes: Long,
    val durationMs: Long,
)

/** One chapter boundary inside the concatenated book timeline. */
@Serializable
data class WatchChapter(
    val title: String,
    val startMs: Long,
    val endMs: Long,
)

/** How the watch should obtain the audio tracks and cover for a transferred book. */
@Serializable
sealed interface WatchDownloadSourceSpec {
    /**
     * Direct HTTPS download from the server using a scoped bearer ticket (e.g. BookOrbit `watch-downloads`).
     */
    @Serializable
    @SerialName("direct_ticket")
    data class DirectTicket(
        val baseUrl: String,
        val bearerToken: String,
        val expiresAtEpochMs: Long,
        val trackPaths: List<String>,
        val coverPath: String? = null,
    ) : WatchDownloadSourceSpec {
        override fun toString(): String =
            "DirectTicket(baseUrl=$baseUrl, bearerToken=<redacted>, expiresAtEpochMs=$expiresAtEpochMs, " +
                "trackPaths=$trackPaths, coverPath=$coverPath)"
    }

    /**
     * Local transfer from the phone over an ephemeral Wi-Fi HTTP relay, with optional RFCOMM chunk fallback
     * when phone and watch do not share a Wi-Fi network.
     */
    @Serializable
    @SerialName("phone_relay")
    data class PhoneRelay(
        val host: String? = null,
        val port: Int? = null,
        val sessionToken: String,
        val fallbackRfcomm: Boolean = true,
    ) : WatchDownloadSourceSpec {
        override fun toString(): String =
            "PhoneRelay(host=$host, port=$port, sessionToken=<redacted>, fallbackRfcomm=$fallbackRfcomm)"
    }

    /**
     * Local background file transfer from an iPhone to a paired Apple Watch via `WCSession.transferFile`.
     */
    @Serializable
    @SerialName("watch_connectivity")
    data class WatchConnectivityFiles(
        val transferId: String,
        val trackCount: Int,
        val hasCover: Boolean = false,
    ) : WatchDownloadSourceSpec
}

/** Full metadata and download specification sent by the phone to prepare a book on the watch. */
@Serializable
data class WatchBookManifest(
    val profileId: String,
    val bookId: String,
    val title: String,
    val authors: List<String>,
    val coverFilename: String? = null,
    val kind: WatchAudioKind,
    val tracks: List<WatchTrack>,
    val chapters: List<WatchChapter> = emptyList(),
    val initialPositionMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val skipBackSeconds: Int = 15,
    val skipForwardSeconds: Int = 30,
    val source: WatchDownloadSourceSpec,
)

/** Lifecycle state of a book transfer to the watch. */
@Serializable
enum class WatchTransferStatus {
    @SerialName("queued")
    Queued,

    @SerialName("downloading")
    Downloading,

    @SerialName("completed")
    Completed,

    @SerialName("failed")
    Failed,

    @SerialName("cancelled")
    Cancelled,
}

/** Summary of a completed book currently stored on the watch. */
@Serializable
data class WatchStoredBook(
    val profileId: String,
    val bookId: String,
    val title: String,
    val authors: List<String>,
    val kind: WatchAudioKind,
    val totalBytes: Long,
    val durationMs: Long,
    val positionMs: Long,
    val updatedAtEpochMs: Long,
)

/** Snapshot of an in-flight transfer reported by the watch. */
@Serializable
data class WatchTransferState(
    val transferId: String,
    val profileId: String,
    val bookId: String,
    val title: String,
    val bytesReceived: Long,
    val totalBytes: Long,
    val status: WatchTransferStatus,
    val error: String? = null,
)

/** One offline playback position recorded on the watch, awaiting phone sync. */
@Serializable
data class WatchProgressUpdate(
    val operationId: String,
    val profileId: String,
    val bookId: String,
    val trackIndex: Int,
    val trackPositionMs: Long,
    val bookPositionMs: Long,
    val recordedAtEpochMs: Long,
    val finished: Boolean = false,
)

/** One completed listening stretch recorded on the watch, awaiting phone sync. */
@Serializable
data class WatchListeningSession(
    val sessionId: String,
    val profileId: String,
    val bookId: String,
    val startedAtEpochMs: Long,
    val endedAtEpochMs: Long,
    val durationMs: Long,
    val startPositionMs: Long,
    val endPositionMs: Long,
)

/**
 * Bidirectional messages exchanged between the phone and the paired smartwatch over Bluetooth RFCOMM
 * (Wear OS) or WatchConnectivity (watchOS).
 */
@Serializable
sealed interface WatchWireMessage {
    @Serializable
    @SerialName("hello")
    data class Hello(
        val protocolVersion: Int = WatchProtocolVersion,
        val deviceName: String,
        val appVersion: String,
        val freeStorageBytes: Long,
        val usedStorageBytes: Long = 0L,
    ) : WatchWireMessage

    @Serializable
    @SerialName("send_book")
    data class SendBookRequest(
        val transferId: String,
        val manifest: WatchBookManifest,
    ) : WatchWireMessage

    @Serializable
    @SerialName("cancel_transfer")
    data class CancelTransfer(
        val transferId: String,
        val bookId: String,
    ) : WatchWireMessage

    @Serializable
    @SerialName("remove_book")
    data class RemoveBook(
        val profileId: String,
        val bookId: String,
    ) : WatchWireMessage

    @Serializable
    @SerialName("request_inventory")
    data object RequestInventory : WatchWireMessage

    @Serializable
    @SerialName("inventory_report")
    data class InventoryReport(
        val books: List<WatchStoredBook>,
        val activeTransfers: List<WatchTransferState>,
        val freeStorageBytes: Long,
        val usedStorageBytes: Long,
    ) : WatchWireMessage

    @Serializable
    @SerialName("transfer_progress")
    data class TransferProgress(
        val transferId: String,
        val bookId: String,
        val bytesReceived: Long,
        val totalBytes: Long,
        val status: WatchTransferStatus,
        val error: String? = null,
    ) : WatchWireMessage

    @Serializable
    @SerialName("progress_batch")
    data class ProgressBatch(
        val updates: List<WatchProgressUpdate>,
        val sessions: List<WatchListeningSession> = emptyList(),
    ) : WatchWireMessage

    @Serializable
    @SerialName("progress_ack")
    data class ProgressAck(
        val operationIds: List<String>,
        val sessionIds: List<String> = emptyList(),
    ) : WatchWireMessage

    /** Watch asks phone for a file chunk over RFCOMM when Wi-Fi relay is unavailable. */
    @Serializable
    @SerialName("relay_file_request")
    data class RelayFileRequest(
        val transferId: String,
        val fileIndex: Int,
        val isCover: Boolean = false,
        val offsetBytes: Long = 0L,
    ) : WatchWireMessage

    /** Phone responds with a base64-encoded chunk of the requested file over RFCOMM. */
    @Serializable
    @SerialName("relay_file_chunk")
    data class RelayFileChunk(
        val transferId: String,
        val fileIndex: Int,
        val isCover: Boolean = false,
        val offsetBytes: Long,
        val dataBase64: String,
        val eof: Boolean,
    ) : WatchWireMessage

    @Serializable
    @SerialName("ping")
    data class Ping(val timestampMs: Long) : WatchWireMessage

    @Serializable
    @SerialName("pong")
    data class Pong(val timestampMs: Long) : WatchWireMessage
}
