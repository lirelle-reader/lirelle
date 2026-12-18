package app.tfdn.lirelle.source.kavita.library

import android.content.Context
import app.tfdn.lirelle.source.kavita.R

/** The titles from the module's strings, in the language the app is shown in. */
internal class ResourceKavitaTitles(private val context: Context) : KavitaTitles {
    override fun volume(number: String): String = context.getString(R.string.kavita_volume_title, number)

    override fun chapter(number: String): String = context.getString(R.string.kavita_chapter_title, number)

    override fun untitled(): String = context.getString(R.string.kavita_untitled)
}
