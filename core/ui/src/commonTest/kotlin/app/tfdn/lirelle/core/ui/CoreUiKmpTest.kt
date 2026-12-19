package app.tfdn.lirelle.core.ui

import androidx.compose.ui.unit.dp
import app.tfdn.lirelle.core.designsystem.WindowWidthClass
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.session.ServerKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CoreUiKmpTest {

    @Test
    fun `grid math computes columns and rows across window sizes`() {
        assertEquals(3, bookGridColumns(360.dp, WindowWidthClass.Compact))
        assertEquals(5, bookGridColumns(900.dp, WindowWidthClass.Expanded))
        assertEquals(1, bookListColumns(WindowWidthClass.Compact))
        assertEquals(2, bookListColumns(WindowWidthClass.Expanded))
        assertEquals(0, rowCount(0, 3))
        assertEquals(2, rowCount(4, 3))
    }

    @Test
    fun `initials and first code point keep surrogate pairs whole`() {
        assertEquals("FH", initialsOf("Frank Herbert"))
        assertEquals("U", initialsOf("Ursula"))
        assertEquals("", initialsOf("   "))
        assertEquals("A", initialOf("alice"))
        assertEquals("🦊", initialOf("🦊fox"))
        assertEquals("?", initialOf("   "))
    }

    @Test
    fun `avatar color index is deterministic and in range`() {
        val index = avatarColorIndex("bookorbit:alice", 8)
        assertTrue(index in 0 until 8)
        assertEquals(index, avatarColorIndex("bookorbit:alice", 8))
    }

    @Test
    fun `profile avatar model maps server kinds`() {
        val model = profileAvatarModel(
            seed = "seed",
            initial = "A",
            kind = ServerKind.Komga,
            picture = null,
            signInNeeded = true,
        )
        assertEquals("K", model.kindLetter)
        assertTrue(model.signInNeeded)
    }

    @Test
    fun `api error flags and paged phase match semantics`() {
        assertTrue(ApiError.ServerUnreachable.isNoNetwork)
        assertTrue(ApiError.ServerUnreachable.canRetry)
        assertFalse(ApiError.NotFound.canRetry)
        val failed = PagedPhase.Failed(ApiError.ServerFailed)
        assertEquals(ApiError.ServerFailed, failed.error)
    }
}
