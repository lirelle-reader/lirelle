package app.tfdn.lirelle.core.audio.cast

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

internal const val NamespaceConnection = "urn:x-cast:com.google.cast.tp.connection"
internal const val NamespaceHeartbeat = "urn:x-cast:com.google.cast.tp.heartbeat"
internal const val NamespaceReceiver = "urn:x-cast:com.google.cast.receiver"
internal const val NamespaceMedia = "urn:x-cast:com.google.cast.media"

internal const val ReceiverDestinationId = "receiver-0"
internal const val DefaultMediaReceiverAppId = "CC1AD845"

internal const val ConnectPayload = """{"type":"CONNECT"}"""
internal const val PingPayload = """{"type":"PING"}"""
internal const val PongPayload = """{"type":"PONG"}"""

private const val MetadataTypeMusicTrack = 3
private const val MsPerSecond = 1_000.0
private const val MaxQueueLoadItems = 50

/** A single audio file to play on a Chromecast receiver. */
data class CastTrack(
    val mediaUrl: String,
    val contentType: String,
    val title: String,
    val subtitle: String? = null,
    val coverUrl: String? = null,
    val durationMs: Long? = null,
)

/** Parameters for loading a book's track(s) onto the Chromecast receiver. */
data class CastLoadSpec(
    val tracks: List<CastTrack>,
    val startIndex: Int,
    val startPositionMs: Long,
    val playbackRate: Float,
    val autoplay: Boolean,
)

/** Playback state reported by the CastV2 media receiver. */
enum class CastMediaState {
    Idle,
    Buffering,
    Playing,
    Paused,
}

/** Reason why the receiver entered [CastMediaState.Idle]. */
enum class CastIdleReason {
    None,
    Cancelled,
    Interrupted,
    Finished,
    Error,
}

/** Snapshot of an active or connecting CastV2 session. */
data class CastSessionState(
    val connected: Boolean = false,
    val mediaState: CastMediaState = CastMediaState.Idle,
    val idleReason: CastIdleReason = CastIdleReason.None,
    val currentItemIndex: Int = 0,
    val positionMs: Long = 0L,
    val positionUpdatedAtMs: Long = 0L,
    val playbackRate: Float = 1f,
    val volume: Float = 1f,
    val muted: Boolean = false,
) {
    /** Interpolated playback position at [nowMonotonicMs]. */
    fun interpolatedPositionMs(nowMonotonicMs: Long): Long {
        if (mediaState != CastMediaState.Playing || positionUpdatedAtMs <= 0L) return positionMs
        val elapsedMs = (nowMonotonicMs - positionUpdatedAtMs).coerceAtLeast(0L)
        return positionMs + (elapsedMs * playbackRate).toLong()
    }
}

internal data class ReceiverStatus(
    val appTransportId: String?,
    val appSessionId: String?,
    val volumeLevel: Float?,
    val volumeMuted: Boolean?,
)

internal data class MediaStatus(
    val mediaSessionId: Long,
    val playerState: CastMediaState,
    val idleReason: CastIdleReason,
    val currentTimeMs: Long,
    val playbackRate: Float,
    val currentItemId: Int?,
    val queueItemIds: List<Int>,
)

private val CastJson = Json { ignoreUnknownKeys = true }

internal object CastProtocol {
    fun launchPayload(requestId: Int, appId: String = DefaultMediaReceiverAppId): String =
        buildJsonObject {
            put("type", "LAUNCH")
            put("requestId", requestId)
            put("appId", appId)
        }.toString()

    fun getStatusPayload(requestId: Int): String =
        buildJsonObject {
            put("type", "GET_STATUS")
            put("requestId", requestId)
        }.toString()

    fun setVolumePayload(requestId: Int, level: Float? = null, muted: Boolean? = null): String =
        buildJsonObject {
            put("type", "SET_VOLUME")
            put("requestId", requestId)
            put(
                "volume",
                buildJsonObject {
                    level?.let { put("level", it.coerceIn(0f, 1f).toDouble()) }
                    muted?.let { put("muted", it) }
                },
            )
        }.toString()

    fun loadSinglePayload(requestId: Int, track: CastTrack, spec: CastLoadSpec): String =
        buildJsonObject {
            put("type", "LOAD")
            put("requestId", requestId)
            put("autoplay", spec.autoplay)
            put("currentTime", spec.startPositionMs.coerceAtLeast(0L) / MsPerSecond)
            put("playbackRate", spec.playbackRate.toDouble())
            put("media", mediaInfoJson(track))
        }.toString()

    fun queueLoadPayload(requestId: Int, spec: CastLoadSpec): String = buildJsonObject {
        val safeStart = spec.startIndex.coerceIn(0, spec.tracks.lastIndex)
        put("type", "QUEUE_LOAD")
        put("requestId", requestId)
        put("startIndex", safeStart)
        put("repeatMode", "REPEAT_OFF")
        put("items", queueItemsJson(spec, safeStart))
        put("currentTime", spec.startPositionMs.coerceAtLeast(0L) / MsPerSecond)
        put("playbackRate", spec.playbackRate.toDouble())
    }.toString()

    fun shouldUseQueueLoad(tracks: List<CastTrack>): Boolean = tracks.size in 2..MaxQueueLoadItems

    fun mediaActionPayload(requestId: Int, mediaSessionId: Long, type: String): String =
        buildJsonObject {
            put("type", type)
            put("requestId", requestId)
            put("mediaSessionId", mediaSessionId)
        }.toString()

