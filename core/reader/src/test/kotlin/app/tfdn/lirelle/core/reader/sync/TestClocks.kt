package app.tfdn.lirelle.core.reader.sync

import app.tfdn.lirelle.core.library.MonotonicClock
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.time.Duration
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

/** A monotonic clock and a wall clock moved by hand, together. */
class TestClocks(private val start: Instant = Instant.parse("2026-11-14T10:00:00Z")) {
    private var elapsedMillis = 0L

    val monotonic = MonotonicClock { BootMillis + elapsedMillis }

    val wall: Clock = object : Clock {
        override fun now(): Instant = start + (elapsedMillis).milliseconds
    }

    val now: Instant get() = wall.now()

    fun advance(by: Duration) {
        elapsedMillis += by.inWholeMilliseconds
    }

    private companion object {
        const val BootMillis = 5_000_000L
    }
}
