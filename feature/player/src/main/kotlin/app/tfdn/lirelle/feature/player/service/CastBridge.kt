@file:OptIn(UnstableApi::class)

package app.tfdn.lirelle.feature.player.service

import android.content.Context
import android.os.Looper
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.util.UnstableApi
import app.tfdn.lirelle.core.audio.cast.CastChannel
import app.tfdn.lirelle.core.audio.cast.CastDevice
import app.tfdn.lirelle.core.audio.cast.CastDiscovery
import app.tfdn.lirelle.core.audio.cast.CastLoadSpec
import app.tfdn.lirelle.core.audio.cast.CastMediaController
import app.tfdn.lirelle.core.audio.cast.CastMediaProxy
import app.tfdn.lirelle.core.audio.cast.NsdCastDiscovery
import app.tfdn.lirelle.core.audio.cast.TlsCastChannel
import app.tfdn.lirelle.core.audio.cast.findLocalWifiIpv4
import app.tfdn.lirelle.core.audio.settings.PlayerSettingsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.IOException
import java.net.InetAddress
import java.security.GeneralSecurityException

private const val CastLogTag = "CastBridge"

/** Overridable transport/discovery factories for [CastBridge] (defaulting to real LAN implementations). */
internal class CastBridgeDeps(
    val discovery: CastDiscovery,
    val wifiAddressProvider: () -> InetAddress?,
    val channelFactory: (CastDevice) -> CastChannel = { TlsCastChannel(it.host, it.port) },
) {
    companion object {
        fun forContext(context: Context): CastBridgeDeps = CastBridgeDeps(
            discovery = NsdCastDiscovery(context),
            wifiAddressProvider = { findLocalWifiIpv4(context) },
        )
    }
}

/**
 * Coordinates CastV2 discovery, local HTTP proxy, and seamless local ↔ Chromecast handoff inside [ProfilePlayback].
 */
