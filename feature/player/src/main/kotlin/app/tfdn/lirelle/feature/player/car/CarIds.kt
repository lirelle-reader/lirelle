package app.tfdn.lirelle.feature.player.car

import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.SeriesId

/**
 * The media ids of what a car browses: `root`, `tab/<name>`, `series/<id>`, `profile/<id>` and `book/<id>`.
 * They are the app's own text, told apart from the player's items (`resume/<bookId>`, `<bookId>/<chapter>`) by
 * their first word; what follows `series/`, `profile/` or `book/` is kept whole and never read.
 */
internal object CarIds {
    private const val Root = "root"
    private const val TabPrefix = "tab/"
    private const val SeriesPrefix = "series/"
    private const val ProfilePrefix = "profile/"
    private const val BookPrefix = "book/"

    /** The word of each tab in its id: not the constant's name, which may change. */
    private val CarPlace.Tab.word: String
        get() = when (this) {
            CarPlace.Tab.Home -> "home"
            CarPlace.Tab.Downloaded -> "downloaded"
            CarPlace.Tab.Audiobooks -> "audiobooks"
            CarPlace.Tab.Series -> "series"
            CarPlace.Tab.Profiles -> "profiles"
        }

    fun of(place: CarPlace): String = when (place) {
        CarPlace.Root -> Root
        is CarPlace.Tab -> TabPrefix + place.word
        is CarPlace.OneSeries -> SeriesPrefix + place.id.value
        is CarPlace.OneProfile -> ProfilePrefix + place.id
    }

    /** The id of what [node] shows: a tab's, a series' or a profile's is the id of the place it opens. */
    fun of(node: CarNode, profileId: String): String = when (node) {
        is CarNode.Tab -> of(node.tab)
        is CarNode.Series -> of(CarPlace.OneSeries(node.id))
        is CarNode.Profile -> of(CarPlace.OneProfile(node.id))
        is CarNode.Book -> book(node.id, profileId)
    }

    /** Profile-scoped book id: `book/<profileId>/<bookId>` so a stale tap from another profile is rejected. */
    fun book(id: BookId, profileId: String): String = "$BookPrefix$profileId/${id.value}"

    /** Whether [mediaId] is a car book id (for any profile). */
    fun isBook(mediaId: String): Boolean = mediaId.startsWith(BookPrefix)

    /** The place [mediaId] names; null for a book, and for an id that is not one of these. */
    fun placeOf(mediaId: String): CarPlace? = when {
        mediaId == Root -> CarPlace.Root
        mediaId.startsWith(TabPrefix) -> CarPlace.Tab.entries.firstOrNull { TabPrefix + it.word == mediaId }
        mediaId.startsWith(ProfilePrefix) -> mediaId.after(ProfilePrefix)?.let(CarPlace::OneProfile)
        else -> mediaId.after(SeriesPrefix)?.let { CarPlace.OneSeries(SeriesId(it)) }
    }

    /**
     * The book [mediaId] names for [profileId]; null when it is not a book id or belongs to another profile.
     * `profileId` is a local id without `/`; everything after the first `/` is the server's book id, kept whole.
     */
    fun bookOf(mediaId: String, profileId: String): BookId? =
        mediaId.after("$BookPrefix$profileId/")?.let(::BookId)

    /** What follows [prefix]; null without the prefix, or with nothing after it. */
    private fun String.after(prefix: String): String? =
        takeIf { startsWith(prefix) }?.removePrefix(prefix)?.takeIf { it.isNotEmpty() }
}
