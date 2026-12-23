package app.tfdn.lirelle.wear.sync

import app.tfdn.lirelle.core.watch.WatchProgressUpdate
import app.tfdn.lirelle.core.watch.WatchTransportSession
import app.tfdn.lirelle.core.watch.WatchWireMessage
import app.tfdn.lirelle.wear.download.WatchDownloadEngine
import app.tfdn.lirelle.wear.storage.WatchLibraryStore
import app.tfdn.lirelle.wear.storage.WatchProgressOutbox
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class WatchSyncControllerTest {

    private class FakeSession : WatchTransportSession {
        override val deviceName: String = "Phone"
        val incoming = Channel<WatchWireMessage>(Channel.UNLIMITED)
        val outgoing = mutableListOf<WatchWireMessage>()

        override suspend fun readMessage(): WatchWireMessage? = incoming.receiveCatching().getOrNull()
        override suspend fun writeMessage(message: WatchWireMessage) {
            outgoing += message
        }

        override fun close() {
            incoming.close()
        }
    }

    @Test
    fun `runSession sends Hello, InventoryReport, ProgressBatch and prunes outbox on ProgressAck`() = runTest {
        val fs = FakeFileSystem()
        val root = "/watch".toPath()
        val store = WatchLibraryStore(root, fs)
        val outbox = WatchProgressOutbox(root, fs)
        outbox.enqueueUpdate(WatchProgressUpdate("op-1", "p1", "b42", 0, 12_000L, 12_000L, 1_000L))
        val engine = WatchDownloadEngine(OkHttpClient(), store, fs)
        val controller = WatchSyncController(
            scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
            store = store,
            outbox = outbox,
            downloadEngine = engine,
            deviceName = "Pixel Watch 3",
            appVersion = "1.3.0",
            freeStorageBytes = { 10_000_000_000L },
        )

        val session = FakeSession()
        val job = launch(UnconfinedTestDispatcher(testScheduler)) { controller.runSession(session) }

        assertThat(session.outgoing.map { it::class }).containsAtLeast(
            WatchWireMessage.Hello::class,
            WatchWireMessage.InventoryReport::class,
            WatchWireMessage.ProgressBatch::class,
        )

        session.incoming.send(WatchWireMessage.ProgressAck(operationIds = listOf("op-1")))
        assertThat(outbox.pendingCount.value).isEqualTo(0)

        session.incoming.send(WatchWireMessage.Ping(timestampMs = 999L))
        assertThat(session.outgoing.filterIsInstance<WatchWireMessage.Pong>().single().timestampMs).isEqualTo(999L)

        session.close()
        job.join()
        assertThat(controller.phoneConnected.value).isFalse()
    }
}
