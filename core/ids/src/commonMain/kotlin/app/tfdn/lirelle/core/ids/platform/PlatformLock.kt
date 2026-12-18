package app.tfdn.lirelle.core.ids.platform

/** Reentrant mutual-exclusion lock usable synchronously from `commonMain`. */
expect class PlatformLock() {
    fun lock()

    fun unlock()
}

inline fun <T> PlatformLock.withLock(block: () -> T): T {
    lock()
    try {
        return block()
    } finally {
        unlock()
    }
}
