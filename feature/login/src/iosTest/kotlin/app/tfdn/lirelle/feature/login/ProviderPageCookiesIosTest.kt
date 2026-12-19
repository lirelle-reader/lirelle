package app.tfdn.lirelle.feature.login

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import platform.Foundation.NSDate
import platform.Foundation.NSHTTPCookie
import platform.Foundation.NSHTTPCookieDomain
import platform.Foundation.NSHTTPCookieExpires
import platform.Foundation.NSHTTPCookieName
import platform.Foundation.NSHTTPCookiePath
import platform.Foundation.NSHTTPCookieSecure
import platform.Foundation.NSHTTPCookieValue
import platform.Foundation.dateWithTimeIntervalSince1970

class ProviderPageCookiesIosTest {

    private fun cookie(
        nameValue: Pair<String, String>,
        domain: String = "kavita.example.com",
        path: String = "/",
        secure: Boolean = false,
        expiresEpochSeconds: Double? = null,
    ): NSHTTPCookie {
        val props = mutableMapOf<Any?, Any?>(
            NSHTTPCookieName to nameValue.first,
            NSHTTPCookieValue to nameValue.second,
            NSHTTPCookieDomain to domain,
            NSHTTPCookiePath to path,
        )
        if (secure) props[NSHTTPCookieSecure] = "TRUE"
        if (expiresEpochSeconds != null) {
            props[NSHTTPCookieExpires] = NSDate.dateWithTimeIntervalSince1970(expiresEpochSeconds)
        }
        return requireNotNull(NSHTTPCookie.cookieWithProperties(props))
    }

    @Test
    fun `formatMatchingCookies orders longest path first and filters host secure and expiry`() {
        val now = 1_700_000_000.0
        val cookies = listOf(
            cookie("root" to "1", domain = "kavita.example.com", path = "/"),
            cookie(".AspNetCore.Cookies" to "tok", domain = ".example.com", path = "/kavita", secure = true),
            cookie("other" to "x", domain = "other.example.com", path = "/"),
            cookie("expired" to "old", domain = "kavita.example.com", path = "/", expiresEpochSeconds = now - 10.0),
        )

        val httpsHeader = formatMatchingCookies(cookies, "https://kavita.example.com/kavita/home", now)
        assertEquals(".AspNetCore.Cookies=tok; root=1", httpsHeader)

        val httpHeader = formatMatchingCookies(cookies, "http://kavita.example.com/kavita/home", now)
        assertEquals("root=1", httpHeader)

        assertNull(formatMatchingCookies(cookies, "https://unrelated.test/", now))
    }
}
