package app.tfdn.lirelle.source.audiobookshelf.listening

import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.source.audiobookshelf.library.dto.AbsAudioDto
import app.tfdn.lirelle.source.audiobookshelf.library.dto.AbsChapterDto
import app.tfdn.lirelle.source.audiobookshelf.library.dto.AbsFileMetadataDto
import app.tfdn.lirelle.source.audiobookshelf.library.dto.AbsItemDto
import app.tfdn.lirelle.source.audiobookshelf.library.dto.AbsMediaDto
import app.tfdn.lirelle.source.audiobookshelf.testing.RecordedOn
import app.tfdn.lirelle.source.audiobookshelf.testing.expandedItem
import com.google.common.truth.Truth.assertThat
import kotlin.math.roundToLong
import org.junit.Test

private const val PhmId = "f6a993a3-5f76-4b04-a9c6-a64ff7874a74"
private const val H2g2Id = "4c18e748-4cde-4876-8cac-4d20a40e0da7"

private fun phm() = expandedItem("item-phm-expanded")

private fun h2g2(on: RecordedOn = RecordedOn.Latest) = expandedItem("item-h2g2-expanded", on)

private fun AbsItemDto.withMedia(change: AbsMediaDto.() -> AbsMediaDto) = copy(media = media.change())

/**
 * An audiobook's manifest from its expanded item: its files in the server's order, its chapters placed in them, and
 * a content version that tells a change of files from a change of metadata.
 */
class AbsManifestTest {

    @Test
    fun `a single m4b is one asset with its chapters inside, on both versions`() {
        for (on in RecordedOn.entries) {
            val item = expandedItem("item-phm-expanded", on)
            val manifest = AbsManifest.of(item)!!.audio
            val track = item.media.tracks.single()

            assertThat(manifest.bookId).isEqualTo(BookId(item.id))
            val asset = manifest.assets.single()
            assertThat(asset.assetId).isEqualTo(track.ino)
            assertThat(asset.fileId.value).isEqualTo(item.id + ":" + track.ino)
            assertThat(asset.sequence).isEqualTo(1)
            assertThat(asset.format).isEqualTo("M4B")
            assertThat(asset.durationMs).isEqualTo(((track.duration ?: 0.0) * 1000).roundToLong())
            assertThat(asset.sizeBytes).isEqualTo(track.metadata.size)
            assertThat(manifest.chapters).hasSize(33)
            assertThat(manifest.chapters.map { it.assetId }.distinct()).containsExactly(asset.assetId)
            assertThat(manifest.chapters.all { it.assetOffsetMs == it.startMs }).isTrue()
            assertThat(manifest.totalDurationMs).isEqualTo(((item.media.duration ?: 0.0) * 1000).roundToLong())
            assertThat(manifest.title).isEqualTo("Project Hail Mary")
            assertThat(manifest.authors).containsExactly("Andy Weir")
            assertThat(manifest.hasCover).isTrue()
        }
    }

    @Test
    fun `narrators are the item's`() {
        val item = phm()
        val manifest = AbsManifest.of(item)!!.audio
        assertThat(manifest.narrators).isEqualTo(item.media.metadata.narrators)
    }

    @Test
    fun `an item with one file per chapter has one asset per file, chapters in their files, on both versions`() {
        for (on in RecordedOn.entries) {
            val item = h2g2(on)
            val manifest = AbsManifest.of(item)!!.audio

            assertThat(manifest.assets).hasSize(37)
            assertThat(manifest.assets.map { it.sequence }).containsExactlyElementsIn((1..37).toList()).inOrder()
            assertThat(manifest.assets.map { it.assetId }).containsExactlyElementsIn(item.media.tracks.map { it.ino })
                .inOrder()
            assertThat(manifest.chapters).hasSize(37)
            val first = manifest.chapters[1]
            assertThat(first.startMs).isEqualTo(item.media.tracks[1].startOffset!!.millis())
            if (on == RecordedOn.Latest) assertThat(first.startMs).isEqualTo(240_600)
            assertThat(first.assetId).isEqualTo(manifest.assets[1].assetId)
            assertThat(first.assetOffsetMs).isEqualTo(0)
            assertThat(manifest.chapters.last().assetId).isEqualTo(manifest.assets.last().assetId)
        }
    }

    @Test
    fun `an item without tracks has no manifest, and a book without chapters plays without chapters`() {
        assertThat(AbsManifest.of(expandedItem("item-asterix-expanded"))).isNull()
        val bare = phm().withMedia { copy(chapters = emptyList()) }
        assertThat(AbsManifest.of(bare)!!.audio.chapters).isEmpty()
    }

    @Test
    fun `chapters are read in order of their start, named by their id`() {
        val marks = listOf(AbsChapterDto(1, 10.0, 20.0, "B"), AbsChapterDto(0, 0.0, 10.0, "A"))
        val manifest = AbsManifest.of(phm().withMedia { copy(chapters = marks) })!!.audio
        assertThat(manifest.chapters.map { it.title }).containsExactly("A", "B").inOrder()
        assertThat(manifest.chapters.map { it.id }).containsExactly("0", "1").inOrder()
        assertThat(manifest.chapters.map { it.sequence }).containsExactly(0, 1).inOrder()
    }

    @Test
    fun `the content version ignores metadata and chapter titles, and follows the files`() {
        val item = h2g2()
        val version = AbsManifest.of(item)!!.audio.contentVersion
        val renamed = item.withMedia {
            copy(
                metadata = metadata.copy(title = "Else", description = "Else"),
                chapters = chapters.mapIndexed { i, c -> if (i == 3) c.copy(title = "Else") else c },
            )
        }
        assertThat(AbsManifest.of(renamed)!!.audio.contentVersion).isEqualTo(version)

        fun changed(change: (List<AbsAudioDto>) -> List<AbsAudioDto>) =
            AbsManifest.of(item.withMedia { copy(tracks = change(tracks)) })!!.audio.contentVersion

        val resized = AbsFileMetadataDto(size = 1)
        assertThat(changed { t -> t.mapIndexed { i, x -> if (i == 2) x.copy(metadata = resized) else x } })
            .isNotEqualTo(version)
        assertThat(changed { t -> t.mapIndexed { i, x -> if (i == 2) x.copy(ino = "1") else x } })
            .isNotEqualTo(version)
        assertThat(changed { t -> t.mapIndexed { i, x -> if (i == 2) x.copy(duration = 1.0) else x } })
            .isNotEqualTo(version)
        assertThat(changed { t -> t.dropLast(1) }).isNotEqualTo(version)
    }

    @Test
    fun `an asset's etag names the item, the file, its size and its date`() {
        val item = h2g2()
        val track = item.media.tracks.first()
        val etag = AbsManifest.of(item)!!.audio.assets.first().etag
        assertThat(etag).isEqualTo("${item.id}:${track.ino}:${track.metadata.size}:${track.metadata.mtimeMs}")
        assertThat(item.id).isEqualTo(H2g2Id)
        assertThat(phm().id).isEqualTo(PhmId)
    }
}
