package app.tfdn.lirelle.core.library

import app.tfdn.lirelle.core.library.net.NetworkState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LibraryKmpTest {

    @Test
    fun networkStateAndMonotonicClockWorkAcrossPlatforms() {
        val offline = NetworkState(online = false, unmetered = false)
        assertFalse(offline.online)
        assertFalse(offline.localNetwork)

        val wifi = NetworkState(online = true, unmetered = true, localNetwork = true)
        assertTrue(wifi.online)
        assertTrue(wifi.unmetered)
        assertTrue(wifi.localNetwork)

        var tick = 100L
        val clock = MonotonicClock { tick }
        assertEquals(100L, clock.nowMillis())
        tick = 250L
        assertEquals(250L, clock.nowMillis())
    }
}
