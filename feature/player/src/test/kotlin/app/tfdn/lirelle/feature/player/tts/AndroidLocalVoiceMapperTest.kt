package app.tfdn.lirelle.feature.player.tts

import app.tfdn.lirelle.core.library.model.LocalTtsProviderId
import app.tfdn.lirelle.core.library.model.TtsVoiceQuality
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class AndroidLocalVoiceMapperTest {

    private val descriptors = listOf(
        AndroidVoiceDescriptor(
            id = "fr-fr-x-vlf-network",
            language = "French",
            localeTag = "fr-FR",
            displayCountry = "France",
            qualityScore = 500,
            requiresNetwork = true,
            notInstalled = false,
        ),
        AndroidVoiceDescriptor(
            id = "fr-fr-x-vlf-local",
            language = "French",
            localeTag = "fr-FR",
            displayCountry = "France",
            qualityScore = 400,
            requiresNetwork = false,
            notInstalled = false,
        ),
        AndroidVoiceDescriptor(
            id = "en-us-x-sfg-local",
            language = "English",
            localeTag = "en-US",
            displayCountry = "United States",
            qualityScore = 300,
            requiresNetwork = false,
            notInstalled = false,
        ),
        AndroidVoiceDescriptor(
            id = "fr-fr-x-missing-local",
            language = "French",
            localeTag = "fr-FR",
            displayCountry = "France",
            qualityScore = 500,
            requiresNetwork = false,
            notInstalled = true,
        ),
    )

    @Test
    fun `filters not-installed voices and sorts offline before network, highest quality first`() {
        val online = mapAndroidVoices(descriptors, online = true)
        assertThat(online.map { it.id }).containsExactly(
            "fr-fr-x-vlf-local",
            "en-us-x-sfg-local",
            "fr-fr-x-vlf-network",
        ).inOrder()
        assertThat(online.all { it.isLocal && it.providerId == LocalTtsProviderId }).isTrue()
        assertThat(online[0].quality).isEqualTo(TtsVoiceQuality.Enhanced)
        assertThat(online[1].quality).isEqualTo(TtsVoiceQuality.Default)
        assertThat(online[2].quality).isEqualTo(TtsVoiceQuality.Premium)
        assertThat(online[2].requiresNetwork).isTrue()
    }

    @Test
    fun `hides network-required voices when offline`() {
        val offline = mapAndroidVoices(descriptors, online = false)
        assertThat(offline.map { it.id }).containsExactly(
            "fr-fr-x-vlf-local",
            "en-us-x-sfg-local",
        ).inOrder()
    }

    @Test
    fun `formats google tts variants without local or network suffix`() {
        val googleVoices = listOf(
            AndroidVoiceDescriptor(
                id = "fr-fr-x-fra-local",
                language = "French",
                localeTag = "fr-FR",
                displayCountry = "France",
                qualityScore = 400,
                requiresNetwork = false,
                notInstalled = false,
            ),
            AndroidVoiceDescriptor(
                id = "fr-fr-x-frb-local",
                language = "French",
                localeTag = "fr-FR",
                displayCountry = "France",
                qualityScore = 400,
                requiresNetwork = false,
                notInstalled = false,
            ),
            AndroidVoiceDescriptor(
                id = "fr-fr-x-fra-network",
                language = "French",
                localeTag = "fr-FR",
                displayCountry = "France",
                qualityScore = 400,
                requiresNetwork = true,
                notInstalled = false,
            ),
        )
        val mapped = mapAndroidVoices(googleVoices, online = true)
        assertThat(mapped.map { it.name }).containsExactly(
            "French (France) · FRA",
            "French (France) · FRB",
            "French (France) · FRA",
        ).inOrder()
        assertThat(mapped.map { it.requiresNetwork }).containsExactly(false, false, true).inOrder()
    }

    @Test
    fun `drops legacy language alias when concrete voices exist and keeps it otherwise`() {
        val mixed = listOf(
            AndroidVoiceDescriptor(
                id = "fr-fr-x-fra-local",
                language = "French",
                localeTag = "fr-FR",
                displayCountry = "France",
                qualityScore = 400,
                requiresNetwork = false,
                notInstalled = false,
            ),
            AndroidVoiceDescriptor(
                id = "fr-FR-language",
                language = "French",
                localeTag = "fr-FR",
                displayCountry = "France",
                qualityScore = 400,
                requiresNetwork = false,
                notInstalled = false,
            ),
            AndroidVoiceDescriptor(
                id = "de-DE-language",
                language = "German",
                localeTag = "de-DE",
                displayCountry = "Germany",
                qualityScore = 400,
                requiresNetwork = false,
                notInstalled = false,
            ),
        )
        val mapped = mapAndroidVoices(mixed, online = true)
        assertThat(mapped.map { it.id }).containsExactly("de-DE-language", "fr-fr-x-fra-local").inOrder()
        assertThat(mapped.first { it.id == "de-DE-language" }.name).isEqualTo("German (Germany)")
    }

    @Test
    fun `extracts gender from fragment or features when present`() {
        val voices = listOf(
            AndroidVoiceDescriptor(
                id = "fr-fr-x-fra#female_1-local",
                language = "French",
                localeTag = "fr-FR",
                displayCountry = "France",
                qualityScore = 400,
                requiresNetwork = false,
                notInstalled = false,
            ),
            AndroidVoiceDescriptor(
                id = "en-us-x-bob-local",
                language = "English",
                localeTag = "en-US",
                displayCountry = "United States",
                qualityScore = 400,
                requiresNetwork = false,
                notInstalled = false,
                features = setOf("gender=male"),
            ),
            AndroidVoiceDescriptor(
                id = "fr-fr-x-frb-local",
                language = "French",
                localeTag = "fr-FR",
                displayCountry = "France",
                qualityScore = 400,
                requiresNetwork = false,
                notInstalled = false,
            ),
        )
        val mapped = mapAndroidVoices(voices, online = true).associateBy { it.id }
        assertThat(mapped.getValue("fr-fr-x-fra#female_1-local").gender).isEqualTo("Female")
        assertThat(mapped.getValue("en-us-x-bob-local").gender).isEqualTo("Male")
        assertThat(mapped.getValue("fr-fr-x-frb-local").gender).isEmpty()
    }
}
