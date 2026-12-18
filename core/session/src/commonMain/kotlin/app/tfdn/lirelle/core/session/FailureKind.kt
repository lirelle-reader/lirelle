package app.tfdn.lirelle.core.session

/**
 * What a log may be told of a failure about a profile: the classes of the failure and of its causes, and the
 * first places of its trace. Never its message, which may quote a path, a server's address, an account or a
 * title, and a log leaves the device with a bug report.
 *
 * The places are given as they are, whichever code they are in: a release build renames the application's own
 * classes, so that looking for them by name would find none.
 */
expect fun Throwable.kindAndFrames(): String
