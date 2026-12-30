package app.tfdn.lirelle.feature.player.tts

private const val MinSpeechSpeed = 0.5
private const val DefaultSpeechSpeed = 1.0
private const val MaxSpeechSpeed = 2.5
private const val SlowRateFactor = 0.7f
private const val FastRateShare = 0.45f
private val JoinerChars = setOf('\'', '\u2018', '\u2019', '\u201B', '\u02BC', '-')
private val SentenceTerminators = setOf('.', '!', '?', '…', ';')
private val UnicodeNumberCategories = setOf(
    CharCategory.DECIMAL_DIGIT_NUMBER,
    CharCategory.LETTER_NUMBER,
    CharCategory.OTHER_NUMBER,
)
private const val SupplementaryLetterMin = 0x10000
private const val SupplementarySymbolBlockStart = 0x1F000
private const val SupplementarySymbolBlockEnd = 0x1FFFF
private const val SupplementaryMax = 0x3FFFF
private const val HighSurrogateBase = 0xD800
private const val LowSurrogateBase = 0xDC00
private const val SurrogateShift = 10

/** A tokenized word span inside a block string, matching `tts.js`'s word tokenization. */
data class WordSpan(
    val index: Int,
    val word: String,
    val start: Int,
    val end: Int,
)

/** A slice of a longer block suitable for a single Android `TextToSpeech.speak()` call. */
data class TextChunk(
    val text: String,
    val startOffset: Int,
)

/**
 * Tokenizes [blockText] with the same Unicode word/apostrophe/hyphen rules as `tts.js`:
 * `[\p{L}\p{N}]+(?:['\u2018\u2019\u201B\u02BC\-][\p{L}\p{N}]+)*`.
 */
internal fun tokenizeBlockWords(blockText: String): List<WordSpan> {
    val spans = mutableListOf<WordSpan>()
    var i = 0
    while (i < blockText.length) {
        val firstStep = wordUnitLength(blockText, i)
        if (firstStep == 0) {
            i++
        } else {
            val end = scanWordEnd(blockText, i + firstStep)
            spans += WordSpan(index = spans.size, word = blockText.substring(i, end), start = i, end = end)
            i = end
        }
    }
    return spans
}

private fun scanWordEnd(text: String, start: Int): Int {
    var i = start
    var scanning = true
    while (scanning && i < text.length) {
        val step = wordUnitLength(text, i)
        val afterJoiner = if (step == 0 && text[i] in JoinerChars) wordUnitLength(text, i + 1) else 0
        when {
            step > 0 -> i += step
            afterJoiner > 0 -> i += 1 + afterJoiner
            else -> scanning = false
        }
    }
    return i
}

private fun wordUnitLength(text: String, index: Int): Int {
    if (index >= text.length) return 0
    val ch = text[index]
    return when {
        ch.isLetterOrDigit() || ch.category in UnicodeNumberCategories -> 1
        ch.isHighSurrogate() && index + 1 < text.length && text[index + 1].isLowSurrogate() -> {
            val cp = SupplementaryLetterMin +
                ((ch.code - HighSurrogateBase) shl SurrogateShift) +
                (text[index + 1].code - LowSurrogateBase)
            val isWordCodePoint = cp in SupplementaryLetterMin..SupplementaryMax &&
                cp !in SupplementarySymbolBlockStart..SupplementarySymbolBlockEnd
            if (isWordCodePoint) 2 else 0
        }
        else -> 0
    }
}

/**
 * Maps a synthesizer-reported character range `[charStart, charEnd)` onto the matching [TtsActiveWord].
 * Binary-searches overlapping spans first; if the range lands strictly on punctuation/whitespace,
 * picks the nearest token within the block so the highlight never stalls unnecessarily.
 */
