package app.tfdn.lirelle.core.comics

/** Whether [error] signals memory exhaustion on the current platform (e.g. `OutOfMemoryError` on JVM/Android). */
internal expect fun isOutOfMemoryError(error: Throwable): Boolean
