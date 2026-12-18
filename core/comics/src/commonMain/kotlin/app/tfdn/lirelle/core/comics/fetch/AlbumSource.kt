package app.tfdn.lirelle.core.comics.fetch

import app.tfdn.lirelle.core.comics.PageSource
import app.tfdn.lirelle.core.comics.PageState
import app.tfdn.lirelle.core.comics.deleteQuietly
import app.tfdn.lirelle.core.comics.openPageOutput
import app.tfdn.lirelle.core.comics.store.Album
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.library.model.PagedKind
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import kotlin.uuid.Uuid
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okio.FileSystem
import okio.IOException
import okio.Path

private const val PartSuffix = ".part"

/**
 * The server's side of the albums of one [kind]: their count, and their pages put in their places. Its calls
 * block while bytes are read and written: they are made where that is allowed.
 *
 * @param source the profile's source, which fetches the pages.
 */
internal class AlbumSource(private val source: PageSource, private val kind: PagedKind) {
    suspend fun pageCount(fileId: FileId): ApiResult<Int> = source.pageCount(kind, fileId)

    /**
     * Fetches the page [index] into its place in the [album]: written beside it under a temporary name and
     * moved there in one step once it is whole and is a picture, so that a file in place is always a page. The
     * temporary name is this fetch's alone: the page may be asked for again while a fetch given up is still
     * ending. Nothing is left behind otherwise, cancellation included, and a fetch given up puts nothing in
     * place; nor does one that ends after the album's profile closed.
     */
    suspend fun page(album: Album, index: Int): PageState {
        val fileSystem = album.fileSystem
        val place = album.page(index)
        val parent = place.parent ?: return PageState.Failed(ApiError.Unexpected)
        val part = parent / "${place.name}.${Uuid.random()}$PartSuffix"
        return try {
            val fetched = source.page(kind, album.fileId, index) {
                if (!album.makeFolder()) throw IOException("The album's folder is not there")
                openPageOutput(fileSystem, part)
            }
            currentCoroutineContext().ensureActive()
            if (fetched is ApiResult.Failure) PageState.Failed(fetched.error) else putInPlace(fileSystem, part, place)
        } catch (_: IOException) {
            // The device's side: the album's folder went while the page was put in place.
            PageState.Failed(ApiError.Unexpected)
        } finally {
            fileSystem.deleteQuietly(part)
        }
    }

    /** What came is kept only if it is a picture. */
    private fun putInPlace(fileSystem: FileSystem, part: Path, place: Path): PageState {
        val size = imageSize(part) ?: return PageState.Failed(ApiError.Unexpected)
        fileSystem.atomicMove(part, place)
        return PageState.Ready(place, size.width, size.height)
    }
}
