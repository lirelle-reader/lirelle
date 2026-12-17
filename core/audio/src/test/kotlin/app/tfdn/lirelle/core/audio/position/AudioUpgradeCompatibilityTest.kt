package app.tfdn.lirelle.core.audio.position

import app.tfdn.lirelle.core.ids.BookId
import com.google.common.truth.Truth.assertThat
import kotlin.time.Instant
import kotlinx.serialization.json.Json
import org.junit.Test

/**
 * Golden-fixture non-regression tests ensuring Phase 1A-2's migration of `core:audio` from
 * `java.time.Instant` to `kotlin.time.Instant` preserves 100% on-disk compatibility with existing
 * Android listening positions and bookmarks.
 */
class AudioUpgradeCompatibilityTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `stored listening written by pre-migration java time Instant round-trips identically`() {
        val rawAt = "2026-12-17T12:34:56.789Z"
        val rawWritten = "2026-12-17T12:35:00Z"
        val payload = """
            {
              "positions": [
                {
                  "bookId": "book-7",
                  "assetId": "track-1",
                  "positionMs": 120000,
                  "bookTimeMs": 120000,
                  "at": "$rawAt",
                  "operationId": "op-1",
                  "baseRevision": 3,
                  "manifestRevision": "v1"
                }
              ],
              "written": {
                "book-7": "$rawWritten"
              }
            }
        """.trimIndent()

        val listening = json.decodeFromString<StoredListening>(payload)
        assertThat(listening.positions.single().at).isEqualTo(Instant.parse(rawAt))
        assertThat(listening.written[BookId("book-7")]).isEqualTo(Instant.parse(rawWritten))

        val reEncoded = json.encodeToString(StoredListening.serializer(), listening)
        assertThat(reEncoded).contains(rawAt)
        assertThat(reEncoded).contains(rawWritten)
    }
}