    fun seekPayload(requestId: Int, mediaSessionId: Long, positionMs: Long): String =
        buildJsonObject {
            put("type", "SEEK")
            put("requestId", requestId)
            put("mediaSessionId", mediaSessionId)
            put("currentTime", positionMs.coerceAtLeast(0L) / MsPerSecond)
        }.toString()

    fun setPlaybackRatePayload(requestId: Int, mediaSessionId: Long, rate: Float): String =
        buildJsonObject {
            put("type", "SET_PLAYBACK_RATE")
            put("requestId", requestId)
            put("mediaSessionId", mediaSessionId)
            put("playbackRate", rate.toDouble())
        }.toString()

    fun queueJumpPayload(requestId: Int, mediaSessionId: Long, itemId: Int): String =
        buildJsonObject {
            put("type", "QUEUE_UPDATE")
            put("requestId", requestId)
            put("mediaSessionId", mediaSessionId)
            put("currentItemId", itemId)
        }.toString()
}

private fun queueItemsJson(spec: CastLoadSpec, safeStart: Int): JsonArray = buildJsonArray {
    spec.tracks.forEachIndexed { index, track ->
        val startSec = if (index == safeStart) spec.startPositionMs.coerceAtLeast(0L) / MsPerSecond else 0.0
        add(
            buildJsonObject {
                put("itemId", index + 1)
                put("autoplay", spec.autoplay)
                put("startTime", startSec)
                putOptionalDouble("playbackDuration", track.durationMs?.let { it / MsPerSecond })
                put("media", mediaInfoJson(track))
            },
        )
    }
}

private fun mediaInfoJson(track: CastTrack): JsonObject = buildJsonObject {
    put("contentId", track.mediaUrl)
    put("streamType", "BUFFERED")
    put("contentType", track.contentType)
    track.durationMs?.takeIf { it > 0L }?.let { put("duration", it / MsPerSecond) }
    put(
        "metadata",
        buildJsonObject {
            put("metadataType", MetadataTypeMusicTrack)
            put("title", track.title)
            track.subtitle?.let { put("artist", it) }
            track.coverUrl?.let { cover ->
                put("images", buildJsonArray { add(buildJsonObject { put("url", cover) }) })
            }
        },
    )
}

private fun JsonObjectBuilder.putOptionalDouble(key: String, value: Double?) {
    if (value != null) put(key, JsonPrimitive(value))
}

internal fun parseCastMessageType(payload: String): String? = runCatching {
    CastJson.parseToJsonElement(payload).jsonObject["type"]?.jsonPrimitive?.content
}.getOrNull()

internal fun parseReceiverStatus(payload: String, appId: String = DefaultMediaReceiverAppId): ReceiverStatus? =
    runCatching {
        val root = CastJson.parseToJsonElement(payload).jsonObject
        if (root["type"]?.jsonPrimitive?.content != "RECEIVER_STATUS") return null
        val status = root["status"]?.jsonObject ?: return null
        val app = status["applications"]?.jsonArray
            ?.mapNotNull { it as? JsonObject }
            ?.firstOrNull { it["appId"]?.jsonPrimitive?.content == appId }
        val vol = status["volume"]?.jsonObject
        ReceiverStatus(
            appTransportId = app?.get("transportId")?.jsonPrimitive?.content,
            appSessionId = app?.get("sessionId")?.jsonPrimitive?.content,
            volumeLevel = vol?.get("level")?.jsonPrimitive?.floatOrNull,
            volumeMuted = vol?.get("muted")?.jsonPrimitive?.booleanOrNull,
        )
    }.getOrNull()

internal fun parseMediaStatus(payload: String): MediaStatus? = runCatching {
    val root = CastJson.parseToJsonElement(payload).jsonObject
    if (root["type"]?.jsonPrimitive?.content != "MEDIA_STATUS") return null
    val first = root["status"]?.jsonArray?.firstOrNull()?.jsonObject ?: return null
    val mediaSessionId = first["mediaSessionId"]?.jsonPrimitive?.longOrNull ?: return null
    val currentTimeSec = first["currentTime"]?.jsonPrimitive?.doubleOrNull ?: 0.0
    val items = (first["items"] as? JsonArray)
        ?.mapNotNull { (it as? JsonObject)?.get("itemId")?.jsonPrimitive?.intOrNull }
        .orEmpty()
    MediaStatus(
        mediaSessionId = mediaSessionId,
        playerState = parseCastMediaState(first["playerState"]?.jsonPrimitive?.content),
        idleReason = parseCastIdleReason(first["idleReason"]?.jsonPrimitive?.content),
        currentTimeMs = (currentTimeSec * MsPerSecond).toLong().coerceAtLeast(0L),
        playbackRate = first["playbackRate"]?.jsonPrimitive?.floatOrNull ?: 1f,
        currentItemId = first["currentItemId"]?.jsonPrimitive?.intOrNull,
        queueItemIds = items,
    )
}.getOrNull()

private fun parseCastMediaState(raw: String?): CastMediaState = when (raw) {
    "PLAYING" -> CastMediaState.Playing
    "PAUSED" -> CastMediaState.Paused
    "BUFFERING", "LOADING" -> CastMediaState.Buffering
    else -> CastMediaState.Idle
}

private fun parseCastIdleReason(raw: String?): CastIdleReason = when (raw) {
    "CANCELLED" -> CastIdleReason.Cancelled
    "INTERRUPTED" -> CastIdleReason.Interrupted
    "FINISHED" -> CastIdleReason.Finished
    "ERROR" -> CastIdleReason.Error
    else -> CastIdleReason.None
}
