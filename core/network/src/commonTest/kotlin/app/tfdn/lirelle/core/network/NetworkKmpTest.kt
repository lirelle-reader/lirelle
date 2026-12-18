package app.tfdn.lirelle.core.network

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NetworkKmpTest {

    @Test
    fun serverAddressNormalisesAndRejectsInvalidInputs() {
        assertEquals(
            ServerAddress.Valid("https://books.example.com", isCleartext = false),
            ServerAddress.parse("  HTTPS://Books.Example.COM/?  "),
        )
        assertEquals(
            ServerAddress.Valid("http://homeserver:3000", isCleartext = true),
            ServerAddress.parse("http://homeserver:3000/?q=1#frag"),
        )
        assertEquals(ServerAddress.Invalid, ServerAddress.parse("ftp://books.example.com"))
        assertEquals(ServerAddress.Invalid, ServerAddress.parse("https://user:pass@books.example.com"))
        assertEquals(ServerAddress.Invalid, ServerAddress.parse("books example com"))
        assertEquals(ServerAddress.Invalid, ServerAddress.parse("http://host:0"))
        assertEquals(ServerAddress.Invalid, ServerAddress.parse("https://[garbage]"))
    }

    @Test
    fun userAgentFormatsAndroidAndIosAndStripsUnsafeCharacters() {
        val ios = formatPlatformUserAgent("1.2.1", "iOS", "27.3", "iPhone (Pro)")
        assertEquals("Lirelle/1.2.1", ios.app)
        assertEquals("Lirelle/1.2.1 (iOS 27.3; iPhone _Pro_)", ios.value)

        val emoji = formatUserAgent("1.0", "16", "Phone📚")
        assertEquals("Lirelle/1.0 (Android 16; Phone_)", emoji.value)
    }

    @Test
    fun deviceLabelAndPkceWorkAcrossPlatforms() {
        assertEquals("iPad Pro (Lirelle)", formatDeviceLabel("  iPad Pro  "))
        val verifier = Pkce.randomToken()
        val challenge = Pkce.challenge(verifier)
        assertTrue(verifier.length >= 43)
        assertTrue(challenge.isNotBlank())
        assertFalse(verifier == challenge)
    }

    @Test
    fun oidcStartRedactsQueryAndDiagnosisStripsQuery() {
        val start = OidcStart("https://auth.example.test/authorize?state=secret123", "lirelle")
        assertTrue("auth.example.test" in start.toString())
        assertFalse("secret123" in start.toString())

        val nonHttp = OidcStart("about:blank?state=secret123", null)
        assertTrue("<redacted>" in nonHttp.toString())
        assertFalse("secret123" in nonHttp.toString())

        val diag = IllegalStateException("failed at https://host/path?token=xyz").diagnosis()
        assertTrue("IllegalStateException" in diag)
        assertFalse("token=xyz" in diag)
    }
}
