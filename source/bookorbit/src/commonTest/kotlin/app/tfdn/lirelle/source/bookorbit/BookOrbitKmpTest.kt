package app.tfdn.lirelle.source.bookorbit

import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.library.model.ReadState
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.source.bookorbit.history.HistoryCovers
import app.tfdn.lirelle.source.bookorbit.library.AudioCovers
import app.tfdn.lirelle.source.bookorbit.library.LibraryMapper
import app.tfdn.lirelle.source.bookorbit.library.dto.BookCardDto
import app.tfdn.lirelle.source.bookorbit.network.ApiJson
import app.tfdn.lirelle.source.bookorbit.network.BookOrbitHttpException
import app.tfdn.lirelle.source.bookorbit.network.CallKind
import app.tfdn.lirelle.source.bookorbit.network.ErrorMapper
import app.tfdn.lirelle.source.bookorbit.network.OidcRedirect
import app.tfdn.lirelle.source.bookorbit.network.ServerFeatures
import app.tfdn.lirelle.source.bookorbit.network.authorIdOf
import app.tfdn.lirelle.source.bookorbit.network.bookIdOf
import app.tfdn.lirelle.source.bookorbit.network.bookOrbit
import app.tfdn.lirelle.source.bookorbit.network.bookOrbitUrl
import app.tfdn.lirelle.source.bookorbit.network.buildAuthorizationUrl
import app.tfdn.lirelle.source.bookorbit.network.fileIdOf
import app.tfdn.lirelle.source.bookorbit.network.revisionOf
import app.tfdn.lirelle.source.bookorbit.network.seriesIdOf
import app.tfdn.lirelle.source.bookorbit.network.versionOf
import io.ktor.http.Url
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Verifies shared BookOrbit IDs, URLs, covers, OIDC parsing, mappers, and error mapping across Android and iOS. */
class BookOrbitKmpTest {

    @Test
    fun idsAndNumbersRoundTripAndRejectMalformedValues() {
        assertEquals(42L, bookIdOf(42L).bookOrbit())
        assertEquals(7L, fileIdOf(7L).bookOrbit())
        assertEquals(13L, seriesIdOf(13L).bookOrbit())
        assertEquals(99L, authorIdOf(99L).bookOrbit())
        assertEquals(5, revisionOf(versionOf(5)))
        assertEquals(0, revisionOf(null))

        assertFailsWith<IllegalStateException> { BookId("not-a-number").bookOrbit() }
        assertFailsWith<IllegalStateException> { BookId("042").bookOrbit() }
        assertFailsWith<IllegalStateException> { revisionOf("+1") }
    }

    @Test
    fun urlsAndCoversEncodeSegmentsAndVersions() {
        assertEquals(
            "https://books.example/sub/api/v1/books/42/files",
            bookOrbitUrl("https://books.example/sub", "books", "42", "files"),
        )
        assertEquals(
            "https://books.example/api/v1/books/42/thumbnail?t=v1+2%2F3",
            HistoryCovers("https://books.example").url(42L, "thumbnail", "v1 2/3"),
        )
        assertEquals(
            "https://books.example/api/v1/books/42/cover",
            HistoryCovers("https://books.example").url(42L, "cover", null),
        )
        val audio = AudioCovers("https://books.example").of(42L, "2026-01-01T00:00:00Z")
        assertEquals(
            "https://books.example/api/v1/books/42/cover?medium=audio&t=2026-01-01T00%3A00%3A00Z",
            audio.url,
        )
        assertEquals(
            "https://books.example/api/v1/books/42/thumbnail?medium=audio&t=2026-01-01T00%3A00%3A00Z",
            audio.thumbnailUrl,
        )
    }

    @Test
    fun oidcAuthorizationUrlAndRedirectParsingWorkInCommonMain() {
        val built = Url(
            buildAuthorizationUrl(
                authorizationEndpoint = "https://auth.example.com/authorize?tenant=a",
                clientId = "client-1",
                scopes = "openid profile",
                state = "state-1",
                nonce = "nonce-1",
                codeChallenge = "challenge-1",
            ),
        )
        assertEquals("auth.example.com", built.host)
        assertEquals("a", built.parameters["tenant"])
        assertEquals("code", built.parameters["response_type"])
        assertEquals("client-1", built.parameters["client_id"])
        assertEquals("bookorbit://oauth2-callback", built.parameters["redirect_uri"])
        assertEquals("openid profile", built.parameters["scope"])
        assertEquals("challenge-1", built.parameters["code_challenge"])
        assertEquals("S256", built.parameters["code_challenge_method"])
        assertEquals("state-1", built.parameters["state"])
        assertEquals("nonce-1", built.parameters["nonce"])

        assertEquals(
            OidcRedirect.Code(code = "abc/1", state = "state-1"),
            OidcRedirect.parse("bookorbit://oauth2-callback?code=abc%2F1&state=state-1#frag"),
        )
        assertEquals(
            OidcRedirect.Denied(state = "state-1"),
            OidcRedirect.parse("bookorbit://oauth2-callback?error=access_denied&state=state-1"),
        )
        assertEquals(
            OidcRedirect.Refused,
            OidcRedirect.parse("bookorbit://oauth2-callback?code=%zz&state=state-1"),
        )
        assertEquals(
            OidcRedirect.Refused,
            OidcRedirect.parse("bookorbit://oauth2-callback?code=abc&state=%"),
        )
    }

    @Test
    fun libraryMapperAndErrorsWorkInCommonMain() {
        val dto = ApiJson.decodeFromString(
            BookCardDto.serializer(),
            """
            {
              "id": 42,
              "title": "Dune",
              "authors": ["Frank Herbert"],
              "hasCover": true,
              "coverVersion": "v2 3",
              "readingProgress": 35.4,
              "readStatus": {"status": "reading", "updatedAt": "2026-01-10T12:00:00Z"},
              "files": [{"id": 7, "format": "EPUB", "role": "PRIMARY"}]
            }
            """.trimIndent(),
        )
        val summary = LibraryMapper("https://books.example").summary(dto)
        assertEquals(BookId("42"), summary.id)
        assertEquals("Dune", summary.title)
        assertEquals(listOf("Frank Herbert"), summary.authors)
        assertEquals("https://books.example/api/v1/books/42/thumbnail?t=v2+3", summary.coverUrl)
        assertEquals(ReadState.Reading, summary.readState)
        assertEquals(35, summary.progressPercent)

        val errors = ErrorMapper(ApiJson)
        assertEquals(ApiError.InvalidCredentials, errors.map(BookOrbitHttpException(401), CallKind.Login))
        assertEquals(ApiError.SessionExpired, errors.map(BookOrbitHttpException(401), CallKind.Authenticated))
        assertEquals(ApiError.TooManyAttempts, errors.map(BookOrbitHttpException(429), CallKind.Authenticated))
        assertTrue(ServerFeatures.versionAtLeast("3.11.0", 3, 11))
        assertFalse(ServerFeatures.versionAtLeast("3.10.9", 3, 11))
    }
}
