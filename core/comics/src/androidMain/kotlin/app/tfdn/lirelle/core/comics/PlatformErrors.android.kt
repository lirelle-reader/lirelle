package app.tfdn.lirelle.core.comics

internal actual fun isOutOfMemoryError(error: Throwable): Boolean = error is OutOfMemoryError
