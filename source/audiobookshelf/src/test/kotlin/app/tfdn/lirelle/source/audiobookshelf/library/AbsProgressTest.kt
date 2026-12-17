package app.tfdn.lirelle.source.audiobookshelf.library

import app.tfdn.lirelle.core.library.model.ReadState
import app.tfdn.lirelle.source.audiobookshelf.library.dto.AbsMeDto
import app.tfdn.lirelle.source.audiobookshelf.library.dto.AbsMediaProgressDto
import app.tfdn.lirelle.source.audiobookshelf.network.AbsJson
import app.tfdn.lirelle.source.audiobookshelf.testing.EsperantoId
import app.tfdn.lirelle.source.audiobookshelf.testing.RecordedOn
import app.tfdn.lirelle.source.audiobookshelf.testing.recordedItem
import app.tfdn.lirelle.source.audiobookshelf.testing.recordedObject
import app.tfdn.lirelle.source.audiobookshelf.testing.recordedReadings
import app.tfdn.lirelle.source.audiobookshelf.testing.recordedRecord
import app.tfdn.lirelle.source.audiobookshelf.testing.with
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Test

private val Start: Instant = Instant.parse("2026-11-28T10:00:00Z")

/**
 * The account's progress, all of it in `GET api/me`: no record, or one at nothing yet, is unread, a record moved and
 * not finished is reading, a finished one read; the furthest of the audio's and the ebook's progress is shown; a
 * podcast's is not a book's. It is read again when what was read is more than ten seconds old, or for a pull to
 * refresh.
 */
class AbsProgressTest {

    @Test
    fun `no record is unread, a record not finished reading, a finished one read, on both versions`() {
        RecordedOn.entries.forEach { on ->
            val readings = recordedReadings(on)
            fun idOf(title: String) = recordedItem(title, on = on).id

            assertWithMessage(on.name).that(readings.of(idOf("Mostly Harmless"))).isNull()
            assertWithMessage(on.name).that(readings.state(idOf("Mostly Harmless"))).isEqualTo(ReadState.Unread)
            assertWithMessage(on.name).that(readings.state(idOf("Le Petit Prince"))).isEqualTo(ReadState.Read)
            val guide = readings.of(idOf("The Hitchhiker's Guide to the Galaxy"))!!
            assertWithMessage(on.name).that(guide.state).isEqualTo(ReadState.Reading)
            assertWithMessage(on.name).that(guide.percent).isEqualTo(92)
        }
    }

    @Test
    fun `a page the web PDF reader wrote as a number is read, and a record that cannot be read leaves the others`() {
        val me = recordedObject("me")
        val records = me.getValue("mediaProgress").jsonArray.map { record ->
            if (record.jsonObject.getValue("libraryItemId") == JsonPrimitive(EsperantoId)) {
                recordedRecord("progress-esperanto-web-pdf")
            } else {
                record
            }
        } + JsonObject(mapOf("libraryItemId" to JsonPrimitive("broken"), "ebookProgress" to JsonObject(emptyMap())))
        val answer = me.with("mediaProgress", JsonArray(records))

        val read = AbsJson.decodeFromString<AbsMeDto>(answer.toString()).mediaProgress

        assertThat(read.single { it.libraryItemId == EsperantoId }.ebookLocation).isEqualTo("89")
        assertThat(read.map { it.libraryItemId }).doesNotContain("broken")
        assertThat(read).hasSize(records.size - 1)
        assertThat(AbsReadings.of(read).of(EsperantoId)!!.ebookPercent).isEqualTo(29)
    }

    @Test
    fun `the furthest of the audio's and the ebook's progress is shown`() {
        val readings = recordedReadings()
        val ebook = readings.of(recordedItem("Les Indes noires").id)!!

        assertThat(ebook.state).isEqualTo(ReadState.Reading)
        assertThat(ebook.percent).isEqualTo(44)
        assertThat(ebook.lastUpdate).isEqualTo(Instant.fromEpochMilliseconds(1_795_438_469_090))
        assertThat(ebook.startedAt).isEqualTo(Instant.fromEpochMilliseconds(1_795_438_469_090))

        val both = AbsReadings.of(listOf(record("b", progress = 0.3, ebookProgress = 0.555)))
        assertThat(both.of("b")!!.percent).isEqualTo(55)
    }

    @Test
    fun `a record not finished at nothing yet is unread, as the server's not-started filter says`() {
        val readings = AbsReadings.of(
            listOf(
                record("nothing", progress = 0.0, ebookProgress = null),
                AbsMediaProgressDto("zero", progress = 0.0, ebookProgress = 0.0, currentTime = 0.0),
                record("empty", progress = null, ebookProgress = null),
            ),
        )

        listOf("nothing", "zero", "empty").forEach { id ->
            assertWithMessage(id).that(readings.state(id)).isEqualTo(ReadState.Unread)
            assertWithMessage(id).that(readings.of(id)!!.percent).isNull()
        }
    }

