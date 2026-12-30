package app.tfdn.lirelle.feature.player.tts

import app.tfdn.lirelle.core.library.model.LocalTtsProviderId
import app.tfdn.lirelle.core.library.model.TtsVoice
import app.tfdn.lirelle.core.library.model.TtsVoiceQuality

internal const val AndroidTtsProviderName = "Android"
private const val AndroidHighQuality = 400
private const val AndroidVeryHighQuality = 500
private const val PrivateSubtagMarker = "-x-"
private const val MaxUppercaseCodeLength = 5
private val IgnoredVariantTokens = setOf("default", "local", "network", "language")

/** Platform-neutral descriptor extracted from `android.speech.tts.Voice` so filtering/sorting is unit-testable. */
internal data class AndroidVoiceDescriptor(
    val id: String,
    val language: String,
    val localeTag: String,
    val displayCountry: String,
    val qualityScore: Int,
    val requiresNetwork: Boolean,
    val notInstalled: Boolean,
    val features: Set<String> = emptySet(),
)

/** Filters, formats, and sorts Android TTS voices: offline first, highest quality first, then locale/name. */
internal fun mapAndroidVoices(descriptors: List<AndroidVoiceDescriptor>, online: Boolean): List<TtsVoice> {
    val available = descriptors
        .filterNot { it.notInstalled }
        .filter { online || !it.requiresNetwork }
    val localesWithConcreteVoices = available
        .filterNot { it.id.isLegacyLanguageAlias() }
        .map { it.localeTag.lowercase() }
        .toSet()
    return available
        .filterNot { it.id.isLegacyLanguageAlias() && it.localeTag.lowercase() in localesWithConcreteVoices }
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
                gender = extractAndroidGender(descriptor.id, descriptor.features),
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
}

private fun String.isLegacyLanguageAlias(): Boolean =
    substringBefore('#').endsWith("-language", ignoreCase = true)

private fun formatAndroidVoiceName(descriptor: AndroidVoiceDescriptor): String {
    val base = buildString {
        append(descriptor.language.ifBlank { descriptor.localeTag })
        if (descriptor.displayCountry.isNotBlank()) {
            append(" (")
            append(descriptor.displayCountry)
            append(')')
        }
    }
    val variant = extractVoiceVariant(descriptor.id, descriptor.localeTag)
    return if (variant.isNotEmpty()) "$base · $variant" else base
}

private fun extractVoiceVariant(id: String, localeTag: String): String {
    val cleaned = id
        .substringBefore('#')
        .removeSuffixIgnoreCase("-local")
        .removeSuffixIgnoreCase("-network")
    if (cleaned.endsWith("-language", ignoreCase = true)) return ""
    val lowerCleaned = cleaned.lowercase()
    val xIndex = lowerCleaned.indexOf(PrivateSubtagMarker)
    val rawVariant = when {
        xIndex >= 0 -> cleaned.substring(xIndex + PrivateSubtagMarker.length)
        localeTag.isNotBlank() && lowerCleaned.startsWith(localeTag.lowercase()) -> {
            val remainder = cleaned.substring(localeTag.length)
            if (remainder.startsWith('-') || remainder.startsWith('_')) remainder.substring(1) else ""
        }
        else -> cleaned.substringAfterLast('-', missingDelimiterValue = "")
    }
    val normalized = rawVariant.replace('-', ' ').replace('_', ' ').trim()
    if (normalized.isEmpty() || normalized.lowercase() in IgnoredVariantTokens) return ""
    val alnumCount = normalized.count { it.isLetterOrDigit() }
    return if (alnumCount in 1..MaxUppercaseCodeLength) normalized.uppercase() else normalized
}

private fun String.removeSuffixIgnoreCase(suffix: String): String =
    if (endsWith(suffix, ignoreCase = true)) dropLast(suffix.length) else this

private fun extractAndroidGender(id: String, features: Set<String>): String {
    val fragment = id.substringAfter('#', missingDelimiterValue = "")
    val idTokens = id.substringBefore('#').split('-', '_', '#')
    val fragmentTokens = if (fragment.isNotEmpty()) fragment.split('-', '_', '#') else emptyList()
    val featureTokens = features.flatMap { feature ->
        val trimmed = feature.trim().lowercase()
        when {
            trimmed.startsWith("gender=") -> listOf(trimmed.removePrefix("gender="))
            else -> trimmed.split('-', '_', '=', ':')
        }
    }
    val allTokens = (fragmentTokens + idTokens + featureTokens).map { it.lowercase() }
    return when {
        allTokens.any { it == "female" } -> "Female"
        allTokens.any { it == "male" } -> "Male"
        else -> ""
    }
}
