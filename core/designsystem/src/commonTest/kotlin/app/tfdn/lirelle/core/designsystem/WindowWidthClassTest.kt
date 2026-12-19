package app.tfdn.lirelle.core.designsystem

import kotlin.test.Test
import kotlin.test.assertEquals

class WindowWidthClassTest {

    @Test
    fun `phone width is compact`() {
        assertEquals(WindowWidthClass.Compact, WindowWidthClass.fromWidthDp(411f))
    }

    @Test
    fun `600dp is the first medium width`() {
        assertEquals(WindowWidthClass.Compact, WindowWidthClass.fromWidthDp(599.9f))
        assertEquals(WindowWidthClass.Medium, WindowWidthClass.fromWidthDp(600f))
    }

    @Test
    fun `840dp is the first expanded width`() {
        assertEquals(WindowWidthClass.Medium, WindowWidthClass.fromWidthDp(839.9f))
        assertEquals(WindowWidthClass.Expanded, WindowWidthClass.fromWidthDp(840f))
    }

    @Test
    fun `tablet portrait width is expanded`() {
        assertEquals(WindowWidthClass.Expanded, WindowWidthClass.fromWidthDp(1001f))
    }
}
