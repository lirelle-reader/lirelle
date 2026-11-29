package app.tfdn.lirelle.source.audiobookshelf.listening

import app.tfdn.lirelle.core.library.model.FormatFilter
import app.tfdn.lirelle.core.library.model.NextVolume
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiErrorException
import app.tfdn.lirelle.source.audiobookshelf.library.AbsFormats
import app.tfdn.lirelle.source.audiobookshelf.library.AbsRemote
import app.tfdn.lirelle.source.audiobookshelf.library.BySequence
import app.tfdn.lirelle.source.audiobookshelf.library.asBookId
import app.tfdn.lirelle.source.audiobookshelf.library.seriesFilter

/**
 * The book a listener is offered at the end of another: the next of its series that has audio, in the series' order.
 * The series names its library, whose items of that series are asked in their places (`sort=sequence`), whole, as a
 * series' page asks them.
 */
internal object AbsNextVolume {

    /** The next book after [itemId] in the series [seriesId] that has audio; null after the last, or out of it. */
    suspend fun of(remote: AbsRemote, seriesId: String, itemId: String): NextVolume? {
        val series = remote.api.oneSeries(seriesId)
        val libraryId = series.libraryId ?: throw ApiErrorException(ApiError.NotFound)
        val items = remote.api.groupItems(libraryId, seriesFilter(seriesId), limit = 0, page = 0, order = BySequence)
            .results
        val place = items.indexOfFirst { it.id == itemId }
        if (place < 0) return null
        val next = items.drop(place + 1).firstOrNull { FormatFilter.Audio in AbsFormats.of(it) } ?: return null
        val metadata = next.media.metadata
        return NextVolume(
            bookId = next.id.asBookId(),
            title = metadata.title?.takeIf { it.isNotBlank() },
            seriesIndex = metadata.series.firstOrNull { it.id == seriesId }?.sequence?.takeIf { it.isNotBlank() },
        )
    }
}
