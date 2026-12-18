package app.tfdn.lirelle.source.audiobookshelf

import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.library.model.HomeRowExtent
import app.tfdn.lirelle.core.library.model.HomeRowKind
import app.tfdn.lirelle.core.library.model.PagedKind
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiErrorException
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.source.audiobookshelf.comics.NoAbsPages
import app.tfdn.lirelle.source.audiobookshelf.library.AbsHomeLoads
import app.tfdn.lirelle.source.audiobookshelf.library.monotonicMillis
import app.tfdn.lirelle.source.audiobookshelf.listening.AbsDevice
import app.tfdn.lirelle.source.audiobookshelf.listening.bookmarkId
import app.tfdn.lirelle.source.audiobookshelf.listening.clockText
import app.tfdn.lirelle.source.audiobookshelf.network.AbsCall
import app.tfdn.lirelle.source.audiobookshelf.network.AbsErrors
import app.tfdn.lirelle.source.audiobookshelf.network.AbsJson
import app.tfdn.lirelle.source.audiobookshelf.network.AbsJwt
import app.tfdn.lirelle.source.audiobookshelf.network.AbsOidcReturn
import app.tfdn.lirelle.source.audiobookshelf.network.AbsVersion
import app.tfdn.lirelle.source.audiobookshelf.network.LirelleReturn
import app.tfdn.lirelle.source.audiobookshelf.network.StatusRoute
import app.tfdn.lirelle.source.audiobookshelf.network.absUrl
import app.tfdn.lirelle.source.audiobookshelf.network.dto.AbsPermissionsDto
import app.tfdn.lirelle.source.audiobookshelf.network.dto.AbsStatusDto
import app.tfdn.lirelle.source.audiobookshelf.network.dto.AbsUserDto
import app.tfdn.lirelle.source.audiobookshelf.network.requireRecentAbs
import app.tfdn.lirelle.source.audiobookshelf.network.toProfile
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.test.runTest

/** Verifies shared Audiobookshelf logic (bookmarks, OIDC return, JWT, URLs, DTOs, errors) across Android and iOS. */
class AbsKmpTest {

    @Test
    fun bookmarkTimesFormatWithoutTrailingZeroesAndWithClockLayout() {
        assertEquals("0", bookmarkId(0.0))
        assertEquals("0", bookmarkId(-0.0))
        assertEquals("600", bookmarkId(600.0))
        assertEquals("125.5", bookmarkId(125.5))
        assertEquals("0.001", bookmarkId(0.001))
        assertEquals("0.0001", bookmarkId(0.0001))
        assertEquals("12000", bookmarkId(12000.0))
        assertEquals("10000000", bookmarkId(10_000_000.0))

        assertEquals("1:23:45", clockText(5025))
        assertEquals("1:00:05", clockText(3605))
        assertEquals("1:05", clockText(65))
        assertEquals("0:00", clockText(0))
    }

    @Test
    fun oidcReturnParsesCodesDenialsAndRefusals() {
        assertEquals(
            AbsOidcReturn.Code("code/1 with space", "st-1"),
            AbsOidcReturn.parse("$LirelleReturn?code=code%2F1+with+space&state=st-1#frag", LirelleReturn),
        )
        assertEquals(
            AbsOidcReturn.Denied("st-1"),
            AbsOidcReturn.parse("$LirelleReturn?code=undefined&state=st-1", LirelleReturn),
        )
        assertEquals(
            AbsOidcReturn.Denied("st-1"),
            AbsOidcReturn.parse("$LirelleReturn?error=access_denied&state=st-1", LirelleReturn),
        )
        assertEquals(
            AbsOidcReturn.Refused,
            AbsOidcReturn.parse("other://oauth?code=abc&state=st-1", LirelleReturn),
        )
        assertEquals(
            AbsOidcReturn.Refused,
            AbsOidcReturn.parse("$LirelleReturn?code=%zz&state=st-1", LirelleReturn),
        )
        assertEquals(
            AbsOidcReturn.Refused,
            AbsOidcReturn.parse("$LirelleReturn?code=abc", LirelleReturn),
        )
    }

    @Test
    fun urlsAndDtosWorkInCommonMain() {
        assertEquals(
            "https://abs.example/sub/$StatusRoute",
            absUrl("https://abs.example/sub", StatusRoute),
        )
        assertEquals(
            "https://abs.example/api/items/a%2Fb/ebook",
            absUrl("https://abs.example", "api", "items", "a/b", "ebook"),
        )

        val status = AbsJson.decodeFromString(
            AbsStatusDto.serializer(),
            """{"app":"audiobookshelf","serverVersion":"2.38.0","authMethods":["local","openid"]}""",
        )
        assertEquals("audiobookshelf", status.app)
        assertEquals("2.38.0", status.serverVersion)
        assertEquals(listOf("local", "openid"), status.authMethods)

        val profile = AbsUserDto("u-1", "ann", permissions = AbsPermissionsDto(download = false)).toProfile()
        assertEquals("u-1", profile.id)
        assertEquals("ann", profile.username)
        assertFalse(profile.canDownload)

        val device = AbsDevice("lirelle-1", "1.0", "Acme", "Phone", 35).info()
        assertEquals("Lirelle", device.clientName)
        assertEquals("lirelle-1", device.deviceId)
    }

    @Test
    fun versionComparisonAndJwtExpiryWorkWithoutJvmMath() {
        assertTrue(AbsVersion.parse("2.38.0-beta")!! > AbsVersion.Minimum)
        assertEquals(0, AbsVersion.parse("2.26")!!.compareTo(AbsVersion.parse("2.26.0")!!))
        requireRecentAbs("2.26.0")
        assertFailsWith<ApiErrorException> { requireRecentAbs("2.25.9") }

        val receivedAt = Instant.fromEpochSeconds(2_000)
        val encoder = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)
        val header = encoder.encode("""{"alg":"none"}""".encodeToByteArray())
        val payload = encoder.encode("""{"iat":1000,"exp":1600}""".encodeToByteArray())
        val token = "$header.$payload.sig"
        assertEquals(receivedAt + 600.seconds, AbsJwt.expiry(token, receivedAt))
        assertNull(AbsJwt.expiry("not-a-jwt", receivedAt))
    }

    @Test
    fun errorsPagesAndHomeLoadsWorkInCommonMain() = runTest {
        val errors = AbsErrors()
        assertEquals(ApiError.InvalidCredentials, errors.status(401, AbsCall.SignIn))
        assertEquals(ApiError.SessionExpired, errors.status(401, AbsCall.Authenticated))
        assertEquals(ApiError.NotFound, errors.status(403, AbsCall.Authenticated))
        assertEquals(ApiError.TooManyAttempts, errors.status(429, AbsCall.Authenticated))

        val pages = NoAbsPages()
        assertFalse(pages.servesByPages(PagedKind.Pdf))
        assertNull(pages.pageUrl(PagedKind.Pdf, FileId("item"), 0))
        assertEquals(ApiResult.Failure(ApiError.NotFound), pages.pageCount(PagedKind.Pdf, FileId("item")))

        var now = 100L
        val loads = AbsHomeLoads { now }
        val first = loads.refreshFor(HomeRowKind.Continue, HomeRowExtent.Row)
        val joined = loads.refreshFor(HomeRowKind.UpNext, HomeRowExtent.Row)
        val next = loads.refreshFor(HomeRowKind.Continue, HomeRowExtent.Row)
        assertSame(first, joined)
        assertNotSame(first, next)
        assertTrue(monotonicMillis() >= 0L)
    }
}
