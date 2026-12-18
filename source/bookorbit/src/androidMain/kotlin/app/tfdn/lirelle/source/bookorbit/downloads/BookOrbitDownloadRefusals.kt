package app.tfdn.lirelle.source.bookorbit.downloads

import app.tfdn.lirelle.core.downloads.DownloadRefusals
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.source.bookorbit.network.BookOrbitHttpException
import app.tfdn.lirelle.source.bookorbit.network.CallKind
import app.tfdn.lirelle.source.bookorbit.network.ErrorMapper
import app.tfdn.lirelle.source.bookorbit.network.MaxErrorBodyBytes
import okhttp3.Response
import okio.IOException

/**
 * A BookOrbit server's refusal of a kept file, read as the refusals of its other calls made with the session's
 * token: the answer is handed to the error mapper as the exception those calls throw.
 */
internal class BookOrbitDownloadRefusals(private val errors: ErrorMapper) : DownloadRefusals {
    override fun refusal(response: Response): ApiError {
        val rawBody = try {
            response.peekBody(MaxErrorBodyBytes).string()
        } catch (_: IOException) {
            null
        }
        return errors.map(BookOrbitHttpException(response.code, rawBody), CallKind.Authenticated)
    }
}
