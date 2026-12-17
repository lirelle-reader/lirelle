package app.tfdn.lirelle.core.downloads.store

import com.google.common.truth.Truth.assertThat
import kotlin.time.Instant
import kotlinx.serialization.json.Json
import org.junit.Test

/**
 * Golden-fixture non-regression tests ensuring Phase 1A-2's migration of `core:downloads` from
 * `java.time.Instant` to `kotlin.time.Instant` preserves 100% on-disk compatibility with existing
 * Android download records.
 */
class DownloadsUpgradeCompatibilityTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `stored downloads written with pre-migration java time Instant read and write identically`() {
        val rawDownloadedAt = "2026-11-16T08:30:00Z"
        val rawLastOpenedAt = "2026-12-17T17:01:01.123Z"
        val rawAskedAt = "2026-11-16T08:29:55.123456789Z"
        val payload = """
            {
              "books": [
                {
                  "bookId": "book-42",
                  "formats": [
                    {
                      "format": "Text",
                      "state": { "name": "complete", "receivedBytes": 1024 },
                      "askedAt": "$rawAskedAt"
                    }
                  ],
                  "downloadedAt": "$rawDownloadedAt",
                  "lastOpenedAt": "$rawLastOpenedAt"
                }
              ]
            }
        """.trimIndent()

        val decoded = json.decodeFromString<StoredDownloads>(payload)
        val book = decoded.books.single()
        assertThat(book.downloadedAt).isEqualTo(Instant.parse(rawDownloadedAt))
        assertThat(book.lastOpenedAt).isEqualTo(Instant.parse(rawLastOpenedAt))
        assertThat(book.formats.single().askedAt).isEqualTo(Instant.parse(rawAskedAt))

        val reEncoded = json.encodeToString(StoredDownloads.serializer(), decoded)
        assertThat(reEncoded).contains(rawDownloadedAt)
        assertThat(reEncoded).contains(rawLastOpenedAt)
        assertThat(reEncoded).contains(rawAskedAt)
    }
}
