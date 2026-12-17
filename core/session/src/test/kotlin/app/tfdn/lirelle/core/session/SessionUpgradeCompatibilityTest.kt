package app.tfdn.lirelle.core.session

import com.google.common.truth.Truth.assertThat
import kotlin.io.encoding.Base64
import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.serialization.json.Json
import org.junit.Test

/**
 * Golden-fixture non-regression tests ensuring Phase 1A's migration from `java.time.Instant`,
 * `java.util.UUID`, and `java.util.Base64` to Kotlin stdlib preserves 100% on-disk compatibility
 * with existing Android installations.
 */
class SessionUpgradeCompatibilityTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `stored tokens written by pre-migration java time Instant read and write identically`() {
        val preMigrationPayloads = listOf(
            "2026-12-17T17:01:01Z",
            "2026-12-17T17:01:01.123Z",
            "2026-12-17T17:01:01.123456789Z",
            "9999-12-31T23:59:59Z",
        )
        for (rawTimestamp in preMigrationPayloads) {
            val payload = """
                {
                  "accessToken": "tok-access",
                  "accessTokenExpiresAt": "$rawTimestamp",
                  "refreshToken": "tok-refresh",
                  "refreshTokenExpiresAt": "$rawTimestamp"
                }
            """.trimIndent()

            val tokens = json.decodeFromString<StoredTokens>(payload).toTokens()
            val roundTripped = tokens.toStored()

            assertThat(roundTripped.accessTokenExpiresAt).isEqualTo(rawTimestamp)
            assertThat(roundTripped.refreshTokenExpiresAt).isEqualTo(rawTimestamp)
            assertThat(tokens.accessTokenExpiresAt).isEqualTo(Instant.parse(rawTimestamp))
        }
    }

    @Test
    fun `kotlin Base64 matches pre-migration java Base64 byte-for-byte`() {
        val sample = byteArrayOf(0, 1, 2, -1, -2, 42, 99, 127, -128, 13, 37)
        val javaStd = java.util.Base64.getEncoder().encodeToString(sample)
        val javaUrlNoPad = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(sample)

        assertThat(Base64.Default.encode(sample)).isEqualTo(javaStd)
        assertThat(Base64.Default.decode(javaStd)).isEqualTo(sample)
        assertThat(Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT).encode(sample))
            .isEqualTo(javaUrlNoPad)
        assertThat(Base64.UrlSafe.withPadding(Base64.PaddingOption.PRESENT_OPTIONAL).decode(javaUrlNoPad))
            .isEqualTo(sample)
    }

    @Test
    fun `kotlin Uuid format matches RFC 4122 lowercase expected by servers and stores`() {
        val id = Uuid.random().toString()
        val parsedByJava = java.util.UUID.fromString(id)
        assertThat(parsedByJava.toString()).isEqualTo(id)
    }
}