    @Test
    fun `a record moved in its audio or its ebook is reading, as the server's in-progress filter says`() {
        val readings = AbsReadings.of(
            listOf(
                AbsMediaProgressDto("audio", progress = 0.0, ebookProgress = 0.0, currentTime = 12.0),
                record("ebook", progress = 0.0, ebookProgress = 0.001),
                record("finished", progress = 0.0, finished = true),
            ),
        )

        assertThat(readings.state("audio")).isEqualTo(ReadState.Reading)
        assertThat(readings.state("ebook")).isEqualTo(ReadState.Reading)
        assertThat(readings.state("finished")).isEqualTo(ReadState.Read)
    }

    @Test
    fun `a podcast episode's record is no book's`() {
        RecordedOn.entries.forEach { on ->
            val readings = recordedReadings(on)

            // The episode's record names its podcast: that item is no book, and is not said started.
            assertWithMessage(on.name).that(readings.size).isEqualTo(7)
        }
        val episode = record("podcast", progress = 0.5, episodeId = "episode")
        assertThat(AbsReadings.of(listOf(episode)).of("podcast")).isNull()
    }

    @Test
    fun `what was read is kept ten seconds, then read again`() = runBlocking {
        var now = Start
        var reads = 0
        val progress = AbsProgress(read = { reads++; listOf(record("a", progress = 0.1 * reads)) }, now = { now })

        assertThat(progress.readings().of("a")!!.percent).isEqualTo(10)
        now = Start + 10.seconds
        assertThat(progress.readings().of("a")!!.percent).isEqualTo(10)
        assertThat(reads).isEqualTo(1)

        now = Start + 11.seconds
        assertThat(progress.readings().of("a")!!.percent).isEqualTo(20)
        assertThat(reads).isEqualTo(2)
    }

    @Test
    fun `a pull to refresh reads again what was read before it, once for it`() = runBlocking {
        var reads = 0
        val progress = AbsProgress(read = { reads++; listOf(record("a", progress = 0.1 * reads)) }, now = { Start })
        val refresh = AbsWholeLibrary.Refresh()

        assertThat(progress.readings().of("a")!!.percent).isEqualTo(10)
        assertThat(progress.readings(refresh).of("a")!!.percent).isEqualTo(20)
        assertThat(progress.readings(refresh).of("a")!!.percent).isEqualTo(20)
        assertThat(progress.readings().of("a")!!.percent).isEqualTo(20)
        assertThat(reads).isEqualTo(2)

        assertThat(progress.readings(AbsWholeLibrary.Refresh()).of("a")!!.percent).isEqualTo(30)
    }

    @Test
    fun `one screen asking many times at once reads once`() = runBlocking {
        var reads = 0
        val progress = AbsProgress(
            read = { reads++; delay(50); listOf(record("a", progress = 0.5)) },
            now = { Start },
        )

        val all = (1..5).map { async(Dispatchers.Default) { progress.readings() } }.awaitAll()

        assertThat(all.map { it.of("a")!!.percent }.distinct()).containsExactly(50)
        assertThat(reads).isEqualTo(1)
    }

    @Test
    fun `a read that fails is tried again on the next ask`() = runBlocking {
        var reads = 0
        val progress = AbsProgress(
            read = {
                reads++
                if (reads == 1) error("down") else listOf(record("a", progress = 0.5))
            },
            now = { Start },
        )

        assertThat(runCatching { progress.readings() }.isFailure).isTrue()
        assertThat(progress.readings().of("a")!!.percent).isEqualTo(50)
    }

    @Test
    fun `a record this device wrote goes into what was read, without reading again`() = runBlocking {
        var reads = 0
        val progress = AbsProgress(
            read = { reads++; listOf(record("a", progress = 0.1), record("b", progress = 0.2)) },
            now = { Start },
        )
        progress.readings()

        progress.remember(record("a", progress = 0.65))

        val readings = progress.readings()
        assertThat(readings.of("a")!!.percent).isEqualTo(65)
        assertThat(readings.of("b")!!.percent).isEqualTo(20)
        assertThat(reads).isEqualTo(1)
    }

    @Test
    fun `a record of a book the account had none of is added`() = runBlocking {
        val progress = AbsProgress(read = { listOf(record("a", progress = 0.1)) }, now = { Start })
        progress.readings()

        progress.remember(record("new", progress = 0.05))

        assertThat(progress.readings().of("new")!!.state).isEqualTo(ReadState.Reading)
    }

    @Test
    fun `nothing is kept of a record when nothing was read, nor of a podcast episode's`() = runBlocking {
        var reads = 0
        val progress = AbsProgress(read = { reads++; listOf(record("a", progress = 0.1)) }, now = { Start })

        progress.remember(record("a", progress = 0.9))
        assertThat(progress.readings().of("a")!!.percent).isEqualTo(10)
        assertThat(reads).isEqualTo(1)

        progress.remember(record("a", progress = 0.9, episodeId = "episode"))
        assertThat(progress.readings().of("a")!!.percent).isEqualTo(10)
    }
}

private fun record(
    itemId: String,
    progress: Double? = 0.0,
    ebookProgress: Double? = 0.0,
    episodeId: String? = null,
    finished: Boolean = false,
) = AbsMediaProgressDto(
    libraryItemId = itemId,
    episodeId = episodeId,
    progress = progress,
    ebookProgress = ebookProgress,
    isFinished = finished,
)
