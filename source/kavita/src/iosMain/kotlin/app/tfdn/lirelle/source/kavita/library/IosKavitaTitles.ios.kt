package app.tfdn.lirelle.source.kavita.library

import app.tfdn.lirelle.core.ids.platform.defaultLocaleTag

/**
 * iOS EN/FR localized fallback titles for Kavita volumes and chapters without explicit titles,
 * matching `values/strings.xml` and `values-fr/strings.xml`.
 */
internal class IosKavitaTitles(
    private val localeTag: () -> String = ::defaultLocaleTag,
) : KavitaTitles {

    private fun isFrench(): Boolean = localeTag().startsWith("fr", ignoreCase = true)

    override fun volume(number: String): String =
        if (isFrench()) "Tome $number" else "Volume $number"

    override fun chapter(number: String): String =
        if (isFrench()) "Chapitre $number" else "Chapter $number"

    override fun untitled(): String =
        if (isFrench()) "Sans titre" else "Untitled"
}
