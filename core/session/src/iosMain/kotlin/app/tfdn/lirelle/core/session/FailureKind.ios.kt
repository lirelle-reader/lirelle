@file:OptIn(ExperimentalNativeApi::class)

package app.tfdn.lirelle.core.session

import kotlin.experimental.ExperimentalNativeApi

/** How many causes of a failure are named. */
private const val CausesNamed = 4

/** How many places of its trace are given. */
private const val FramesNamed = 6

actual fun Throwable.kindAndFrames(): String {
    val kinds = generateSequence(this) { it.cause }
        .take(CausesNamed)
        .joinToString(" <- ") { it::class.qualifiedName ?: it::class.simpleName ?: "Throwable" }
    val frames = getStackTrace().take(FramesNamed).joinToString(" < ")
    return if (frames.isEmpty()) kinds else "$kinds at $frames"
}
