package app.tfdn.lirelle.feature.settings.about

import android.util.Log

/** The tag of the warning logged when the list cannot be read. */
private const val LogTag = "Licences"

internal actual fun logLicenceWarning(message: String, cause: Throwable?) {
    if (cause != null) Log.w(LogTag, message, cause) else Log.w(LogTag, message)
}
