package app.tfdn.lirelle.feature.player.service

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

/** Cast state published by playback services inside [PlayerSessionExtras]. */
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

    companion object {
        val Empty = CastSessionExtras()
    }
}
