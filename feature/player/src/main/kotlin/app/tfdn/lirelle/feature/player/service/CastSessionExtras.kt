package app.tfdn.lirelle.feature.player.service

import android.os.Bundle
import app.tfdn.lirelle.core.audio.cast.CastDevice

private const val ExtraCastStatus = "castStatus"
private const val ExtraCastDeviceId = "castDeviceId"
private const val ExtraCastDeviceName = "castDeviceName"
private const val ExtraCastVolume = "castVolume"
private const val ExtraCastMuted = "castMuted"
private const val ExtraCastDiscovering = "castDiscovering"
private const val ExtraCastDeviceIds = "castDeviceIds"
private const val ExtraCastDeviceNames = "castDeviceNames"
private const val ExtraCastDeviceModels = "castDeviceModels"
private const val ExtraCastDeviceVideos = "castDeviceVideos"
private const val ExtraCastDeviceGroups = "castDeviceGroups"
private const val ExtraCastError = "castError"
private const val ExtraCastErrorDevice = "castErrorDevice"

/** Connection status of the active Chromecast session. */
enum class CastConnectionStatus {
    Idle,
    Connecting,
    Connected,
    Failed,
}

/** User-facing failure reason surfaced by the service over session extras. */
enum class CastErrorKind {
    NoWifi,
    ConnectFailed,
    Disconnected,
}

/** Lightweight discovered Cast receiver serialized across MediaSession extras. */
data class CastDeviceSummary(
    val id: String,
    val friendlyName: String,
    val modelName: String = "",
    val hasVideo: Boolean = false,
    val isAudioGroup: Boolean = false,
)

fun CastDevice.toSummary(): CastDeviceSummary = CastDeviceSummary(
    id = id,
    friendlyName = friendlyName,
    modelName = modelName,
    hasVideo = hasVideo,
    isAudioGroup = isAudioGroup,
)

/** Cast state published by [PlaybackService] inside [PlayerSessionExtras]. */
data class CastSessionExtras(
    val status: CastConnectionStatus = CastConnectionStatus.Idle,
    val deviceId: String? = null,
    val deviceName: String? = null,
    val volume: Float = 1f,
    val muted: Boolean = false,
    val discovering: Boolean = false,
    val devices: List<CastDeviceSummary> = emptyList(),
    val error: CastErrorKind? = null,
    val errorDeviceName: String? = null,
) {
    val isConnected: Boolean get() = status == CastConnectionStatus.Connected
    val isConnecting: Boolean get() = status == CastConnectionStatus.Connecting

    fun writeTo(bundle: Bundle) {
        if (this == Empty) return
        bundle.putString(ExtraCastStatus, status.name)
        deviceId?.let { bundle.putString(ExtraCastDeviceId, it) }
        deviceName?.let { bundle.putString(ExtraCastDeviceName, it) }
        bundle.putFloat(ExtraCastVolume, volume)
        bundle.putBoolean(ExtraCastMuted, muted)
        bundle.putBoolean(ExtraCastDiscovering, discovering)
        if (devices.isNotEmpty()) {
            bundle.putStringArray(ExtraCastDeviceIds, devices.map { it.id }.toTypedArray())
            bundle.putStringArray(ExtraCastDeviceNames, devices.map { it.friendlyName }.toTypedArray())
            bundle.putStringArray(ExtraCastDeviceModels, devices.map { it.modelName }.toTypedArray())
            bundle.putBooleanArray(ExtraCastDeviceVideos, devices.map { it.hasVideo }.toBooleanArray())
            bundle.putBooleanArray(ExtraCastDeviceGroups, devices.map { it.isAudioGroup }.toBooleanArray())
        }
        error?.let { bundle.putString(ExtraCastError, it.name) }
        errorDeviceName?.let { bundle.putString(ExtraCastErrorDevice, it) }
    }

    companion object {
        val Empty = CastSessionExtras()

        fun from(bundle: Bundle): CastSessionExtras {
            val statusName = bundle.getString(ExtraCastStatus)
            val ids = bundle.getStringArray(ExtraCastDeviceIds)
            val discovering = bundle.getBoolean(ExtraCastDiscovering, false)
            val errorName = bundle.getString(ExtraCastError)
            val hasSession = statusName != null || ids != null
            if (!hasSession && !discovering && errorName == null) return Empty
            val status = statusName?.let { runCatching { CastConnectionStatus.valueOf(it) }.getOrNull() }
                ?: CastConnectionStatus.Idle
            val error = errorName?.let { runCatching { CastErrorKind.valueOf(it) }.getOrNull() }
            return CastSessionExtras(
                status = status,
                deviceId = bundle.getString(ExtraCastDeviceId),
                deviceName = bundle.getString(ExtraCastDeviceName),
                volume = bundle.getFloat(ExtraCastVolume, 1f),
                muted = bundle.getBoolean(ExtraCastMuted, false),
                discovering = discovering,
                devices = readDevices(bundle, ids),
                error = error,
                errorDeviceName = bundle.getString(ExtraCastErrorDevice),
            )
        }

        private fun readDevices(bundle: Bundle, ids: Array<String>?): List<CastDeviceSummary> {
            if (ids.isNullOrEmpty()) return emptyList()
            val names = bundle.getStringArray(ExtraCastDeviceNames) ?: return emptyList()
            val models = bundle.getStringArray(ExtraCastDeviceModels)
            val videos = bundle.getBooleanArray(ExtraCastDeviceVideos)
            val groups = bundle.getBooleanArray(ExtraCastDeviceGroups)
            return ids.indices.mapNotNull { i ->
                val name = names.getOrNull(i) ?: return@mapNotNull null
                CastDeviceSummary(
                    id = ids[i],
                    friendlyName = name,
                    modelName = models?.getOrNull(i).orEmpty(),
                    hasVideo = videos?.getOrNull(i) ?: false,
                    isAudioGroup = groups?.getOrNull(i) ?: false,
                )
            }
        }
    }
}
