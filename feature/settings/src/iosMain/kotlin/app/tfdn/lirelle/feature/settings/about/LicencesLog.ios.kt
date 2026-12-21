package app.tfdn.lirelle.feature.settings.about

private const val LogTag = "Licences"

internal actual fun logLicenceWarning(message: String, cause: Throwable?) {
    if (cause != null) {
        println("$LogTag: $message ($cause)")
    } else {
        println("$LogTag: $message")
    }
}
