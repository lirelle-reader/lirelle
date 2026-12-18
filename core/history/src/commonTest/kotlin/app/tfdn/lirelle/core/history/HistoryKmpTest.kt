package app.tfdn.lirelle.core.history

import app.tfdn.lirelle.core.history.model.ReadOutcome
import app.tfdn.lirelle.core.history.model.ReadRecord
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.ReadId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HistoryKmpTest {

    @Test
    fun readRecordCacheStoresUpdatesAndRemovesEntriesAcrossPlatforms() {
        val cache = ReadRecordCache()
        val id = ReadId("read-42")
        val record = ReadRecord(
            id = id,
            bookId = BookId("book-42"),
            title = "Le Comte de Monte-Cristo",
            authors = listOf("Alexandre Dumas"),
            series = null,
            coverUrl = null,
            detailCoverUrl = null,
            startedOn = null,
            endedOn = null,
            outcome = ReadOutcome.Completed,
            readNumber = 1,
            progressPercent = 100,
            sessions = 4,
            duration = null,
            rating = 4.5f,
            highlightCount = 2,
            journalCount = 0,
            removed = false,
        )
        cache.put(listOf(record))
        assertEquals(record, cache.get(id))

        cache.updateRating(id, 5.0f)
        assertEquals(5.0f, cache.get(id)?.rating)

        cache.remove(id)
        assertNull(cache.get(id))
    }
}
