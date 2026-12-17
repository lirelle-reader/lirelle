package app.tfdn.lirelle.feature.player.car

import android.content.Context
import androidx.media3.common.MediaMetadata
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.tfdn.lirelle.core.session.Credential
import app.tfdn.lirelle.core.session.Profile
import app.tfdn.lirelle.core.session.ServerKind
import app.tfdn.lirelle.core.session.Session
import app.tfdn.lirelle.core.session.Tokens
import app.tfdn.lirelle.core.session.UserProfile
import com.google.common.truth.Truth.assertThat
import kotlin.time.Instant
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

private const val Authority = "app.tfdn.lirelle.covers"

/** Filtering, disambiguation and EN/FR item formatting for the car's Profiles tab. */
@RunWith(AndroidJUnit4::class)
class CarProfilesTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val items get() = CarItems(context.resources, Authority, profileId = "p1")

    private fun profile(
        id: String,
        username: String,
        kind: ServerKind = ServerKind.BookOrbit,
        serverUrl: String = "https://books.example/",
        signInNeeded: Boolean = false,
    ): Profile {
        val tokens = Tokens("a", Instant.DISTANT_FUTURE, "r", Instant.DISTANT_FUTURE)
        val credential = when (kind) {
            ServerKind.BookOrbit -> Credential.SessionTokens(1L, tokens)
            ServerKind.Audiobookshelf -> Credential.RotatingTokens("s1", tokens)
            ServerKind.Komga, ServerKind.Kavita -> Credential.ApiKey("key", keyId = "k1")
        }
        return Profile(
            id = id,
            kind = kind,
            session = Session(serverUrl, credential, UserProfile(id, username, username, email = null)),
            signInNeeded = signInNeeded,
        )
    }

    @Test
    fun `only audio-capable profiles are listed unless a non-audio profile is currently active`() {
        val bookOrbit = profile("p1", "foux", ServerKind.BookOrbit)
        val komga = profile("p2", "foux", ServerKind.Komga)
        val kavita = profile("p3", "foux", ServerKind.Kavita)
        val abs = profile("p4", "kid", ServerKind.Audiobookshelf)

        // Active on BookOrbit: Komga and Kavita are omitted; BookOrbit + Audiobookshelf are kept.
        assertThat(carProfilesOf(listOf(bookOrbit, komga, kavita, abs), currentId = "p1").map { it.id })
            .containsExactly("p1", "p4").inOrder()

        // Active on BookOrbit with only a sleeping Komga: single entry -> Profiles tab stays hidden.
        assertThat(carProfilesOf(listOf(bookOrbit, komga), currentId = "p1").map { it.id })
            .containsExactly("p1")

        // Active on Komga with a sleeping BookOrbit: both listed so the driver can switch to BookOrbit.
        assertThat(carProfilesOf(listOf(komga, bookOrbit), currentId = "p2").map { it.id })
            .containsExactly("p2", "p1").inOrder()
    }

    @Test
    fun `server host is added only when two listed profiles share username and server kind`() {
        val home = profile("p1", "foux", ServerKind.BookOrbit, "https://books.home.example/")
        val work = profile("p2", "foux", ServerKind.BookOrbit, "https://books.work.example/")
        val kid = profile("p3", "kid", ServerKind.BookOrbit, "https://books.home.example/")

        val listed = carProfilesOf(listOf(home, work, kid), currentId = "p1")

        assertThat(listed[0].serverHost).isEqualTo("books.home.example")
        assertThat(listed[1].serverHost).isEqualTo("books.work.example")
        assertThat(listed[2].serverHost).isNull()
    }

    @Test
    fun `profile items are browsable folders formatted in English`() {
        val active = CarNode.Profile("p1", "foux", ServerKind.BookOrbit, null, current = true, signInNeeded = false)
        val other = CarNode.Profile("p2", "kid", ServerKind.Audiobookshelf, null, current = false, signInNeeded = false)
        val expired = CarNode.Profile(
            "p3", "foux", ServerKind.BookOrbit, "books.work.example", current = false, signInNeeded = true,
        )

        val activeItem = items.of(active)
        assertThat(activeItem.mediaId).isEqualTo("profile/p1")
        assertThat(activeItem.mediaMetadata.isBrowsable).isTrue()
        assertThat(activeItem.mediaMetadata.isPlayable).isFalse()
        assertThat(activeItem.mediaMetadata.mediaType).isEqualTo(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
        assertThat(activeItem.mediaMetadata.title.toString()).isEqualTo("foux")
        assertThat(activeItem.mediaMetadata.subtitle.toString()).isEqualTo("Active · BookOrbit")

        assertThat(items.of(other).mediaMetadata.subtitle.toString()).isEqualTo("Audiobookshelf")
        assertThat(items.of(expired).mediaMetadata.subtitle.toString())
            .isEqualTo("Sign in required · BookOrbit · books.work.example")
    }

    @Test
    @Config(qualifiers = "fr")
    fun `profile items are formatted in French`() {
        val active = CarNode.Profile("p1", "foux", ServerKind.BookOrbit, null, current = true, signInNeeded = false)
        val expired = CarNode.Profile(
            "p2", "kid", ServerKind.Audiobookshelf, null, current = false, signInNeeded = true,
        )

        assertThat(items.of(active).mediaMetadata.subtitle.toString()).isEqualTo("Actif · BookOrbit")
        assertThat(items.of(expired).mediaMetadata.subtitle.toString()).isEqualTo("Connexion requise · Audiobookshelf")
    }
}
