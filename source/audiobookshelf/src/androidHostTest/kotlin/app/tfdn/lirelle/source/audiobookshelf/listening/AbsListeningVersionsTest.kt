package app.tfdn.lirelle.source.audiobookshelf.listening

import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.library.model.AudioBookmark
import app.tfdn.lirelle.core.library.model.BookmarkCreateResult
import app.tfdn.lirelle.core.library.model.PlaybackState
import app.tfdn.lirelle.core.library.model.PlaybackWrite
import app.tfdn.lirelle.core.library.model.PlaybackWriteResult
import app.tfdn.lirelle.core.library.model.ReadingSessionReport
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.source.audiobookshelf.testing.LibraryRoutes
import app.tfdn.lirelle.source.audiobookshelf.testing.ListeningRig
import app.tfdn.lirelle.source.audiobookshelf.testing.ProgressRecord
import app.tfdn.lirelle.source.audiobookshelf.testing.RecordedOn
import app.tfdn.lirelle.source.audiobookshelf.testing.fixtureBody
import app.tfdn.lirelle.source.audiobookshelf.testing.itemPath
import app.tfdn.lirelle.source.audiobookshelf.testing.recordedManifest
import app.tfdn.lirelle.source.audiobookshelf.testing.recordedObject
import app.tfdn.lirelle.source.audiobookshelf.testing.recordedRecord
import com.google.common.truth.Truth.assertThat
import kotlin.time.Instant
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import mockwebserver3.MockWebServer
import org.junit.Test

/** The recorded books, by the version they were recorded on: their ids differ from one server to the other. */
private class RecordedBooks(on: RecordedOn) {
    private val latest = on == RecordedOn.Latest
    val phm = if (latest) "f6a993a3-5f76-4b04-a9c6-a64ff7874a74" else "d8f7e109-7ced-4238-97f9-b56e76e6a2d3"
    val h2g2 = if (latest) "4c18e748-4cde-4876-8cac-4d20a40e0da7" else "d4563364-a370-4364-8426-dfca7f69ef1b"
    val petitPrince = if (latest) "f7168176-f295-4fee-b0cc-37e190ef167c" else "5b13e7b7-e539-415d-8267-a081941b11ad"
}

/** One version's recordings, answered by [routes] on a server of their own, and what listening is made with there. */
private class Recorded(val on: RecordedOn, val books: RecordedBooks, val routes: LibraryRoutes, val rig: ListeningRig)

/**
 * Listening on the oldest version the app works with (2.26.3) as on the latest (2.38.0): the records read as places,
 * a place written over the version read, a sitting answered, the bookmarks listed and made, each from the answers
 * recorded on both servers. The manifests and the History are run on both versions by their own tests.
 */
class AbsListeningVersionsTest {

    /** [check] run once for each recorded version, on a server of its own answering that version's recordings. */
    private fun onBoth(check: suspend Recorded.() -> Unit) {
        for (on in RecordedOn.entries) {
            val server = MockWebServer()
            server.start()
            try {
                val routes = LibraryRoutes(server)
                val books = RecordedBooks(on)
                routes.answer(itemPath(books.phm), fixtureBody("item-phm-expanded", on))
                routes.answer(itemPath(books.h2g2), fixtureBody("item-h2g2-expanded", on))
                routes.answer(itemPath(books.petitPrince), fixtureBody("item-petit-prince-expanded", on))
                routes.answer("/api/me", fixtureBody("me", on))
                runBlocking { Recorded(on, books, routes, ListeningRig(server)).check() }
            } finally {
                server.close()
            }
        }
    }

    @Test
    fun `every recorded record reads as a place, dated and versioned by its lastUpdate`() = onBoth {
        val records = mapOf(
            "progress-created" to books.phm,
            "progress-updated" to books.phm,
            "progress-near-end" to books.phm,
            "progress-h2g2" to books.h2g2,
            "progress-after-sitting" to books.h2g2,
            "progress-petit-prince" to books.petitPrince,
        )
        for ((name, itemId) in records) {
            val recorded = recordedRecord(name, on)
            ProgressRecord(routes, itemId, recorded)

            val state = (rig.audio.playbackState(BookId(itemId)) as ApiResult.Success).value!!

            val lastUpdate = recorded.getValue("lastUpdate").jsonPrimitive.long
            assertThat(state.version).isEqualTo(lastUpdate.toString())
            assertThat(state.capturedAt).isEqualTo(Instant.fromEpochMilliseconds(lastUpdate))
            assertThat(state.completed).isEqualTo(recorded.getValue("isFinished").jsonPrimitive.boolean)
            val manifest = rig.manifests.kept(itemId)!!
            assertThat(manifest.audio.assets.map { it.assetId }).contains(state.assetId)
        }
    }

    @Test
    fun `a place written over the version read is saved`() = onBoth {
        val record = ProgressRecord(routes, books.h2g2, recordedRecord("progress-h2g2", on))
        val read: PlaybackState = (rig.audio.playbackState(BookId(books.h2g2)) as ApiResult.Success).value!!
        val manifest = rig.manifests.kept(books.h2g2)!!.audio
        val write = PlaybackWrite(
            assetId = manifest.assets[4].assetId,
            positionMs = 1_000,
            capturedAt = Instant.parse("2026-11-28T09:30:00.123Z"),
            operationId = "op-1",
            baseVersion = read.version,
            contentVersion = manifest.contentVersion,
        )

        val answer = rig.audio.savePlaybackState(BookId(books.h2g2), write)

        assertThat((answer as ApiResult.Success).value).isInstanceOf(PlaybackWriteResult.Saved::class.java)
        assertThat(record.writes.single().keys).containsExactly("currentTime", "duration", "progress", "lastUpdate")
    }

    @Test
    fun `a sitting is answered as sent`() = onBoth {
        val answered = recordedObject("local-all-success", on).getValue("results").jsonArray.single().jsonObject
        routes.answer("/api/session/local-all", fixtureBody("local-all-success", on))
        ProgressRecord(routes, books.h2g2, recordedRecord("progress-h2g2", on))
        val track = recordedManifest("item-h2g2-expanded", on).timeline.tracks[0]
        val session = ReadingSessionReport(
            sessionId = answered.getValue("id").jsonPrimitive.content,
            startedAt = Instant.parse("2026-11-28T09:30:00Z"),
            endedAt = Instant.parse("2026-11-28T09:40:00Z"),
            activeSeconds = 590,
            progressDelta = 3.3,
            endPercent = 5.6,
        )

        val answer = rig.audio.saveListeningSession(FileId(books.h2g2 + ":" + track.ino), session)

        assertThat(answer).isEqualTo(ApiResult.Success(Unit))
    }

    @Test
    fun `the bookmarks are listed and made`() = onBoth {
        routes.answer("/api/me/item/${books.h2g2}/bookmark", fixtureBody("bookmark-created", on))
        val book = BookId(books.h2g2)

        val listed = (rig.bookmarks.list(book) as ApiResult.Success).value
        val made = rig.bookmarks.create(book, AudioBookmark("b1", book, 125_500, null, "Test", null, null, null))

        assertThat(listed.map { it.id to it.title }).containsExactly(
            "600" to "Le poisson Babel",
            "5400" to "Les Vogons",
            "12000" to "Magrathea",
        ).inOrder()
        val created = ((made as ApiResult.Success).value as BookmarkCreateResult.Created).bookmark
        assertThat(created.id).isEqualTo("125.5")
        assertThat(created.positionMs).isEqualTo(125_500)
        assertThat(created.createdAt).isNotNull()
    }
}
