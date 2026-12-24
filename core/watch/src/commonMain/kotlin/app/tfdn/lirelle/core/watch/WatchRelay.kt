package app.tfdn.lirelle.core.watch

import okio.Path
import okio.Source

/** One audio track or cover image served by the phone's local relay to a paired watch. */
sealed interface WatchRelayAsset {
    val mimeType: String
    val sizeBytes: Long

    /** Already stored on the phone (offline download): served directly from disk without network I/O. */
    data class LocalFile(
        val path: Path,
        override val mimeType: String,
        override val sizeBytes: Long,
    ) : WatchRelayAsset

    /** Streamed on demand from the active profile's authenticated HTTP client (supports byte ranges). */
    data class RemoteStream(
        override val mimeType: String,
        override val sizeBytes: Long,
        val openRange: suspend (startInclusive: Long, endInclusive: Long) -> Source,
    ) : WatchRelayAsset
}

/** All assets belonging to one active phone-to-watch relay transfer. */
data class WatchRelayBundle(
    val tracks: List<WatchRelayAsset>,
    val cover: WatchRelayAsset? = null,
)

/** Address and per-transfer bearer token advertised to the watch in [WatchDownloadSourceSpec.PhoneRelay]. */
data class WatchRelayEndpoint(
    val host: String?,
    val port: Int?,
    val sessionToken: String,
) {
    override fun toString(): String = "WatchRelayEndpoint(host=$host, port=$port, sessionToken=<redacted>)"
}

/** One chunk read from a [WatchRelayHost] for Bluetooth RFCOMM fallback transfer. */
data class RelayChunkResult(
    val bytes: ByteArray,
    val eof: Boolean,
) {
    override fun equals(other: Any?): Boolean =
        other is RelayChunkResult && eof == other.eof && bytes.contentEquals(other.bytes)

    override fun hashCode(): Int = 31 * bytes.contentHashCode() + eof.hashCode()
}

/**
 * Manages ephemeral phone-to-watch file transfers over local Wi-Fi HTTP and RFCOMM chunk fallback.
 */
interface WatchRelayHost {
    fun register(transferId: String, bundle: WatchRelayBundle): WatchRelayEndpoint
    fun unregister(transferId: String)
    suspend fun readChunk(
        transferId: String,
        fileIndex: Int,
        isCover: Boolean,
        offsetBytes: Long,
        maxBytes: Int = DefaultRfcommChunkBytes,
    ): RelayChunkResult?

    fun shutdown()

    companion object {
        const val DefaultRfcommChunkBytes: Int = 64 * 1024
    }
}
