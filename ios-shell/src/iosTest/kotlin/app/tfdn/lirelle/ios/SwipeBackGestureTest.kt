package app.tfdn.lirelle.ios

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SwipeBackGestureTest {

    @Test
    fun `shouldPopOnSwipeEnd pops on distance or velocity threshold`() {
        assertFalse(shouldPopOnSwipeEnd(offsetPx = 119f, velocityPxPerSec = 100f, widthPx = 400))
        assertTrue(shouldPopOnSwipeEnd(offsetPx = 125f, velocityPxPerSec = 0f, widthPx = 400))
        assertTrue(shouldPopOnSwipeEnd(offsetPx = 30f, velocityPxPerSec = 700f, widthPx = 400))
        assertFalse(shouldPopOnSwipeEnd(offsetPx = 200f, velocityPxPerSec = 1000f, widthPx = 0))
    }
}
