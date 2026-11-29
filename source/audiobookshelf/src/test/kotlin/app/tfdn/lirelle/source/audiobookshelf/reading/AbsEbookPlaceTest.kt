package app.tfdn.lirelle.source.audiobookshelf.reading

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * A place is written as Audiobookshelf's web readers write it: an EPUB's CFI and the reader's fraction, a PDF's page
 * from 1 as text and the share of the pages before it.
 */
class AbsEbookPlaceTest {

    @Test
    fun `an EPUB's place is its CFI and the reader's fraction`() {
        val place = AbsEbookPlace.of("epubcfi(/6/28!/4/2/2/1:0)", percent = 44.0, page = null)!!

        assertThat(place.location).isEqualTo("epubcfi(/6/28!/4/2/2/1:0)")
        assertThat(place.progress).isWithin(1e-12).of(0.44)
        assertThat(place.end).isFalse()
    }

    @Test
    fun `a PDF's place is its page as text, and the pages before it over the pages`() {
        // The reader shows page 88 of 303 alone: its fraction is 88 / 303.
        val place = AbsEbookPlace.of(cfi = null, percent = 88 * 100.0 / 303, page = 88)!!

        assertThat(place.location).isEqualTo("88")
        assertThat(place.progress).isWithin(1e-12).of(87.0 / 303)
        assertThat(place.end).isFalse()
    }

    @Test
    fun `the end is the end, an EPUB's at 1, a PDF's at its last page`() {
        val epub = AbsEbookPlace.of("epubcfi(/6/40!/4/2/1:0)", percent = 100.0, page = null)!!
        val pdf = AbsEbookPlace.of(cfi = null, percent = 100.0, page = 303)!!

        assertThat(epub.progress).isEqualTo(1.0)
        assertThat(epub.end).isTrue()
        assertThat(pdf.location).isEqualTo("303")
        assertThat(pdf.progress).isWithin(1e-12).of(302.0 / 303)
        assertThat(pdf.end).isTrue()
    }

    @Test
    fun `a place with neither a CFI nor a page is none, and a percentage out of bounds is kept in them`() {
        assertThat(AbsEbookPlace.of(cfi = null, percent = 50.0, page = null)).isNull()
        assertThat(AbsEbookPlace.of("/6/28!/4/2", percent = 50.0, page = null)).isNull()
        assertThat(AbsEbookPlace.of("epubcfi(/6/2!/4/2/1:0)", percent = -3.0, page = null)!!.progress).isEqualTo(0.0)
        assertThat(AbsEbookPlace.of("epubcfi(/6/2!/4/2/1:0)", percent = 140.0, page = null)!!.progress)
            .isEqualTo(1.0)
    }
}
