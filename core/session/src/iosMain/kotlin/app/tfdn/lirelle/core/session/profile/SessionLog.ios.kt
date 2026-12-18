package app.tfdn.lirelle.core.session.profile

import platform.Foundation.NSLog

internal actual fun logSessionWarning(tag: String, message: String) {
    NSLog("%@: %@", tag, message)
}
