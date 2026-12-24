package app.tfdn.lirelle.wear.storage

import app.tfdn.lirelle.core.watch.WatchAudioKind
import app.tfdn.lirelle.core.watch.WatchBookManifest
import app.tfdn.lirelle.core.watch.WatchDownloadSourceSpec
import app.tfdn.lirelle.core.watch.WatchListeningSession
import app.tfdn.lirelle.core.watch.WatchProgressUpdate
import app.tfdn.lirelle.core.watch.WatchTrack
import com.google.common.truth.Truth.assertThat
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem
import org.junit.Test

class WatchStorageAndOutboxTest {

    private val fs = FakeFileSystem()
    private val root = "/watch".toPath()

    private fun sampleManifest(bookId: String = "book-42") = WatchBookManifest(
        profileId = "profile-1",
        bookId = bookId,
        title = "Dune",
        authors = listOf("Frank Herbert"),
        kind = WatchAudioKind.Audiobook,
        tracks = listOf(WatchTrack(0, "track-0.m4b", "audio/mp4", 1024L, 60_000L)),
        initialPositionMs = 10_000L,
        source = WatchDownloadSourceSpec.PhoneRelay("127.0.0.1", 1234, "relay-placeholder"),
    )

    @Test
    fun `WatchLibraryStore persists completed books, updates positions, and deletes cleanly`() {
        val store = WatchLibraryStore(root, fs)
        val staging = store.stagingDirectory("tx-1")
        fs.createDirectories(staging)
        fs.write(staging / "track-0.m4b") { writeUtf8("audio-data") }

        val saved = store.commitCompletedBook(staging, sampleManifest(), totalBytes = 1024L, nowEpochMs = 1_000L)
        assertThat(saved.title).isEqualTo("Dune")
        assertThat(store.books.value).hasSize(1)
        assertThat(store.usedStorageBytes()).isEqualTo(1024L)
        assertThat(store.readManifest("profile-1", "book-42")?.title).isEqualTo("Dune")

        store.updatePosition("profile-1", "book-42", positionMs = 25_000L, nowEpochMs = 2_000L)
        // Reload from disk to verify persistence across restarts.
        val reloaded = WatchLibraryStore(root, fs)
        assertThat(reloaded.books.value.single().positionMs).isEqualTo(25_000L)

        reloaded.deleteBook("profile-1", "book-42")
        assertThat(reloaded.books.value).isEmpty()
        assertThat(reloaded.usedStorageBytes()).isEqualTo(0L)
    }

    @Test
    fun `WatchProgressOutbox supersedes per-book updates and prunes only acknowledged IDs`() {
        val outbox = WatchProgressOutbox(root, fs)
        outbox.enqueueUpdate(WatchProgressUpdate("op-1", "p1", "b1", 0, 5_000L, 5_000L, 1_000L))
        outbox.enqueueUpdate(WatchProgressUpdate("op-2", "p1", "b1", 0, 15_000L, 15_000L, 2_000L))
        outbox.enqueueUpdate(WatchProgressUpdate("op-3", "p1", "b2", 0, 8_000L, 8_000L, 3_000L))
        outbox.enqueueSession(WatchListeningSession("s1", "p1", "b1", 1_000L, 31_000L, 30_000L, 0L, 30_000L))

        val reloaded = WatchProgressOutbox(root, fs)
        val batch = reloaded.pendingBatch()!!
        assertThat(batch.updates.map { it.operationId }).containsExactly("op-2", "op-3")
        assertThat(batch.sessions.map { it.sessionId }).containsExactly("s1")

        reloaded.acknowledge(operationIds = listOf("op-2"), sessionIds = listOf("s1"))
        val remaining = reloaded.pendingBatch()!!
        assertThat(remaining.updates.map { it.operationId }).containsExactly("op-3")
        assertThat(remaining.sessions).isEmpty()
    }
}
