package app.tfdn.lirelle.core.library.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SeriesUnitsTest {

    @Test
    fun `parseSeriesUnit recognizes volume, chapter, and issue and ignores unknown values`() {
        assertThat(parseSeriesUnit("volume")).isEqualTo(SeriesUnit.Volume)
        assertThat(parseSeriesUnit("CHAPTER")).isEqualTo(SeriesUnit.Chapter)
        assertThat(parseSeriesUnit(" issue ")).isEqualTo(SeriesUnit.Issue)
        assertThat(parseSeriesUnit(null)).isNull()
        assertThat(parseSeriesUnit("")).isNull()
        assertThat(parseSeriesUnit("book")).isNull()
    }

    @Test
    fun `unitClass groups unclassified with volumes and issues with chapters`() {
        assertThat(SeriesUnit.Volume.unitClass()).isEqualTo(SeriesUnitClass.Volume)
        assertThat((null as SeriesUnit?).unitClass()).isEqualTo(SeriesUnitClass.Volume)
        assertThat(SeriesUnit.Chapter.unitClass()).isEqualTo(SeriesUnitClass.Chapter)
        assertThat(SeriesUnit.Issue.unitClass()).isEqualTo(SeriesUnitClass.Chapter)
    }

    @Test
    fun `SeriesUnitCounts distinguishes mixed, chapter-only, and issue-majority series`() {
        val volumesOnly = SeriesUnitCounts(volumes = 5, chapters = 0, issues = 0)
        assertThat(volumesOnly.isMixed).isFalse()
        assertThat(volumesOnly.isChapterOnly).isFalse()
        assertThat(volumesOnly.hasChaptersOrIssues).isFalse()

        val mixedChapters = SeriesUnitCounts(volumes = 7, chapters = 5, issues = 0)
        assertThat(mixedChapters.isMixed).isTrue()
        assertThat(mixedChapters.isChapterOnly).isFalse()
        assertThat(mixedChapters.prefersIssues).isFalse()
        assertThat(mixedChapters.totalCount).isEqualTo(12)

        val mixedIssues = SeriesUnitCounts(volumes = 2, chapters = 1, issues = 6)
        assertThat(mixedIssues.isMixed).isTrue()
        assertThat(mixedIssues.prefersIssues).isTrue()
        assertThat(mixedIssues.chapterAndIssueCount).isEqualTo(7)

        val chapterOnly = SeriesUnitCounts(volumes = 0, chapters = 0, issues = 8)
        assertThat(chapterOnly.isMixed).isFalse()
        assertThat(chapterOnly.isChapterOnly).isTrue()
        assertThat(chapterOnly.prefersIssues).isTrue()
    }

    @Test
    fun `resolveSeriesUnitProgress handles unclassified, chapter-only, and mixed series without double counting`() {
        val unclassified = resolveSeriesUnitProgress(
            RawSeriesCounts(
                ownedVolumeCount = 6,
                readVolumeCount = 3,
                bookCount = 8,
                readCount = 4,
                unitCounts = null,
                chapterReadCount = null,
            ),
        )
        assertThat(unclassified)
            .isEqualTo(SeriesUnitProgress(ownedVolumes = 6, readVolumes = 3, ownedChapters = 0, readChapters = 0))
        assertThat(unclassified.ownedTotal).isEqualTo(6)
        assertThat(unclassified.readTotal).isEqualTo(3)

        // Chapter-only: BookOrbit mirrors chapter counts in ownedVolumeCount / readVolumeCount for older clients.
        val chapterOnly = resolveSeriesUnitProgress(
            RawSeriesCounts(
                ownedVolumeCount = 8,
                readVolumeCount = 4,
                bookCount = 8,
                readCount = 4,
                unitCounts = SeriesUnitCounts(volumes = 0, chapters = 0, issues = 8),
                chapterReadCount = 4,
            ),
        )
        assertThat(chapterOnly)
            .isEqualTo(SeriesUnitProgress(ownedVolumes = 0, readVolumes = 0, ownedChapters = 8, readChapters = 4))
        assertThat(chapterOnly.ownedTotal).isEqualTo(8)
        assertThat(chapterOnly.readTotal).isEqualTo(4)

        // Mixed series: ownedVolumeCount counts volumes only, while unitCounts adds chapters/issues.
        val mixed = resolveSeriesUnitProgress(
            RawSeriesCounts(
                ownedVolumeCount = 7,
                readVolumeCount = 5,
                bookCount = 14,
                readCount = 9,
                unitCounts = SeriesUnitCounts(volumes = 7, chapters = 5, issues = 0),
                chapterReadCount = 3,
            ),
        )
        assertThat(mixed)
            .isEqualTo(SeriesUnitProgress(ownedVolumes = 7, readVolumes = 5, ownedChapters = 5, readChapters = 3))
        assertThat(mixed.ownedTotal).isEqualTo(12)
        assertThat(mixed.readTotal).isEqualTo(8)
    }

    @Test
    fun `titleContainsPositionToken matches standalone tokens without false prefix matches`() {
        assertThat(titleContainsPositionToken("Harbor of Lanterns, Vol. 3", "Vol. 3")).isTrue()
        assertThat(titleContainsPositionToken("Harbor of Lanterns, vol. 3", "Vol. 3")).isTrue()
        assertThat(titleContainsPositionToken("Batman v2 #1 — Gotham", "v2 #1")).isTrue()
        assertThat(titleContainsPositionToken("Batman v2 #12 — Gotham", "v2 #1")).isFalse()
        assertThat(titleContainsPositionToken("Vol. 3D Edition", "Vol. 3")).isFalse()
        assertThat(titleContainsPositionToken("Frieren Ch. 12.5", "Ch. 12")).isFalse()
        assertThat(titleContainsPositionToken("Le retour du printemps", "Ch. 124")).isFalse()
    }
}
