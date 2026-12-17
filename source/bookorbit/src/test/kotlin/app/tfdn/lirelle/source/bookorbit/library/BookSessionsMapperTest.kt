package app.tfdn.lirelle.source.bookorbit.library

import app.tfdn.lirelle.core.library.model.BookSessionType
import app.tfdn.lirelle.source.bookorbit.library.dto.BookSessionsPageDto
import app.tfdn.lirelle.source.bookorbit.network.ApiJson
import com.google.common.truth.Truth.assertThat
import kotlinx.datetime.LocalDate
import org.junit.Test

class BookSessionsMapperTest {

    @Test
    fun `parses full BookOrbit 3_12 sessions payload with decimals, pace, sources, and device`() {
        val dto = ApiJson.decodeFromString(BookSessionsPageDto.serializer(), FULL_PAYLOAD)
        val page = dto.toModel()

        assertThat(page.total).isEqualTo(15)
        assertThat(page.page).isEqualTo(1)
        assertThat(page.items).hasSize(2)

        val first = page.items[0]
        assertThat(first.type).isEqualTo(BookSessionType.Listen)
        assertThat(first.durationSeconds).isEqualTo(901L)
        assertThat(first.progressDelta).isEqualTo(1.5)
        assertThat(first.endProgress).isEqualTo(66.2)
        assertThat(first.deviceLabel).isEqualTo("Kobo Libra")
        assertThat(first.attemptId).isEqualTo(4L)

        val second = page.items[1]
        assertThat(second.type).isEqualTo(BookSessionType.Read)
        assertThat(second.deviceLabel).isNull()

        assertThat(page.stats.totalSessions).isEqualTo(15)
        assertThat(page.stats.totalSeconds).isEqualTo(11820L)
        assertThat(page.stats.avgDurationSeconds).isEqualTo(788L)
        assertThat(page.stats.longestSessionSeconds).isEqualTo(3240L)
        assertThat(page.stats.latestEndProgress).isEqualTo(66.2)
        assertThat(page.stats.paceProgressDelta).isEqualTo(42.5)
        assertThat(page.stats.paceDurationSeconds).isEqualTo(9000L)
        assertThat(page.stats.dailySummary.single().day).isEqualTo(LocalDate(2026, 12, 15))
        assertThat(page.stats.dailySummary.single().totalMinutes).isEqualTo(24)
        assertThat(page.stats.progressPoints.single().endProgress).isEqualTo(66.2)
        assertThat(page.stats.bySource.single().bucket).isEqualTo("kobo")
    }

    @Test
    fun `parses minimal legacy BookOrbit 3_8 payload falling back to audio format`() {
        val json = """
            {
              "items": [
                {"id": 1, "startedAt": "2026-12-10T20:00:00Z", "durationSeconds": 600, "format": "m4b"}
              ],
              "total": 1, "page": 1, "pageSize": 25,
              "stats": {"totalSessions": 1, "totalSeconds": 600}
            }
        """.trimIndent()
        val page = ApiJson.decodeFromString(BookSessionsPageDto.serializer(), json).toModel()

        assertThat(page.items.single().type).isEqualTo(BookSessionType.Listen)
        assertThat(page.stats.dailySummary).isEmpty()
        assertThat(page.stats.progressPoints).isEmpty()
        assertThat(page.stats.bySource).isEmpty()
    }
}

private val FULL_PAYLOAD = """
    {
      "items": [
        {
          "id": 101,
          "startedAt": "2026-12-15T14:40:00Z",
          "endedAt": "2026-12-15T14:55:00Z",
          "durationSeconds": 900.6,
          "progressDelta": 1.5,
          "endProgress": 66.2,
          "format": "m4b",
          "source": "android",
          "attemptId": 4,
          "sessionType": "listen",
          "device": {"deviceId": "dev-1", "model": "Libra 2", "name": "Kobo Libra"}
        },
        {
          "id": 100,
          "startedAt": "2026-12-15T13:30:00Z",
          "durationSeconds": 480,
          "progressDelta": 3.0,
          "endProgress": 64.7,
          "format": "epub",
          "source": "kobo",
          "sessionType": "read"
        }
      ],
      "total": 15,
      "page": 1,
      "pageSize": 25,
      "stats": {
        "totalSessions": 15,
        "totalSeconds": 11820.2,
        "avgDurationSeconds": 788.1,
        "longestSessionSeconds": 3240.0,
        "firstSessionAt": "2026-12-07T19:00:00Z",
        "latestEndProgress": 66.2,
        "paceProgressDelta": 42.5,
        "paceDurationSeconds": 9000.4,
        "dailySummary": [{"day": "2026-12-15", "totalMinutes": 23.6}],
        "progressSummary": [{"day": "2026-12-15", "endProgress": 66.2}],
        "bySource": [{"bucket": "kobo", "totalSeconds": 10860.0, "totalSessions": 12}]
      }
    }
""".trimIndent()
