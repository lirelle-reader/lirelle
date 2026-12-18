package app.tfdn.lirelle.core.ids.platform

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PlatformHelpersTest {

    @Test
    fun `sha256Hex matches standard NIST vector`() {
        assertThat(sha256Hex("abc"))
            .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")
        assertThat(sha256Hex("")).isEqualTo("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855")
    }

    @Test
    fun `secureRandomBytes returns requested length`() {
        val a = secureRandomBytes(32)
        val b = secureRandomBytes(32)
        assertThat(a).hasLength(32)
        assertThat(a).isNotEqualTo(b)
    }

    @Test
    fun `stripDiacritics removes accents while preserving base characters`() {
        assertThat(stripDiacritics("Les Réformateurs")).isEqualTo("Les Reformateurs")
        assertThat(stripDiacritics("Saint-Exupéry")).isEqualTo("Saint-Exupery")
        assertThat(stripDiacritics("Café naïve")).isEqualTo("Cafe naive")
    }

    @Test
    fun `formatDecimal formats numbers according to locale tag`() {
        assertThat(formatDecimal(4.0, maxFractionDigits = 1, localeTag = "fr")).isEqualTo("4")
        assertThat(formatDecimal(3.5, maxFractionDigits = 1, localeTag = "fr")).isEqualTo("3,5")
        assertThat(formatDecimal(3.5, maxFractionDigits = 1, localeTag = "en-US")).isEqualTo("3.5")
    }

    @Test
    fun `PlatformConcurrentMap supports standard concurrent map operations`() {
        val map = PlatformConcurrentMap<String, Int>()
        assertThat(map.isEmpty()).isTrue()
        assertThat(map.putIfAbsent("a", 1)).isNull()
        assertThat(map.putIfAbsent("a", 2)).isEqualTo(1)
        assertThat(map.computeIfAbsent("b") { 2 }).isEqualTo(2)
        assertThat(map.replace("a", 1, 10)).isTrue()
        assertThat(map["a"]).isEqualTo(10)
        assertThat(map.remove("a", 99)).isFalse()
        assertThat(map.remove("a", 10)).isTrue()
        assertThat("a" in map).isFalse()
        assertThat(map.size).isEqualTo(1)
    }
}
