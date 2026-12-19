package app.tfdn.lirelle.core.ui

import androidx.compose.ui.text.AnnotatedString

private val LineBreakTag = Regex("(?i)<\\s*br\\s*/?\\s*>")
private val BlockEndTag = Regex("(?i)</\\s*(p|div|li|h[1-6])\\s*>")
private val AnyHtmlTag = Regex("<[^>]+>")
private val ExcessBlankLines = Regex("\n{3,}")

actual fun simpleTextOf(html: String): AnnotatedString {
    val plain = html.trim()
        .replace(LineBreakTag, "\n")
        .replace(BlockEndTag, "\n\n")
        .replace(AnyHtmlTag, "")
        .replace("&nbsp;", "\u00A0")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
        .replace("&amp;", "&")
        .replace(ExcessBlankLines, "\n\n")
        .trim()
    return AnnotatedString(plain)
}
