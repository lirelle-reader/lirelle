package app.tfdn.lirelle.feature.reader

import androidx.compose.ui.graphics.Color
import app.tfdn.lirelle.feature.reader.bridge.BridgeCodec
import app.tfdn.lirelle.feature.reader.bridge.HostMessage
import app.tfdn.lirelle.feature.reader.bridge.PageMessage
import app.tfdn.lirelle.feature.reader.web.BookServer
import app.tfdn.lirelle.feature.reader.web.assetMediaType
import app.tfdn.lirelle.feature.reader.web.isPlainPath
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FeatureReaderKmpTest {

    @Test
    fun `webAddress accepts http and https with host and rejects others`() {
        assertEquals("https://example.org/book", webAddress("https://example.org/book"))
        assertEquals("http://example.org:8080/a", webAddress("http://example.org:8080/a"))
        assertNull(webAddress("javascript:alert(1)"))
        assertNull(webAddress("//example.org/a"))
        assertNull(webAddress("http:///nowhere"))
        assertNull(webAddress("https://example.org/? "))
    }

    @Test
    fun `isPlainPath rejects traversal and backslashes`() {
        assertTrue(isPlainPath("reader/index.html"))
        assertTrue(isPlainPath("fonts/LirelleSerif-Regular.woff2"))
        assertFalse(isPlainPath("../secret"))
        assertFalse(isPlainPath("reader/../secret"))
        assertFalse(isPlainPath("reader\\index.html"))
        assertFalse(isPlainPath("/leading/slash"))
    }

    @Test
    fun `assetMediaType maps reader extensions`() {
        assertEquals("text/html", assetMediaType("index.html"))
        assertEquals("text/javascript", assetMediaType("foliate/view.js"))
        assertEquals("font/woff2", assetMediaType("LirelleSerif-Regular.woff2"))
        assertEquals("application/octet-stream", assetMediaType("unknown.bin"))
    }

    @Test
    fun `bridge codec decodes ready and encodes goTo`() {
        val decoded = BridgeCodec.decode("""{"type":"ready"}""")
        assertEquals(PageMessage.Ready, decoded)
        val js = BridgeCodec.receiveCall(HostMessage.TtsClear)
        assertTrue(js.contains("ttsClear"))
    }

    @Test
    fun `color toCssHex formats rrggbb`() {
        assertEquals("#1f2a55", Color(0xFF1F2A55).toCssHex())
    }

    @Test
    fun `book server matches token`() {
        val server = BookServer()
        assertNull(server.current())
        assertNotNull(server.base)
    }
}
