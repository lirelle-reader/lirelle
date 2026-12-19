package app.tfdn.lirelle.core.session

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlinx.coroutines.test.runTest

class WebAuthSessionIosTest {

    @Test
    fun rejectsMalformedUrlAndBlankSchemeWithoutPresenting() = runTest {
        val auth = IosWebAuthSession()

        val badUrl = auth.authenticate("not a url", "lirelle")
        assertIs<WebAuthResult.Failed>(badUrl)
        assertEquals("invalid_url", badUrl.reason)

        val missingHost = auth.authenticate("https://", "lirelle")
        assertIs<WebAuthResult.Failed>(missingHost)
        assertEquals("invalid_url", missingHost.reason)

        val blankScheme = auth.authenticate("https://auth.example.com/authorize", "   ")
        assertIs<WebAuthResult.Failed>(blankScheme)
        assertEquals("blank_callback_scheme", blankScheme.reason)
    }
}
