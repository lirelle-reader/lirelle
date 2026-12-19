package app.tfdn.lirelle.feature.reader.text

/** The ways the device lets the selected text leave the app. Nothing is sent until [perform] is called. */
interface TextActions {
    /**
     * What the device offers now, in the order of the bar and "More": Translate and Define only when an app
     * answers.
     */
    fun available(): List<TextAction>

    /**
     * Starts [action] with [text] cut at 10 000 characters; Copy puts it on the clipboard. False when nothing
     * could start it.
     */
    fun perform(action: TextAction, text: String): Boolean
}

/** Text handed over is cut here: it comes from an untrusted page, and intent extras must stay small. */
internal const val MAX_TEXT_LENGTH = 10_000

internal fun cutSelectedText(text: String): String {
    if (text.length <= MAX_TEXT_LENGTH) return text
    // Never end on half of a surrogate pair.
    val end = if (text[MAX_TEXT_LENGTH - 1].isHighSurrogate()) MAX_TEXT_LENGTH - 1 else MAX_TEXT_LENGTH
    return text.substring(0, end)
}
