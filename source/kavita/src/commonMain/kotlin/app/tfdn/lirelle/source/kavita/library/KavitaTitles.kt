package app.tfdn.lirelle.source.kavita.library

/** The titles Lirelle gives a book Kavita knows no title of, in the app's language. */
interface KavitaTitles {
    /** A volume's, with its [number]: "Tome 3". */
    fun volume(number: String): String

    /** A chapter's, with its [number] or its range: "Chapitre 12". */
    fun chapter(number: String): String

    /** A book's that has neither a number nor a title to go by. */
    fun untitled(): String
}
