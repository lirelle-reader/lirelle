package app.tfdn.lirelle.source.bookorbit.downloads

import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.watch.WatchDownloadSource
import app.tfdn.lirelle.core.watch.WatchDownloadTicket
import app.tfdn.lirelle.core.watch.WatchMediaOverlayTicket
import app.tfdn.lirelle.core.watch.WatchOverlayTicketFile
import app.tfdn.lirelle.core.watch.WatchTicketFile
import app.tfdn.lirelle.core.watch.WatchTicketResult
import app.tfdn.lirelle.source.bookorbit.network.ApiProvider
import app.tfdn.lirelle.source.bookorbit.network.BookOrbitHttpException
import app.tfdn.lirelle.source.bookorbit.network.CallKind
import app.tfdn.lirelle.source.bookorbit.network.ErrorMapper
import app.tfdn.lirelle.source.bookorbit.network.ServerFeatures
import app.tfdn.lirelle.source.bookorbit.network.bookOrbit
import app.tfdn.lirelle.source.bookorbit.network.fileIdOf
import kotlin.time.Instant
import kotlinx.coroutines.CancellationException

/**
 * BookOrbit implementation of [WatchDownloadSource] backed by `POST /api/v1/watch-downloads` and
 * `POST /api/v1/watch-downloads/media-overlay`.
 *
 * Gated neutrally on [ServerFeatures.supportsAttestedRoutes]: if the server locks attestation-gated routes
 * (`403 APP_ATTEST_REQUIRED`) or does not implement the endpoint (`404`), returns [WatchTicketResult.Unavailable]
 * so the caller falls back transparently to phone-to-watch local transfer.
 */
internal class BookOrbitWatchDownloadSource(
    private val api: ApiProvider<WatchDownloadApi>,
    private val errors: ErrorMapper,
    private val features: ServerFeatures,
    private val serverUrl: () -> String?,
) : WatchDownloadSource {

    override suspend fun supportsWatchDownloads(): Boolean = features.supportsAttestedRoutes()

    override suspend fun issueAudiobookTicket(
        bookId: BookId,
        fileIds: List<FileId>,
    ): WatchTicketResult<WatchDownloadTicket> {
        val uniqueIds = fileIds.distinct().map { it.bookOrbit() }
        if (uniqueIds.isEmpty()) return WatchTicketResult.Unavailable
        return call { remote ->
            val dto = remote.create(
                CreateWatchDownloadRequest(bookId = bookId.bookOrbit(), fileIds = uniqueIds),
            )
            WatchDownloadTicket(
                token = dto.token,
                expiresAt = Instant.parse(dto.expiresAt),
                files = dto.files.map { file ->
                    WatchTicketFile(
                        fileId = fileIdOf(file.fileId),
                        format = file.format,
                        sizeBytes = file.sizeBytes,
                        downloadPath = file.downloadPath,
                    )
                },
                coverPath = dto.coverPath,
            )
        }
    }

    override suspend fun issueMediaOverlayTicket(
        bookId: BookId,
        fileId: FileId,
        hrefs: List<String>,
    ): WatchTicketResult<WatchMediaOverlayTicket> {
        val uniqueHrefs = hrefs.map(String::trim).filter(String::isNotEmpty).distinct()
        if (uniqueHrefs.isEmpty()) return WatchTicketResult.Unavailable
        return call { remote ->
            val dto = remote.createMediaOverlay(
                CreateWatchMediaOverlayDownloadRequest(
                    bookId = bookId.bookOrbit(),
                    fileId = fileId.bookOrbit(),
                    hrefs = uniqueHrefs,
                ),
            )
            WatchMediaOverlayTicket(
                token = dto.token,
                expiresAt = Instant.parse(dto.expiresAt),
                files = dto.files.map { file ->
                    WatchOverlayTicketFile(
                        href = file.href,
                        mediaType = file.mediaType,
                        sizeBytes = file.sizeBytes,
                        downloadPath = file.downloadPath,
                    )
                },
                coverPath = dto.coverPath,
            )
        }
    }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun <T> call(block: suspend (WatchDownloadApi) -> T): WatchTicketResult<T> {
        val remote = serverUrl()?.let(api::forServer)
            ?: return WatchTicketResult.Error(ApiError.SessionExpired)
        when (val probe = features.probeAttestedRoutesOutcome()) {
            ServerFeatures.AttestedProbeOutcome.Unlocked -> Unit
            ServerFeatures.AttestedProbeOutcome.Locked -> return WatchTicketResult.Unavailable
            is ServerFeatures.AttestedProbeOutcome.Failed -> return WatchTicketResult.Error(probe.error)
        }
        return try {
            WatchTicketResult.Issued(block(remote))
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (throwable: Exception) {
            mapFailure(throwable)
        }
    }

    private fun mapFailure(throwable: Exception): WatchTicketResult<Nothing> {
        if (errors.isAttestationRefused(throwable)) {
            features.markAttestedRoutesLocked()
            return WatchTicketResult.Unavailable
        }
        val mapped = errors.map(throwable, CallKind.Authenticated)
        if (mapped == ApiError.DefaultPasswordMustChange) {
            return WatchTicketResult.Error(mapped)
        }
        val http = throwable as? BookOrbitHttpException
        return when (http?.code) {
            HttpNotFound -> WatchTicketResult.Unavailable
            HttpForbidden -> WatchTicketResult.Forbidden
            else -> WatchTicketResult.Error(mapped)
        }
    }

    private companion object {
        const val HttpForbidden = 403
        const val HttpNotFound = 404
    }
}
