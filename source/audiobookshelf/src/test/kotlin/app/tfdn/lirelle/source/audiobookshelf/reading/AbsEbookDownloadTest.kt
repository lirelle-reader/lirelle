package app.tfdn.lirelle.source.audiobookshelf.reading

import com.google.common.truth.Truth.assertThat
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.asResponseBody
import okio.Buffer
import okio.ForwardingSource
import okio.buffer
import org.junit.Test

/** The ebook's answer is always closed, whatever stops its fetch. */
class AbsEbookDownloadTest {

    private val closed = AtomicBoolean(false)

    private val api = object : AbsEbookFileApi {
        override suspend fun ebook(itemId: String): ResponseBody {
            val source = object : ForwardingSource(Buffer().writeUtf8("PK the book")) {
                override fun close() {
                    closed.set(true)
                    super.close()
                }
            }
            return source.buffer().asResponseBody(null, -1)
        }
    }

    @Test
    fun `a fetch cancelled as its answer comes still closes the answer`() = runBlocking<Unit> {
        launch {
            coroutineContext.job.cancel()
            AbsEbookDownload.fetch(api, "item", ByteArrayOutputStream()) {}
        }.join()

        assertThat(closed.get()).isTrue()
    }
}
