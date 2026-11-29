package app.tfdn.lirelle.source.audiobookshelf.listening

import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.ids.SeriesId
import app.tfdn.lirelle.core.library.AudioRepository
import app.tfdn.lirelle.core.library.model.AudioManifest
import app.tfdn.lirelle.core.library.model.FormatFilter
import app.tfdn.lirelle.core.library.model.NextVolume
import app.tfdn.lirelle.core.library.model.PlaybackState
import app.tfdn.lirelle.core.library.model.PlaybackWrite
import app.tfdn.lirelle.core.library.model.PlaybackWriteResult
import app.tfdn.lirelle.core.library.model.ReadingSessionReport
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiErrorException
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.source.audiobookshelf.library.AbsFormats
import app.tfdn.lirelle.source.audiobookshelf.library.AbsProfileServer
import app.tfdn.lirelle.source.audiobookshelf.library.AbsProgress
import app.tfdn.lirelle.source.audiobookshelf.library.NotFound
import app.tfdn.lirelle.source.audiobookshelf.library.absItemFile
import app.tfdn.lirelle.source.audiobookshelf.library.absId
import app.tfdn.lirelle.source.audiobookshelf.library.absUuid

/**
 * An Audiobookshelf profile's listening, on its [server] (spec 2026-11-28-068, §3 and §4): a book's manifest from its
 * whole item, read at each load and kept with the profile's [manifests]; its files streamed from their item's file
 * route, the profile's client adding the bearer; the place read from the account's progress record and written only
 * over the version it was made on, the profile's [progress] following each write; the next volume with audio in its
 * series; its sittings sent as local sessions with the profile's [device]. No play session is opened on the server.
 */
internal class AbsAudio(
    private val server: AbsProfileServer,
    progress: AbsProgress,
    private val manifests: AbsManifests,
    device: AbsDevice,
) : AudioRepository {

    private val states = AbsPlaybackStates(progress, manifests)
    private val sittings = AbsSittings(manifests, device)

    /** Read every time: the player's load must see the files as they are now. */
    override suspend fun manifest(bookId: BookId): ApiResult<AudioManifest> {
        val itemId = bookId.absId ?: return NotFound
        return server.call { remote ->
            manifests.read(remote, itemId)?.audio ?: throw ApiErrorException(ApiError.NotFound)
        }
    }

    /** The file's route on the session's server, where the profile's authorizer gives the bearer; no token in it. */
    override fun assetUrl(bookId: BookId, assetId: String): String? {
        val itemId = bookId.absId ?: return null
        val ino = assetId.absUuid() ?: return null
        return server.serverUrl() + "/api/items/" + itemId + "/file/" + ino
    }

    override suspend fun playbackState(bookId: BookId): ApiResult<PlaybackState?> {
        val itemId = bookId.absId ?: return NotFound
        return server.call { remote -> states.state(remote, itemId) }
    }

    override suspend fun savePlaybackState(bookId: BookId, write: PlaybackWrite): ApiResult<PlaybackWriteResult> {
        val itemId = bookId.absId ?: return NotFound
        return server.call { remote -> states.save(remote, itemId, write) }
    }

    /** A sitting is told to the server as a local session of the file's item, which feeds its history. */
    override suspend fun saveListeningSession(fileId: FileId, session: ReadingSessionReport): ApiResult<Unit> {
        val file = fileId.absItemFile() ?: return NotFound
        return server.call { remote -> sittings.send(remote, file.itemId, session) }
    }

    override suspend fun nextAudioVolume(seriesId: SeriesId, bookId: BookId): ApiResult<NextVolume?> {
        val series = seriesId.absId ?: return NotFound
        val itemId = bookId.absId ?: return NotFound
        return server.call { remote ->
            AbsNextVolume.of(remote, series, itemId) { FormatFilter.Audio in AbsFormats.of(it) }
        }
    }
}
