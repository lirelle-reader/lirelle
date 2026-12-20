package app.tfdn.lirelle.ios

import app.tfdn.lirelle.ios.di.resolveSameOriginAvatarUrl
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class IosAvatarUrlTest {

    @Test
    fun resolvesRelativeAvatarPathOnSameOrigin() {
        assertEquals(
            "https://books.tfdn.cloud/api/v1/users/1/avatar?v=1",
            resolveSameOriginAvatarUrl("https://books.tfdn.cloud", "/api/v1/users/1/avatar?v=1"),
        )
        assertEquals(
            "https://books.tfdn.cloud/api/v1/users/1/avatar",
            resolveSameOriginAvatarUrl("https://books.tfdn.cloud/", "/api/v1/users/1/avatar"),
        )
    }

    @Test
    fun rejectsCrossOriginAndTraversalUrls() {
        assertNull(resolveSameOriginAvatarUrl("https://books.tfdn.cloud", "//evil.example/avatar.png"))
        assertNull(resolveSameOriginAvatarUrl("https://books.tfdn.cloud", "https://evil.example/avatar.png"))
        assertNull(resolveSameOriginAvatarUrl("https://books.tfdn.cloud", "/api/../secret"))
    }
}