internal class CastBridge(
    context: Context,
    private val switchable: SwitchablePlayer,
    private val navigator: BookNavigator,
    private val streams: MediaStreams,
    private val settings: PlayerSettingsStore,
    private val monotonicMs: () -> Long,
    private val mainScope: CoroutineScope,
    private val deps: CastBridgeDeps = CastBridgeDeps.forContext(context),
) : Closeable {
    private val _extras = MutableStateFlow(CastSessionExtras.Empty)
    val extras: StateFlow<CastSessionExtras> = _extras.asStateFlow()

    private var proxy: CastMediaProxy? = null
    private var controller: CastMediaController? = null
    private var castPlayer: CastV2Player? = null
    private var stateJob: Job? = null
    private var connectJob: Job? = null
    private var discoveryJob: Job? = null
    private var activeDevice: CastDevice? = null
    private var lastUsedDeviceId: String? = null
    private var knownDevices: Map<String, CastDevice> = emptyMap()

    init {
        mainScope.launch {
            settings.settings.collect { pref ->
                lastUsedDeviceId = pref.lastCastDeviceId
                _extras.update { it.copy(devices = sortCastDevices(knownDevices.values.toList(), lastUsedDeviceId)) }
            }
        }
    }

    /** Handles Cast-specific [PlayerCommand]s; returns true if [command] was a Cast command. */
    fun handle(command: PlayerCommand, narrating: Boolean): Boolean = when (command) {
        PlayerCommand.CastStartDiscovery -> {
            startDiscovery()
            true
        }
        PlayerCommand.CastStopDiscovery -> {
            stopDiscovery()
            true
        }
        is PlayerCommand.CastConnect -> {
            if (!narrating) connectTo(command.deviceId)
            true
        }
        PlayerCommand.CastDisconnect -> {
            disconnect(userInitiated = true)
            true
        }
        is PlayerCommand.CastSetVolume -> {
            mainScope.launch { controller?.setVolume(command.volume, command.muted) }
            true
        }
        else -> false
    }

    /** Disconnects any active Cast session when a read-along narration begins. */
    fun onNarrationStarted() {
        if (activeDevice != null || connectJob != null) disconnect(userInitiated = true)
    }

    override fun close() {
        stopDiscovery()
        disconnect(userInitiated = true)
    }

    private fun startDiscovery() {
        if (discoveryJob != null) return
        _extras.update { it.copy(discovering = true, error = null, errorDeviceName = null) }
        deps.discovery.start()
        discoveryJob = mainScope.launch {
            deps.discovery.devices.collect { list ->
                knownDevices = list.associateBy { it.id }
                _extras.update { it.copy(devices = sortCastDevices(list, lastUsedDeviceId)) }
            }
        }
    }

    private fun stopDiscovery() {
        discoveryJob?.cancel()
        discoveryJob = null
        deps.discovery.stop()
        _extras.update { it.copy(discovering = false) }
    }

    private fun connectTo(deviceId: String) {
        val device = knownDevices[deviceId] ?: return
        val playlist = navigator.playlist ?: return
        val wifi = deps.wifiAddressProvider()
        if (wifi == null) {
            _extras.update { it.copy(status = CastConnectionStatus.Failed, error = CastErrorKind.NoWifi) }
            return
        }

        val bookTimeMs = navigator.bookTimeMs() ?: 0L
        val wasPlaying = switchable.playWhenReady
        val speed = switchable.playbackParameters.speed
        val startPlace = playlist.itemPositionOf(bookTimeMs) ?: ItemPosition(0, 0L)
        val seed = CastPlayerSeed(playlist.items, startPlace.index, startPlace.positionMs, wasPlaying, speed)

        // Disconnect any previous Cast session before switching to the new device.
        teardownRemote(sendStop = true)
        switchable.local.pause()

        activeDevice = device
        _extras.update {
            it.copy(
                status = CastConnectionStatus.Connecting,
                deviceId = device.id,
                deviceName = device.friendlyName,
                error = null,
                errorDeviceName = null,
            )
        }

        connectJob = mainScope.launch {
            openCastSession(device, wifi, playlist, seed)
        }
    }

    private suspend fun openCastSession(
        device: CastDevice,
        wifi: InetAddress,
        playlist: BookPlaylist,
        seed: CastPlayerSeed,
    ) {
        var newProxy: CastMediaProxy? = null
        var newController: CastMediaController? = null
        try {
            val createdProxy = withContext(Dispatchers.IO) {
                CastMediaProxy(wifi, streams.client, streams.coverClient, streams.downloaded, mainScope)
                    .also { it.start() }
            }
            newProxy = createdProxy
            val createdController = CastMediaController(
                channel = deps.channelFactory(device),
                scope = mainScope,
                monotonicMs = monotonicMs,
                onDisconnected = {
                    mainScope.launch(Dispatchers.Main.immediate) { disconnect(userInitiated = false) }
                },
            )
            newController = createdController
            val tracks = buildCastTracks(createdProxy, playlist, playlist.items)
            Log.i(CastLogTag, "Connecting CastV2 to ${device.friendlyName} (${device.host}:${device.port})")
            createdController.connect()
            createdController.load(
                CastLoadSpec(tracks, seed.index, seed.positionMs, seed.speed, seed.playWhenReady),
            )
            installCastSession(device, createdProxy, createdController, seed)
        } catch (e: CancellationException) {
            newController?.close()
            newProxy?.close()
            throw e
        } catch (e: IOException) {
            activeDevice = null
            failCastConnect(device, newController, newProxy, e, _extras)
        } catch (e: GeneralSecurityException) {
            activeDevice = null
            failCastConnect(device, newController, newProxy, e, _extras)
        }
    }

    private fun installCastSession(
        device: CastDevice,
        newProxy: CastMediaProxy,
        newController: CastMediaController,
        seed: CastPlayerSeed,
    ) {
        proxy = newProxy
        controller = newController
        val remote = CastV2Player(
            looper = Looper.getMainLooper(),
            controller = newController,
            proxy = newProxy,
            scope = mainScope,
            monotonicMs = monotonicMs,
            playlistProvider = { navigator.playlist },
            seed = seed,
        )
        castPlayer = remote
        switchable.switchTo(remote)
        stateJob = mainScope.launch {
            newController.state.collect { castState ->
                _extras.update { cur ->
                    cur.copy(
                        status = if (castState.connected) CastConnectionStatus.Connected else cur.status,
                        volume = castState.volume,
                        muted = castState.muted,
                    )
                }
            }
        }
        mainScope.launch { settings.update { it.copy(lastCastDeviceId = device.id) } }
    }

    private fun disconnect(userInitiated: Boolean) {
        val droppedName = activeDevice?.friendlyName
        val wasRemote = switchable.isRemote
        val bookTimeMs = if (wasRemote) navigator.bookTimeMs() else null
        val speed = if (wasRemote) switchable.playbackParameters.speed else null
        val playlist = navigator.playlist

        teardownRemote(sendStop = userInitiated)
        activeDevice = null

        if (wasRemote) {
            switchable.switchToLocal()
            if (playlist != null && bookTimeMs != null) {
                val place = playlist.itemPositionOf(bookTimeMs) ?: ItemPosition(0, 0L)
                switchable.local.seekTo(place.index, place.positionMs)
            }
            if (speed != null) switchable.local.playbackParameters = PlaybackParameters(speed)
            // Always pause local playback on stop/drop so audio never blasts out of the phone speaker unexpectedly.
            switchable.local.pause()
        }

        _extras.update { cur ->
            cur.copy(
                status = CastConnectionStatus.Idle,
                deviceId = null,
                deviceName = null,
                error = if (!userInitiated && droppedName != null) CastErrorKind.Disconnected else null,
                errorDeviceName = if (!userInitiated) droppedName else null,
            )
        }
    }

    private fun teardownRemote(sendStop: Boolean) {
        connectJob?.cancel()
        connectJob = null
        stateJob?.cancel()
        stateJob = null
        val oldController = controller
        controller = null
        val oldProxy = proxy
        proxy = null
        val oldPlayer = castPlayer
        castPlayer = null
        oldPlayer?.release()
        if (oldController != null) {
            if (sendStop) {
                mainScope.launch {
                    oldController.stopMedia()
                    oldController.close()
                    oldProxy?.close()
                }
            } else {
                oldController.close()
                oldProxy?.close()
            }
        } else {
            oldProxy?.close()
        }
    }
}

private fun sortCastDevices(list: List<CastDevice>, lastId: String?): List<CastDeviceSummary> =
    list.sortedWith(
        compareByDescending<CastDevice> { it.id == lastId }
            .thenBy { it.friendlyName.lowercase() },
    ).map { it.toSummary() }

private fun failCastConnect(
    device: CastDevice,
    newController: CastMediaController?,
    newProxy: CastMediaProxy?,
    error: Throwable,
    extras: MutableStateFlow<CastSessionExtras>,
) {
    Log.w(CastLogTag, "Cast connection failed for ${device.friendlyName}", error)
    newController?.close()
    newProxy?.close()
    extras.update {
        it.copy(
            status = CastConnectionStatus.Failed,
            deviceId = null,
            deviceName = null,
            error = CastErrorKind.ConnectFailed,
            errorDeviceName = device.friendlyName,
        )
    }
}
