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
}
