package app.tfdn.lirelle.core.watch

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.pm.PackageManager
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okio.BufferedSink
import okio.BufferedSource
import okio.IOException
import okio.buffer
import okio.sink
import okio.source

/**
 * 100 % FOSS Android Bluetooth Classic RFCOMM implementation of [WatchTransport].
 *
 * Uses standard AOSP `android.bluetooth.*` APIs over [LirelleWatchRfcommUuid] between already-paired
 * phone and Wear OS watch, with zero proprietary Google Play Services dependencies.
 */
class RfcommWatchTransport(
    private val context: Context,
) : WatchTransport {

    private val serviceUuid: UUID = UUID.fromString(LirelleWatchRfcommUuid)

    @Volatile
    private var serverSocket: BluetoothServerSocket? = null

    override fun hasPermission(): Boolean =
        context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    override fun bondedWatches(): List<WatchPeerDevice> {
        val adapter = if (hasPermission()) bluetoothManager()?.adapter?.takeIf { it.isEnabled } else null
        val bonded = adapter?.let {
            try {
                it.bondedDevices.orEmpty()
            } catch (_: SecurityException) {
                emptySet()
            }
        }.orEmpty()
        return bonded.map { device ->
            val deviceClass = device.bluetoothClass?.deviceClass
            WatchPeerDevice(
                address = device.address,
                name = device.name?.takeIf { it.isNotBlank() } ?: device.address,
                isWatchClass = deviceClass == BluetoothClass.Device.WEARABLE_WRIST_WATCH,
            )
        }.sortedWith(compareByDescending<WatchPeerDevice> { it.isWatchClass }.thenBy { it.name })
    }

    @SuppressLint("MissingPermission")
    override suspend fun connect(address: String): WatchTransportSession = suspendCancellableCoroutine { cont ->
        if (!hasPermission()) {
            cont.resumeWith(Result.failure(IOException("Missing BLUETOOTH_CONNECT permission")))
            return@suspendCancellableCoroutine
        }
        val adapter = bluetoothManager()?.adapter
        if (adapter == null) {
            cont.resumeWith(Result.failure(IOException("Bluetooth unavailable")))
            return@suspendCancellableCoroutine
        }
        val device = adapter.getRemoteDevice(address)
        val socket = try {
            device.createRfcommSocketToServiceRecord(serviceUuid)
        } catch (error: IOException) {
            cont.resumeWith(Result.failure(error))
            return@suspendCancellableCoroutine
        }
        cont.invokeOnCancellation { closeQuietly(socket) }
        val worker = Thread({
            try {
                socket.connect()
                val name = device.name?.takeIf { it.isNotBlank() } ?: address
                val session = RfcommWatchSession(socket = socket, deviceName = name)
                cont.resume(session) { _, _, _ -> session.close() }
            } catch (error: IOException) {
                closeQuietly(socket)
                if (cont.isActive) cont.resumeWith(Result.failure(error))
            }
        }, "LirelleWatchConnect")
        worker.isDaemon = true
        worker.start()
    }

    @SuppressLint("MissingPermission")
    override suspend fun acceptIncoming(): WatchTransportSession = suspendCancellableCoroutine { cont ->
        if (!hasPermission()) {
            cont.resumeWith(Result.failure(IOException("Missing BLUETOOTH_CONNECT permission")))
            return@suspendCancellableCoroutine
        }
        val adapter = bluetoothManager()?.adapter
        if (adapter == null) {
            cont.resumeWith(Result.failure(IOException("Bluetooth unavailable")))
            return@suspendCancellableCoroutine
        }
        val listening = try {
            adapter.listenUsingRfcommWithServiceRecord(LirelleWatchRfcommServiceName, serviceUuid)
        } catch (error: IOException) {
            cont.resumeWith(Result.failure(error))
            return@suspendCancellableCoroutine
        }
        serverSocket = listening
        cont.invokeOnCancellation { closeServerQuietly(listening) }
        val worker = Thread({
            try {
                val socket = listening.accept()
                val name = socket.remoteDevice?.name?.takeIf { it.isNotBlank() }
                    ?: socket.remoteDevice?.address
                    ?: "Wear OS"
                val session = RfcommWatchSession(socket = socket, deviceName = name)
                cont.resume(session) { _, _, _ -> session.close() }
            } catch (error: IOException) {
                if (cont.isActive) cont.resumeWith(Result.failure(error))
            } finally {
                if (serverSocket === listening) serverSocket = null
                closeServerQuietly(listening)
            }
        }, "LirelleWatchAccept")
        worker.isDaemon = true
        worker.start()
    }

    /** Stops an active [acceptIncoming] listener if one is blocked waiting for a watch. */
    fun stopListening() {
        val current = serverSocket
        serverSocket = null
        if (current != null) closeServerQuietly(current)
    }

    private fun bluetoothManager(): BluetoothManager? =
        context.getSystemService(BluetoothManager::class.java)

    private fun closeQuietly(socket: BluetoothSocket) {
        try {
            socket.close()
        } catch (_: IOException) {
            // Ignore close failure.
        }
    }

    private fun closeServerQuietly(socket: BluetoothServerSocket) {
        try {
            socket.close()
        } catch (_: IOException) {
            // Ignore close failure.
        }
    }
}

private class RfcommWatchSession(
    private val socket: BluetoothSocket,
    override val deviceName: String,
) : WatchTransportSession {

    private val source: BufferedSource = socket.inputStream.source().buffer()
    private val sink: BufferedSink = socket.outputStream.sink().buffer()

    override suspend fun readMessage(): WatchWireMessage? = withContext(Dispatchers.IO) {
        WatchFrameCodec.readFrame(source)
    }

    override suspend fun writeMessage(message: WatchWireMessage) = withContext(Dispatchers.IO) {
        WatchFrameCodec.writeFrame(sink, message)
    }

    override fun close() {
        try {
            socket.close()
        } catch (_: IOException) {
            // Ignore close failure.
        }
    }
}
