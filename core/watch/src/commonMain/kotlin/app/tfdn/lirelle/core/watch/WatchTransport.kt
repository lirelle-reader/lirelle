package app.tfdn.lirelle.core.watch

import okio.Closeable

/** A paired watch device discovered via the platform's local transport (e.g. Bluetooth Classic bonded devices). */
data class WatchPeerDevice(
    val address: String,
    val name: String,
    val isWatchClass: Boolean,
)

/** One active bidirectional framed session between the phone and a paired smartwatch. */
interface WatchTransportSession : Closeable {
    val deviceName: String

    /** Reads the next framed message, or returns `null` when the peer closes the connection cleanly. */
    suspend fun readMessage(): WatchWireMessage?

    /** Encodes and flushes [message] to the peer. */
    suspend fun writeMessage(message: WatchWireMessage)
}

/**
 * Platform transport for discovering and connecting to a paired smartwatch.
 *
 * On Android this is backed by 100 % FOSS Bluetooth Classic RFCOMM (`BluetoothSocket`) with zero GMS.
 */
interface WatchTransport {
    fun hasPermission(): Boolean
    fun bondedWatches(): List<WatchPeerDevice>
    suspend fun connect(address: String): WatchTransportSession
    suspend fun acceptIncoming(): WatchTransportSession
}
