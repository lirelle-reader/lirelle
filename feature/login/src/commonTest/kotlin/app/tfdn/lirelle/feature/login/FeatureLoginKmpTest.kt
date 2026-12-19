package app.tfdn.lirelle.feature.login

import app.tfdn.lirelle.core.session.ServerKind
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FeatureLoginKmpTest {

    @Test
    fun oidcTurnSettlesOnceAndTracksAuthTabMode() = runTest {
        val turn = OidcTurn(hasPendingRequest = { false })
        assertNull(turn.openedInAuthTab)
        assertFalse(turn.closedTabMeansCancelled)

        turn.begin()
        turn.browserOpened(authTab = false)
        assertEquals(false, turn.openedInAuthTab)
        assertTrue(turn.closedTabMeansCancelled)

        var outcomes = 0
        assertTrue(turn.settle { outcomes++ })
        assertFalse(turn.settle { outcomes++ })
        assertEquals(1, outcomes)
        assertNull(turn.openedInAuthTab)
    }

    @Test
    fun oidcTurnAuthTabDoesNotCancelOnResume() = runTest {
        val turn = OidcTurn(hasPendingRequest = { false })
        turn.begin()
        turn.browserOpened(authTab = true)
        assertEquals(true, turn.openedInAuthTab)
        assertFalse(turn.closedTabMeansCancelled)
    }

    @Test
    fun providerPageOutcomeRecognizesKomgaKavitaAndCleartext() {
        val komga = "https://bd.example.com"
        assertEquals(
            ProviderPageOutcome.SignedIn,
            providerPageOutcome(ServerKind.Komga, komga, "$komga/?server_redirect=Y") { false },
        )
        assertEquals(
            ProviderPageOutcome.Refused,
            providerPageOutcome(ServerKind.Komga, komga, "$komga/login?server_redirect=Y&error=denied") { false },
        )
        assertEquals(
            ProviderPageOutcome.Unencrypted,
            providerPageOutcome(ServerKind.Komga, komga, "http://auth.example.com/login") { false },
        )

        val kavita = "https://books.example.com"
        assertEquals(
            ProviderPageOutcome.SignedIn,
            providerPageOutcome(ServerKind.Kavita, kavita, "$kavita/home") { true },
        )
        assertNull(providerPageOutcome(ServerKind.Kavita, kavita, "$kavita/oidc/login") { true })
        assertEquals("auth.example.com", pageHost("https://Auth.Example.com/login"))
        assertNull(pageHost("about:blank"))
    }

    @Test
    fun hasSessionCookieMatchesKind() {
        assertTrue(hasSessionCookie("KOMGA-SESSION=abc", ServerKind.Komga))
        assertFalse(hasSessionCookie("other=abc", ServerKind.Komga))
        assertTrue(hasSessionCookie(".AspNetCore.CookiesC1=xyz", ServerKind.Kavita))
        assertFalse(hasSessionCookie(".AspNetCore.Correlation.abc=xyz", ServerKind.Kavita))
        assertFalse(hasSessionCookie("session=abc", ServerKind.BookOrbit))
    }

    @Test
    fun secretsAreRedactedInToStringAndLockedMinutesRoundsUp() {
        val state = SignInUiState(password = "secret", key = "api-key")
        assertFalse("secret" in state.toString())
        assertFalse("api-key" in state.toString())
        assertFalse("cookie-val" in ProviderPageEnd.SignedIn("cookie-val").toString())

        assertEquals(1, lockedMinutes(0))
        assertEquals(1, lockedMinutes(1))
        assertEquals(1, lockedMinutes(60))
        assertEquals(2, lockedMinutes(61))
    }
}
