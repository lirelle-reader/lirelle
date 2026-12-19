package app.tfdn.lirelle.core.network

import io.ktor.http.parseUrl
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class IosSessionAuthorizerTest {

    @Test
    fun `isSameOrigin matches exact scheme host and effective port`() {
        val server = requireNotNull(parseUrl("https://Books.Example.com/api"))
        assertTrue(isSameOrigin(requireNotNull(parseUrl("https://books.example.com:443/v1/books")), server))
        assertTrue(isSameOrigin(requireNotNull(parseUrl("https://books.example.com/other")), server))
        assertFalse(isSameOrigin(requireNotNull(parseUrl("http://books.example.com/v1/books")), server))
        assertFalse(isSameOrigin(requireNotNull(parseUrl("https://books.example.com:8443/v1/books")), server))
        assertFalse(isSameOrigin(requireNotNull(parseUrl("https://evil.example.com/v1/books")), server))
    }
}
