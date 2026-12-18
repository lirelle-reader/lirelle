package app.tfdn.lirelle.core.network

private const val AppName = "Lirelle"
private const val Unknown = "unknown"
internal const val UserAgentHeader = "User-Agent"
private const val Replacement = '_'

/** What a token (the version) may hold besides letters and digits, as HTTP defines it. */
private const val TokenSymbols = "!#$%&'*+-.^_`|~"

/** What a comment (OS version, device model) may not hold although printable: it would end or split it. */
private const val CommentBreakers = "();\\"

/**
 * How Lirelle names itself to a server: [value] on every request, `Lirelle/0.7.0 (Android 16; SM-S931B)`, and its
 * first part, [app], `Lirelle/0.7.0`, which the sign-in WebView adds to its own agent. Nothing personal: the
 * device's model, never the name the user gave it, no account, no identifier.
 */
data class UserAgent(val app: String, val value: String)

/**
 * The [UserAgent] of this version of the app on an Android device. Each field is trimmed, every character a header
 * cannot carry — or that would break the agent's shape — becomes `_` (one per character, an emoji included), and
 * a field left blank says `unknown`.
 */
fun formatUserAgent(version: String, androidRelease: String, model: String): UserAgent =
    formatPlatformUserAgent(
        version = version,
        platformName = "Android",
        platformRelease = androidRelease,
        model = model,
    )

/** The [UserAgent] of this version of the app on any platform ([platformName], e.g. `"Android"` or `"iOS"`). */
fun formatPlatformUserAgent(
    version: String,
    platformName: String,
    platformRelease: String,
    model: String,
): UserAgent {
    val app = "$AppName/${version.cleaned(::isTokenCharacter)}"
    val comment = "$platformName ${platformRelease.cleaned(::isCommentCharacter)}; " +
        model.cleaned(::isCommentCharacter)
    return UserAgent(app = app, value = "$app ($comment)")
}

private fun isTokenCharacter(c: Char): Boolean =
    c in 'A'..'Z' || c in 'a'..'z' || c in '0'..'9' || c in TokenSymbols

private fun isCommentCharacter(c: Char): Boolean = c in ' '..'~' && c !in CommentBreakers

private fun String.cleaned(keeps: (Char) -> Boolean): String {
    val field = trim()
    if (field.isEmpty()) return Unknown
    val out = StringBuilder(field.length)
    var i = 0
    while (i < field.length) {
        val c = field[i]
        if (c.isHighSurrogate() && i + 1 < field.length && field[i + 1].isLowSurrogate()) {
            out.append(Replacement)
            i += 2
        } else {
            out.append(if (keeps(c)) c else Replacement)
            i += 1
        }
    }
    return out.toString()
}
