package app.tfdn.lirelle.source.audiobookshelf.testing

import app.tfdn.lirelle.source.audiobookshelf.library.AbsProgress
import app.tfdn.lirelle.source.audiobookshelf.library.AbsProfileServer
import app.tfdn.lirelle.source.audiobookshelf.listening.AbsAudio
import app.tfdn.lirelle.source.audiobookshelf.listening.AbsBookmarks
import app.tfdn.lirelle.source.audiobookshelf.listening.AbsDevice
import app.tfdn.lirelle.source.audiobookshelf.listening.AbsManifest
import app.tfdn.lirelle.source.audiobookshelf.listening.AbsManifests
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Headers.Companion.headersOf

/** The Hitchhiker's Guide to the Galaxy as recorded on 2.38.0: 37 tracks, one chapter per file. */
internal const val H2g2Id = "4c18e748-4cde-4876-8cac-4d20a40e0da7"

/** Le Petit Prince as recorded on 2.38.0: one `.m4b`, finished. */
internal const val PetitPrinceId = "f7168176-f295-4fee-b0cc-37e190ef167c"

/** Project Hail Mary as recorded on 2.38.0: one `.m4b`. */
internal const val PhmId = "f6a993a3-5f76-4b04-a9c6-a64ff7874a74"

/** The device the tests' sittings are heard on. */
internal val TestDevice = AbsDevice(
    deviceId = "lirelle-7",
    clientVersion = "1.2.3",
    manufacturer = "samsung",
    model = "SM-S931B",
    sdkVersion = 36,
)

/** The path of an item, which answers it whole (`expanded=1`). */
internal fun itemPath(itemId: String): String = "/api/items/$itemId"

/** The path of the account's progress record of an item. */
internal fun progressPath(itemId: String): String = "/api/me/progress/$itemId"

/** The manifest of the recorded expanded item [name], as recorded on [on]. */
internal fun recordedManifest(name: String = "item-h2g2-expanded", on: RecordedOn = RecordedOn.Latest): AbsManifest =
    AbsManifest.of(expandedItem(name, on))!!

/**
 * What listening is made with on the profile's server on [server]: the series' rig (its way to the server and the
 * account's progress, by a clock that does not move unless the test moves it), the audiobooks' manifests the profile
 * keeps, and the audio repository over them.
 */
internal class ListeningRig(server: MockWebServer) {
    val browse = BrowseRig(server)
    val profileServer: AbsProfileServer get() = browse.profileServer
    val progress: AbsProgress get() = browse.progress
    val manifests = AbsManifests()
    val audio = AbsAudio(browse.profileServer, browse.progress, manifests, TestDevice)
    val bookmarks = AbsBookmarks(browse.profileServer, manifests)
}

/**
 * The account's progress record of the item [itemId] on a server answering by [routes], as Audiobookshelf keeps it:
 * `GET` answers it, or 404 while there is none; `PATCH` writes the fields it is sent and no other, keeps the
 * `lastUpdate` sent, and answers `OK` — except that a write creating the record is dated [createdAt], the server's
 * now. A finished mark is cleared by an audio place short of the end, or by `isFinished: false`, which also puts the
 * audio's place back at 0 and keeps the ebook's fields sent with it; an ebook place alone leaves it as it was.
 * `isFinished: true` sets it with a progress of 1 and a date ([createdAt]). The test sets [record] itself for what
 * another app, or a sitting, did meanwhile.
 */
internal class ProgressRecord(
    routes: LibraryRoutes,
    private val itemId: String,
    @Volatile var record: JsonObject?,
    private val createdAt: Long = CreatedAt,
) {
    /** The bodies of the writes, as they came. */
    val writes = CopyOnWriteArrayList<JsonObject>()

    /** What [record] becomes after a `PATCH`, from what was written: null when the record is gone at once. */
    @Volatile
    var afterWrite: (JsonObject) -> JsonObject? = { it }

    init {
        routes.answer(progressPath(itemId)) { request ->
            when (request.method) {
                "GET" -> record?.let { routeAnswer(it.toString()) } ?: MockResponse(code = 404, body = "Not Found")
                "PATCH" -> {
                    val sent = Json.parseToJsonElement(request.body?.utf8().orEmpty()).jsonObject
                    writes += sent
                    record = afterWrite(written(sent))
                    MockResponse(code = 200, headers = headersOf("Content-Type", "text/plain"), body = "OK")
                }
                else -> MockResponse(code = 404)
            }
        }
    }

    private fun written(sent: JsonObject): JsonObject {
        val before = record ?: JsonObject(
            mapOf(
                "libraryItemId" to JsonPrimitive(itemId),
                "episodeId" to JsonNull,
                "isFinished" to JsonPrimitive(false),
                "lastUpdate" to JsonPrimitive(createdAt),
                "startedAt" to JsonPrimitive(createdAt),
            ),
        )
        val created = record == null
        var after = JsonObject(before + sent.filterKeys { !(created && it == "lastUpdate") })
        // Seen on 2.38.0: a place written short of the end clears a finished mark.
        val progress = sent["progress"]?.jsonPrimitive?.doubleOrNull
        if (progress != null && progress < 1.0) {
            after = after.with("isFinished", JsonPrimitive(false)).with("finishedAt", JsonNull)
        }
        // Seen on the test server (plan 069, Task 0): the mark set with a progress of 1 and its date; cleared with
        // the audio's place back at 0.
        when (sent["isFinished"]?.jsonPrimitive?.booleanOrNull) {
            true -> after = after.with("progress", JsonPrimitive(1.0)).with("finishedAt", JsonPrimitive(createdAt))
            false -> after = after.with("currentTime", JsonPrimitive(0.0)).with("progress", JsonPrimitive(0.0))
                .with("finishedAt", JsonNull)
            null -> Unit
        }
        return after
    }

    companion object {
        /** When the server dates a record a write creates. */
        const val CreatedAt = 1_795_900_000_000L
    }
}

/** The recorded progress record [name], as recorded on [on]. */
internal fun recordedRecord(name: String, on: RecordedOn = RecordedOn.Latest): JsonObject = recordedObject(name, on)
