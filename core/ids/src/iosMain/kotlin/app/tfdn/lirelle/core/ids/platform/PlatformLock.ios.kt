package app.tfdn.lirelle.core.ids.platform

import platform.Foundation.NSRecursiveLock

actual class PlatformLock actual constructor() {
    private val delegate = NSRecursiveLock()

    actual fun lock() = delegate.lock()

    actual fun unlock() = delegate.unlock()
}
