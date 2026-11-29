package app.tfdn.lirelle.source.audiobookshelf.listening

import app.tfdn.lirelle.source.audiobookshelf.testing.expandedItem
import com.google.common.truth.Truth.assertThat
import kotlin.math.roundToLong
import org.junit.Test

/** Book time, in seconds on the server, and the player's places in a file, in milliseconds. */
class AbsTimelineTest {

    private val timeline = AbsManifest.of(expandedItem("item-h2g2-expanded"))!!.timeline
    private val first = timeline.tracks[0]
    private val second = timeline.tracks[1]

    @Test
    fun `a time is placed in the track that holds it`() {
        assertThat(timeline.placeOf(0)).isEqualTo(first to 0L)
        assertThat(timeline.placeOf(240_600)).isEqualTo(second to 0L)
        assertThat(timeline.placeOf(240_599)).isEqualTo(first to 240_599L)
    }

    @Test
    fun `past the end is the end of the last track, before the start the start of the first`() {
        val last = timeline.tracks.last()
        assertThat(timeline.placeOf(timeline.totalMs + 60_000)).isEqualTo(last to last.durationMs)
        assertThat(timeline.placeOf(-5)).isEqualTo(first to 0L)
    }

    @Test
    fun `a place in a track is a book time, and an unknown track has none`() {
        assertThat(timeline.bookTimeOf(second.ino, 1000)).isEqualTo(241_600L)
        assertThat(timeline.bookTimeOf("nope", 0)).isNull()
    }

    @Test
    fun `every place written as seconds is found again as it was`() {
        for (track in timeline.tracks) {
            for (position in listOf(0L, 1L, 999L, 12_345L).filter { it <= (track.durationMs ?: 0) }) {
                val bookMs = timeline.bookTimeOf(track.ino, position)!!
                assertThat((bookMs.seconds() * 1000).roundToLong()).isEqualTo(bookMs)
                assertThat(bookMs.seconds().millis()).isEqualTo(bookMs)
                assertThat(timeline.placeOf(bookMs)).isEqualTo(track to position)
            }
        }
    }
}
