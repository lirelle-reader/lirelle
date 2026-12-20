package app.tfdn.lirelle.feature.settings.about

import platform.Foundation.NSLog

private const val LogTag = "Licences"

internal actual fun logLicenceWarning(message: String, cause: Throwable?) {
    if (cause != null) {
        NSLog("%@: %@ (%@)", LogTag, message, cause.toString())
    } else {
        NSLog("%@: %@", LogTag, message)
    }
}
