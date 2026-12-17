package app.tfdn.lirelle.source.audiobookshelf.reading

import app.tfdn.lirelle.source.audiobookshelf.library.dto.AbsMediaProgressDto
import app.tfdn.lirelle.source.audiobookshelf.network.AbsJson
import app.tfdn.lirelle.source.audiobookshelf.testing.MemoryEbookSights
import app.tfdn.lirelle.source.audiobookshelf.testing.fixtureBody
import com.google.common.truth.Truth.assertThat
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.runBlocking
import org.junit.Test

private val Now: Instant = Instant.parse("2026-11-29T10:00:00Z")

/** A record of the item [itemId] whose ebook is at [location], dated an hour before [Now]. */
private fun record(itemId: String, location: String = "epubcfi(/6/8!/4/2/1:0)") = AbsMediaProgressDto(
    libraryItemId = itemId,
    ebookLocation = location,
    ebookProgress = 0.1,
    lastUpdate = (Now - 3600.seconds).toEpochMilliseconds(),
)

/**
 * What the profile knows of its ebooks' places is kept in its storage, so that a reader made again after the
 * process died knows it too; the latest items only.
 */
class AbsEbookVersionsTest {

    private val store = MemoryEbookSights()

    private fun versions() = AbsEbookVersions(store) { Now }

    @Test
    fun `what was seen and written is known again after a restart`() = runBlocking<Unit> {
        val before = versions()
        val seen = before.saw("a", record("a"), before.ticket("a"))
        before.wrote("b", "epubcfi(/6/10!/4/2/1:0)|0.2", Now)

        val after = versions()

        assertThat(after.saw("a", record("a"), after.ticket("a"))).isEqualTo(seen)
        val written = after.saw("b", record("b", "epubcfi(/6/10!/4/2/1:0)").copy(ebookProgress = 0.2), 0)
        assertThat(written).isEqualTo(AbsEbookSight("epubcfi(/6/10!/4/2/1:0)|0.2", Now, wrote = true))
    }

    @Test
    fun `a page the web reader wrote as a number is the same version as the same page as text`() {
        val record = AbsJson.decodeFromString<AbsMediaProgressDto>(fixtureBody("progress-esperanto-web-pdf"))

        assertThat(record.ebookVersion).isEqualTo(placeVersion("89", record.ebookProgress))
    }

    @Test
    fun `only the latest 64 items are kept`() = runBlocking<Unit> {
        val versions = versions()
        for (item in 0..64) versions.saw("item-$item", record("item-$item"), 0)

        assertThat(store.stored).hasSize(64)
        assertThat(store.stored.map { it.itemId }).doesNotContain("item-0")
        assertThat(store.stored.last().itemId).isEqualTo("item-64")
    }
}
