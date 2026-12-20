package app.tfdn.lirelle.feature.player.service

/**
 * The one rule for a narrated section's title, in the notification as on the app's screens: its own [title], or
 * when it has none "Section N", N its 1-based place in the book's reading order ([sectionIndex]; its [position]
 * among the narrated sections when that is not known), named by [untitled].
 */
fun sectionTitle(title: String, sectionIndex: Int?, position: Int, untitled: (number: Int) -> String): String =
    title.ifBlank { untitled((sectionIndex ?: position) + 1) }
