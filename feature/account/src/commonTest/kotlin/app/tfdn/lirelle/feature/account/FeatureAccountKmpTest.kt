package app.tfdn.lirelle.feature.account

import app.tfdn.lirelle.core.session.ServerKind
import app.tfdn.lirelle.core.ui.profileAvatarModel
import app.tfdn.lirelle.feature.account.resources.Res
import app.tfdn.lirelle.feature.account.resources.profiles_remove_body
import app.tfdn.lirelle.feature.account.resources.profiles_remove_body_key
import app.tfdn.lirelle.feature.account.resources.profiles_remove_body_own_key
import app.tfdn.lirelle.feature.account.resources.profiles_remove_body_sleeping_session
import app.tfdn.lirelle.feature.account.switcher.ProfileRow
import app.tfdn.lirelle.feature.account.switcher.displayName
import app.tfdn.lirelle.feature.account.switcher.serverShown
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FeatureAccountKmpTest {

    @Test
    fun serverShownStripsSchemeAndTrailingSlash() {
        assertEquals("livres.example.org", serverShown("https://livres.example.org/"))
        assertEquals("bd.example.org:8443/books", serverShown("HTTPS://bd.example.org:8443/books/"))
        assertEquals("nas.local", serverShown("nas.local"))
    }

    @Test
    fun serverKindDisplayNameReturnsProductNames() {
        assertEquals("BookOrbit", ServerKind.BookOrbit.displayName())
        assertEquals("Komga", ServerKind.Komga.displayName())
        assertEquals("Kavita", ServerKind.Kavita.displayName())
        assertEquals("Audiobookshelf", ServerKind.Audiobookshelf.displayName())
    }

    @Test
    fun pendingCountsTotalsAndEmptyState() {
        assertTrue(PendingCounts().isEmpty)
        val counts = PendingCounts(positions = 1, sessions = 2, bookmarks = 3, highlights = 4)
        assertFalse(counts.isEmpty)
        assertEquals(10, counts.total)
    }

    @Test
    fun removalBodySelectsExpectedResourcePerServerKind() {
        fun sampleRow(kind: ServerKind, current: Boolean, usersOwnKey: Boolean = false) = ProfileRow(
            id = "p0",
            line = "camille · ${kind.displayName()}",
            username = "camille",
            kindName = kind.displayName(),
            kind = kind,
            usersOwnKey = usersOwnKey,
            server = "books.example.org",
            avatar = profileAvatarModel("p0", "C", kind, picture = null, signInNeeded = false),
            current = current,
            signInNeeded = false,
        )

        assertEquals(Res.string.profiles_remove_body, removalBody(sampleRow(ServerKind.BookOrbit, current = true)))
        assertEquals(
            Res.string.profiles_remove_body_sleeping_session,
            removalBody(sampleRow(ServerKind.Audiobookshelf, current = false)),
        )
        assertEquals(Res.string.profiles_remove_body_key, removalBody(sampleRow(ServerKind.Komga, current = true)))
        assertEquals(
            Res.string.profiles_remove_body_own_key,
            removalBody(sampleRow(ServerKind.Kavita, current = true, usersOwnKey = true)),
        )
    }
}
