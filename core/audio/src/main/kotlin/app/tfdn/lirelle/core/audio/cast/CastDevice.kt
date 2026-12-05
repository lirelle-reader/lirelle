package app.tfdn.lirelle.core.audio.cast

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.net.Inet4Address
import java.net.InetAddress

private const val CapabilityVideoOut = 0x01
private const val CapabilityAudioOut = 0x04
private const val CapabilityMultiZoneGroup = 0x20
private const val DefaultCastPort = 8009

/**
 * A CastV2 receiver discovered on the local network (`_googlecast._tcp`).
 *
 * @property id stable receiver identifier from the mDNS `id` TXT field.
 * @property friendlyName display name (`fn`), e.g. `"Salon TV"` or `"Cuisine"`.
 * @property modelName hardware model (`md`), e.g. `"Chromecast"` or `"Nest Audio"`.
 * @property host IPv4 or IPv6 address reachable on the LAN.
 * @property port TCP port for CastV2 TLS (usually 8009; dynamic for speaker groups).
 * @property hasVideo true when the receiver advertises video output (`ca` bit `0x01`).
 * @property isAudioGroup true when the receiver is a multi-zone audio group.
 */
data class CastDevice(
    val id: String,
    val friendlyName: String,
    val modelName: String,
    val host: String,
    val port: Int = DefaultCastPort,
    val hasVideo: Boolean = false,
    val isAudioGroup: Boolean = false,
)

/**
 * Parses a `_googlecast._tcp` TXT record into a [CastDevice], or returns `null` if required fields are missing
 * or if the receiver does not support audio output.
 */
fun parseCastTxtRecord(
    host: String,
    port: Int,
    attributes: Map<String, ByteArray?>,
): CastDevice? {
    if (host.isBlank() || port <= 0) return null
    val id = attributes["id"]?.decodeToString()?.trim().orEmpty()
    val friendlyName = attributes["fn"]?.decodeToString()?.trim().orEmpty()
    if (id.isEmpty() || friendlyName.isEmpty()) return null

    val modelName = attributes["md"]?.decodeToString()?.trim().orEmpty()
    val capabilities = attributes["ca"]?.decodeToString()?.trim()?.toIntOrNull()
    val supportsAudio = capabilities == null || (capabilities and CapabilityAudioOut) != 0
    if (!supportsAudio) return null

    val hasVideo = capabilities != null && (capabilities and CapabilityVideoOut) != 0
    val isGroup = (capabilities != null && (capabilities and CapabilityMultiZoneGroup) != 0) ||
        modelName.contains("Group", ignoreCase = true)

    return CastDevice(
        id = id,
        friendlyName = friendlyName,
        modelName = modelName,
        host = host,
        port = port,
        hasVideo = hasVideo,
        isAudioGroup = isGroup,
    )
}

/**
 * Returns the device's active Wi-Fi IPv4 address for binding [CastMediaProxy], or `null` when not on Wi-Fi.
 */
fun findLocalWifiIpv4(context: Context): InetAddress? {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    val network = cm?.activeNetwork ?: return null
    val caps = cm.getNetworkCapabilities(network)
    val onLan = caps != null &&
        (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))
    if (!onLan) return null
    return cm.getLinkProperties(network)?.linkAddresses
        ?.map { it.address }
        ?.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
}
