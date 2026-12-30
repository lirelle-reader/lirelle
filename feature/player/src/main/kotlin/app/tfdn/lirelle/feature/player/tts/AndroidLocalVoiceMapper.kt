package app.tfdn.lirelle.feature.player.tts

import app.tfdn.lirelle.core.library.model.LocalTtsProviderId
import app.tfdn.lirelle.core.library.model.TtsVoice
import app.tfdn.lirelle.core.library.model.TtsVoiceQuality

internal const val AndroidTtsProviderName = "Android"
private const val AndroidHighQuality = 400
private const val AndroidVeryHighQuality = 500

/** Platform-neutral descriptor extracted from `android.speech.tts.Voice` so filtering/sorting is unit-testable. */
internal data class AndroidVoiceDescriptor(
    val id: String,
    val language: String,
    val localeTag: String,
    val displayCountry: String,
    val qualityScore: Int,
    val requiresNetwork: Boolean,
    val notInstalled: Boolean,
)

/** Filters, formats, and sorts Android TTS voices: offline first, highest quality first, then locale/name. */
internal fun mapAndroidVoices(descriptors: List<AndroidVoiceDescriptor>, online: Boolean): List<TtsVoice> =
    descriptors
        .filterNot { it.notInstalled }
        .filter { online || !it.requiresNetwork }
        .map { descriptor ->
            val quality = when {
                descriptor.qualityScore >= AndroidVeryHighQuality -> TtsVoiceQuality.Premium
                descriptor.qualityScore >= AndroidHighQuality -> TtsVoiceQuality.Enhanced
                else -> TtsVoiceQuality.Default
            }
            val label = formatAndroidVoiceName(descriptor)
            TtsVoice(
                id = descriptor.id,
                name = label,
                shortName = label,
                language = descriptor.language,
                locale = descriptor.localeTag,
                gender = "",
                providerId = LocalTtsProviderId,
                providerName = AndroidTtsProviderName,
                isLocal = true,
                requiresNetwork = descriptor.requiresNetwork,
                quality = quality,
            )
        }
        .sortedWith(
            compareBy<TtsVoice> { it.requiresNetwork }
                .thenByDescending { it.quality.ordinal }
                .thenBy { it.locale.lowercase() }
                .thenBy { it.name.lowercase() },
        )

private fun formatAndroidVoiceName(descriptor: AndroidVoiceDescriptor): String {
    val suffix = descriptor.id
        .substringAfterLast('#', missingDelimiterValue = descriptor.id)
        .substringAfterLast('-', missingDelimiterValue = "")
        .replace('_', ' ')
        .trim()
    val base = buildString {
        append(descriptor.language.ifBlank { descriptor.localeTag })
        if (descriptor.displayCountry.isNotBlank()) {
            append(" (")
            append(descriptor.displayCountry)
            append(')')
        }
    }
    return if (suffix.isNotEmpty() && !suffix.equals("local", ignoreCase = true)) {
        "$base · $suffix"
    } else {
        base
    }
}
