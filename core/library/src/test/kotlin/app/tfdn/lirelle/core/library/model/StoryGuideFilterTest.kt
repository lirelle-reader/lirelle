package app.tfdn.lirelle.core.library.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class StoryGuideFilterTest {

    private val sampleGuide = StoryGuide(
        format = 1,
        builtAt = null,
        language = "en",
        sections = listOf(
            StorySection(index = 3, title = "Chapter 1", chars = 112),
            StorySection(index = 4, title = "Chapter 2", chars = 96),
        ),
        entities = listOf(
            StoryEntity(
                key = "violetta",
                name = "Violetta",
                kind = StoryEntityKind.Character,
                names = listOf(StoryName("Violetta", StorySpot(3, 61, "Violetta"))),
                joins = listOf(
                    StoryJoin(
                        key = "the-masked-girl",
                        name = "the masked girl",
                        names = listOf(StoryName("the masked girl", StorySpot(3, 11, "The masked girl"))),
                        lines = listOf(StoryTextEntry(StoryThrough(3, end = true), "Thief who takes the egg")),
                        profiles = listOf(
                            StoryTextEntry(
                                StoryThrough(3, end = true),
                                "A thief in a mask who takes the egg from Lord Leverance.",
                            ),
                        ),
                        revealAt = StorySpot(4, 11, "The masked girl was Violetta"),
                    ),
                ),
                lines = listOf(
                    StoryTextEntry(StoryThrough(3, end = true), "Daughter of Lord Leverance"),
                    StoryTextEntry(StoryThrough(4, end = true), "Daughter of Lord Leverance who stole the egg"),
                ),
                profiles = listOf(
                    StoryTextEntry(StoryThrough(3, end = true), "The daughter of Lord Leverance."),
                    StoryTextEntry(
                        StoryThrough(4, end = true),
                        "The daughter of Lord Leverance, and the masked thief who stole his egg.",
                    ),
                ),
            ),
            StoryEntity(
                key = "lord-leverance",
                name = "Lord Leverance",
                kind = StoryEntityKind.Character,
                names = listOf(StoryName("Lord Leverance", StorySpot(3, 45, "Lord Leverance"))),
                joins = emptyList(),
                lines = emptyList(),
                profiles = emptyList(),
            ),
            StoryEntity(
                key = "citadel",
                name = "The Citadel",
                kind = StoryEntityKind.Place,
                names = listOf(StoryName("The Citadel", StorySpot(4, 40, "The Citadel"))),
                joins = emptyList(),
                lines = emptyList(),
                profiles = emptyList(),
            ),
        ),
        ties = listOf(
            StoryTie(
                key = "lord-leverance|enemy_of|the-masked-girl",
                aKey = "lord-leverance",
                bKey = "the-masked-girl",
                type = "enemy_of",
                label = "enemy of",
                at = StorySpot(3, 11, "The masked girl took the egg from Lord"),
                quotes = listOf(StorySpot(3, 11, "The masked girl took the egg from Lord")),
                count = 1,
            ),
            StoryTie(
                key = "lord-leverance|parent_of|violetta",
                aKey = "lord-leverance",
                bKey = "violetta",
                type = "parent_of",
                label = "parent of",
                at = StorySpot(3, 61, "Violetta, his daughter"),
                quotes = listOf(StorySpot(3, 61, "Violetta, his daughter")),
                count = 1,
            ),
            StoryTie(
                key = "violetta|lives_in|citadel",
                aKey = "violetta",
                bKey = "citadel",
                type = "lives_in",
                label = "lives in",
                at = StorySpot(4, 40, "Violetta returned to the Citadel"),
                quotes = listOf(StorySpot(4, 40, "Violetta returned to the Citadel")),
                count = 1,
            ),
        ),
        summaries = listOf(
            StorySummary(StoryThrough(3, end = true), "Chapter 1 recap."),
            StorySummary(StoryThrough(4, end = true), "Chapter 2 recap."),
        ),
    )

    @Test
    fun notStarted_hidesAllSummariesAndEntities() {
        val scoped = StoryGuideFilter.scope(sampleGuide, StoryGuideCutoff.NotStarted)
        assertThat(scoped.summaries).isEmpty()
        assertThat(scoped.entities).isEmpty()
    }

    @Test
    fun beforeReveal_keepsJoinAsIndependentEntityAndHidesFutureChapters() {
        // Start of Chapter 2 (section 4, offset 0): Chapter 1 is finished, reveal at (4, 11) not reached yet.
        val scoped = StoryGuideFilter.scope(sampleGuide, StoryGuideCutoff.Position(section = 4, offset = 0))

        assertThat(scoped.summaries.map { it.text }).containsExactly("Chapter 1 recap.")
        assertThat(scoped.entities.map { it.key })
            .containsExactly("the-masked-girl", "lord-leverance", "violetta")

        val masked = scoped.entities.first { it.key == "the-masked-girl" }
        assertThat(masked.line).isEqualTo("Thief who takes the egg")
        assertThat(masked.ties.map { it.otherKey }).containsExactly("lord-leverance")

        val violetta = scoped.entities.first { it.key == "violetta" }
        assertThat(violetta.aliases).isEmpty()
        assertThat(violetta.line).isEqualTo("Daughter of Lord Leverance")
        assertThat(violetta.ties.map { it.otherKey }).containsExactly("lord-leverance")
    }

    @Test
    fun afterReveal_mergesJoinIntoParentAndRemapsTies() {
        val scoped = StoryGuideFilter.scope(sampleGuide, StoryGuideCutoff.Position(section = 4, offset = 20))

        assertThat(scoped.entities.map { it.key }).containsExactly("lord-leverance", "violetta")
        val violetta = scoped.entities.first { it.key == "violetta" }
        assertThat(violetta.aliases).containsExactly("the masked girl")
        // Both parent_of and remapped enemy_of point to lord-leverance, while citadel at offset 40 is still hidden.
        assertThat(violetta.ties.map { it.label }).containsExactly("enemy of", "parent of")
    }

    @Test
    fun endOfBook_unlocksEverything() {
        val scoped = StoryGuideFilter.scope(sampleGuide, StoryGuideCutoff.EndOfBook)

        assertThat(scoped.summaries.map { it.text }).containsExactly("Chapter 1 recap.", "Chapter 2 recap.").inOrder()
        assertThat(scoped.entities.map { it.key }).containsExactly("lord-leverance", "violetta", "citadel")
        val violetta = scoped.entities.first { it.key == "violetta" }
        assertThat(violetta.line).isEqualTo("Daughter of Lord Leverance who stole the egg")
    }

    @Test
    fun extractSpineSection_parsesValidCfiAndRejectsInvalid() {
        assertThat(StoryGuideFilter.extractSpineSection("epubcfi(/6/8!/4/2)")).isEqualTo(3)
        assertThat(StoryGuideFilter.extractSpineSection("epubcfi(/6/2!/4/2)")).isEqualTo(0)
        assertThat(StoryGuideFilter.extractSpineSection("epubcfi(/6/3!/4/2)")).isNull()
        assertThat(StoryGuideFilter.extractSpineSection(null)).isNull()
        assertThat(StoryGuideFilter.extractSpineSection("")).isNull()
    }

    @Test
    fun cutoffFromBookProgress_handlesFinishedCfiAndPercentage() {
        assertThat(
            StoryGuideFilter.cutoffFromBookProgress(sampleGuide, finished = true, percentage = 50.0, cfi = null),
        ).isEqualTo(StoryGuideCutoff.EndOfBook)

        assertThat(
            StoryGuideFilter.cutoffFromBookProgress(sampleGuide, finished = false, percentage = 99.5, cfi = null),
        ).isInstanceOf(StoryGuideCutoff.Position::class.java)

        assertThat(
            StoryGuideFilter.cutoffFromBookProgress(
                sampleGuide,
                finished = false,
                percentage = 40.0,
                cfi = "epubcfi(/6/10!/4/2)",
            ),
        ).isEqualTo(StoryGuideCutoff.Position(section = 4, offset = 0))

        val pctCutoff = StoryGuideFilter.cutoffFromBookProgress(
            sampleGuide,
            finished = false,
            percentage = 75.0,
            cfi = null,
        )
        assertThat(pctCutoff).isInstanceOf(StoryGuideCutoff.Position::class.java)
        assertThat((pctCutoff as StoryGuideCutoff.Position).section).isEqualTo(4)
    }

    @Test
    fun multiPartChapterSummaries_unlockByOffsetAndSortInReadingOrder() {
        val longChapterGuide = StoryGuide(
            format = 1,
            builtAt = null,
            language = "en",
            sections = listOf(StorySection(index = 7, title = "Chapter 7", chars = 20_000)),
            entities = emptyList(),
            ties = emptyList(),
            summaries = listOf(
                StorySummary(StoryThrough(7, end = true), "Part 3."),
                StorySummary(StoryThrough(7, end = false, offset = 12_000), "Part 2."),
                StorySummary(StoryThrough(7, end = false, offset = 5_000), "Part 1."),
            ),
        )

        val midChapter = StoryGuideFilter.scope(
            longChapterGuide,
            StoryGuideCutoff.Position(section = 7, offset = 6_000),
        )
        assertThat(midChapter.summaries.map { it.text }).containsExactly("Part 1.")

        val afterChapter = StoryGuideFilter.scope(
            longChapterGuide,
            StoryGuideCutoff.Position(section = 8, offset = 0),
        )
        assertThat(afterChapter.summaries.map { it.text })
            .containsExactly("Part 1.", "Part 2.", "Part 3.")
            .inOrder()
    }
}
