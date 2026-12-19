package app.tfdn.lirelle.feature.home

import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.library.model.BookSummary
import app.tfdn.lirelle.core.library.model.CoverShape
import app.tfdn.lirelle.core.library.model.HomeRow
import app.tfdn.lirelle.core.library.model.HomeRowKind
import app.tfdn.lirelle.core.library.model.MediaProfile
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.ui.BookMedium
import app.tfdn.lirelle.core.ui.Loadable
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class FeatureHomeKmpTest {

    @Test
    fun homeUiStateFlagsReflectRowStates() {
        val emptyReady = HomeUiState(
            rows = mapOf(
                HomeRowKind.Continue to Loadable.Ready(HomeRow(HomeRowKind.Continue, emptyList(), false)),
                HomeRowKind.UpNext to Loadable.Ready(HomeRow(HomeRowKind.UpNext, emptyList(), false)),
            ),
        )
        assertTrue(emptyReady.isEmpty)
        assertFalse(emptyReady.hasRows)
        assertFalse(emptyReady.allFailed)
        assertNull(emptyReady.failure)

        val failed = HomeUiState(
            rows = mapOf(
                HomeRowKind.Continue to Loadable.Failed(ApiError.ServerUnreachable),
                HomeRowKind.UpNext to Loadable.Failed(ApiError.ServerFailed),
            ),
        )
        assertTrue(failed.allFailed)
        assertEquals(ApiError.ServerUnreachable, failed.failure)
        assertFalse(failed.hasRows)
    }

    @Test
    fun lastMediumDistinguishesTextAudioAndRecentActivity() {
        val t0 = Instant.fromEpochSeconds(1_700_000_000)
        val textOnly = book("1", MediaProfile.TextOnly)
        assertEquals(BookMedium.Read, textOnly.lastMedium(null))

        val audioOnly = book("2", MediaProfile.AudioOnly).copy(hasAudioFiles = true, readable = false)
        assertEquals(BookMedium.Listen, audioOnly.lastMedium(null))

        val both = book("3", MediaProfile.TextAndAudio).copy(
            hasAudioFiles = true,
            readable = true,
            lastActivityAt = t0 + 10.minutes,
        )
        assertNull(both.lastMedium(null))
        assertEquals(BookMedium.Read, both.lastMedium(BookListening(timeLeftSeconds = 60, listenedAt = null)))
        assertEquals(BookMedium.Read, both.lastMedium(BookListening(timeLeftSeconds = 60, listenedAt = t0)))
        assertEquals(
            BookMedium.Listen,
            both.lastMedium(BookListening(timeLeftSeconds = 60, listenedAt = t0 + 9.minutes)),
        )
    }

    @Test
    fun everyHomeRowKindHasTitleResource() {
        val keys = HomeRowKind.entries.map { it.titleStringRes().key }
        assertEquals(HomeRowKind.entries.size, keys.toSet().size)
    }

    private fun book(id: String, media: MediaProfile) = BookSummary(
        id = BookId(id),
        title = "Book $id",
        authors = emptyList(),
        series = null,
        coverUrl = null,
        coverShape = CoverShape.Portrait,
        media = media,
        readState = null,
        progressPercent = null,
    )
}
