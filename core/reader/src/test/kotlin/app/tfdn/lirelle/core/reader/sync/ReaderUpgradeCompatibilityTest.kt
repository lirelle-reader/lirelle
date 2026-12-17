package app.tfdn.lirelle.core.reader.sync

import com.google.common.truth.Truth.assertThat
import kotlin.time.Instant
import kotlinx.serialization.json.Json
import org.junit.Test

/**
 * Golden-fixture non-regression tests ensuring Phase 1A-2's migration of `core:reader` from
 * `java.time.Instant` to `kotlin.time.Instant` preserves 100% on-disk compatibility with existing
 * Android reading positions and outbox records.
 */
class ReaderUpgradeCompatibilityTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `stored positions and sessions written by pre-migration java time Instant round-trip identically`() {
        val rawPosAt = "2026-12-17T10:15:30.456Z"
        val rawStart = "2026-12-17T10:00:00Z"
        val rawEnd = "2026-12-17T10:15:30.456789Z"
        val payload = """
            {
              "positions": [
                { "fileId": "file-1", "cfi": "epubcfi(/6/4)", "percent": 42.5, "at": "$rawPosAt" }
              ],
              "sessions": [
                {
                  "fileId": "file-1",
                  "sessionId": "sess-1",
                  "startedAt": "$rawStart",
                  "endedAt": "$rawEnd",
                  "activeSeconds": 900
                }
              ]
            }
        """.trimIndent()

        val outbox = json.decodeFromString<StoredOutbox>(payload)
        assertThat(outbox.positions.single().at).isEqualTo(Instant.parse(rawPosAt))
        assertThat(outbox.sessions.single().startedAt).isEqualTo(Instant.parse(rawStart))
        assertThat(outbox.sessions.single().endedAt).isEqualTo(Instant.parse(rawEnd))

        val reEncoded = json.encodeToString(StoredOutbox.serializer(), outbox)
        assertThat(reEncoded).contains(rawPosAt)
        assertThat(reEncoded).contains(rawStart)
        assertThat(reEncoded).contains(rawEnd)
    }
}
