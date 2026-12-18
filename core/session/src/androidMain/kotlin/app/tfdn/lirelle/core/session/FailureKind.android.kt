package app.tfdn.lirelle.core.session

/** How many causes of a failure are named. */
private const val CausesNamed = 4

/** How many places of its trace are given. */
private const val FramesNamed = 6

actual fun Throwable.kindAndFrames(): String {
    val kinds = generateSequence(this) { it.cause }.take(CausesNamed).joinToString(" <- ") { it.javaClass.name }
    val frames = stackTrace.take(FramesNamed)
        .joinToString(" < ") { "${it.className}.${it.methodName}:${it.lineNumber}" }
    return if (frames.isEmpty()) kinds else "$kinds at $frames"
}