internal fun wordAtCharOffset(words: List<WordSpan>, charStart: Int, charEnd: Int): TtsActiveWord? {
    if (words.isEmpty() || charStart < 0) return null
    val effectiveEnd = maxOf(charEnd, charStart + 1)
    var low = 0
    var high = words.lastIndex
    while (low <= high) {
        val mid = (low + high) ushr 1
        val span = words[mid]
        when {
            effectiveEnd <= span.start -> high = mid - 1
            charStart >= span.end -> low = mid + 1
            else -> return TtsActiveWord(span.index, span.word, startSec = 0.0, endSec = 0.0)
        }
    }
    val chosen = when {
        low in words.indices && high in words.indices -> {
            val distPrev = charStart - words[high].end
            val distNext = words[low].start - effectiveEnd
            if (distPrev <= distNext) words[high] else words[low]
        }
        low in words.indices -> words[low]
        high in words.indices -> words[high]
        else -> return null
    }
    return TtsActiveWord(chosen.index, chosen.word, startSec = 0.0, endSec = 0.0)
}

/**
 * Splits [text] into chunks no longer than [maxLength], preferring sentence boundaries, then
 * whitespace, then a hard cut, preserving each chunk's exact [TextChunk.startOffset] into [text].
 */
internal fun splitForMaxLength(text: String, maxLength: Int): List<TextChunk> {
    if (text.isEmpty() || maxLength <= 0) return emptyList()
    if (text.length <= maxLength) return listOf(TextChunk(text = text, startOffset = 0))

    val chunks = mutableListOf<TextChunk>()
    var offset = 0
    while (offset < text.length) {
        val remaining = text.length - offset
        if (remaining <= maxLength) {
            chunks += TextChunk(text = text.substring(offset), startOffset = offset)
            break
        }
        val limit = offset + maxLength
        val splitAt = findChunkSplit(text, offset, limit)
        chunks += TextChunk(text = text.substring(offset, splitAt), startOffset = offset)
        offset = splitAt
    }
    return chunks
}

private fun findChunkSplit(text: String, start: Int, limit: Int): Int {
    for (i in limit downTo start + 1) {
        val prev = text[i - 1]
        val curr = text.getOrNull(i)
        if (prev in SentenceTerminators && (curr == null || curr.isWhitespace())) {
            return i
        }
    }
    for (i in limit downTo start + 1) {
        if (text[i - 1].isWhitespace()) {
            return i
        }
    }
    return if (limit > start + 1 && isInsideSurrogatePair(text, limit)) limit - 1 else limit
}

private fun isInsideSurrogatePair(text: String, index: Int): Boolean =
    index in 1 until text.length && text[index - 1].isHighSurrogate() && text[index].isLowSurrogate()

/** Short preview sentence matching the primary language of [locale]. */
internal fun localizedPreviewSample(locale: String): String {
    val lang = locale.trim().lowercase().substringBefore('-').substringBefore('_')
    return when (lang) {
        "fr" -> "Bonjour, ceci est un aperçu de cette voix."
        "es" -> "Hola, esta es una muestra de esta voz."
        "de" -> "Hallo, dies ist eine Vorschau dieser Stimme."
        "it" -> "Ciao, questa è un'anteprima di questa voce."
        "pt" -> "Olá, esta é uma prévia desta voz."
        "nl" -> "Hallo, dit is een voorbeeld van deze stem."
        else -> "Hello, this is a preview of this voice."
    }
}

/**
 * Calibrated piecewise-linear mapping from user speed multiplier (`0.5×..2.5×`) onto iOS
 * `AVSpeechUtterance` rate bounds (`1.0×` maps exactly to [defaultRate]).
 */
internal fun mapIosSpeechRate(speed: Double, minRate: Float, defaultRate: Float, maxRate: Float): Float {
    val safeSpeed = if (speed.isNaN()) DefaultSpeechSpeed else speed.coerceIn(MinSpeechSpeed, MaxSpeechSpeed)
    val mapped = if (safeSpeed <= DefaultSpeechSpeed) {
        val slowFloor = maxOf(minRate, defaultRate * SlowRateFactor)
        val fraction = ((safeSpeed - MinSpeechSpeed) / (DefaultSpeechSpeed - MinSpeechSpeed)).toFloat()
        slowFloor + (defaultRate - slowFloor) * fraction
    } else {
        val fastCeiling = minOf(maxRate, defaultRate + (maxRate - defaultRate) * FastRateShare)
        val fraction = ((safeSpeed - DefaultSpeechSpeed) / (MaxSpeechSpeed - DefaultSpeechSpeed)).toFloat()
        defaultRate + (fastCeiling - defaultRate) * fraction
    }
    return mapped.coerceIn(minRate, maxRate)
}
