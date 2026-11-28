package app.tfdn.lirelle.source.audiobookshelf.listening

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class AbsBookmarkTimesTest {

    @Test
    fun `a time is its seconds without a trailing zero`() {
        assertThat(bookmarkId(600.0)).isEqualTo("600")
        assertThat(bookmarkId(125.5)).isEqualTo("125.5")
        assertThat(bookmarkId(0.001)).isEqualTo("0.001")
        assertThat(bookmarkId(12000.0)).isEqualTo("12000")
    }

    @Test
    fun `the clock text has hours only when there are some`() {
        assertThat(clockText(5025)).isEqualTo("1:23:45")
        assertThat(clockText(65)).isEqualTo("1:05")
        assertThat(clockText(0)).isEqualTo("0:00")
    }
}
