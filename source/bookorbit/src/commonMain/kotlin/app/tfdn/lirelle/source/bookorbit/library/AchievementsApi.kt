package app.tfdn.lirelle.source.bookorbit.library

import app.tfdn.lirelle.source.bookorbit.library.dto.AchievementCatalogueDto
import app.tfdn.lirelle.source.bookorbit.library.dto.AchievementHintsResponseDto
import app.tfdn.lirelle.source.bookorbit.network.bodyOrThrow
import app.tfdn.lirelle.source.bookorbit.network.bookOrbitUrl
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpHeaders

internal class AchievementsApi(
    private val client: HttpClient,
    private val serverUrl: String,
) {
    suspend fun catalogue(acceptLanguage: String): AchievementCatalogueDto =
        client.get(bookOrbitUrl(serverUrl, "achievements")) {
            header(HttpHeaders.AcceptLanguage, acceptLanguage)
        }.bodyOrThrow()

    suspend fun hints(): AchievementHintsResponseDto =
        client.get(bookOrbitUrl(serverUrl, "achievements", "hints")).bodyOrThrow()

    suspend fun claimCelebration(acceptLanguage: String): HttpResponse =
        client.post(bookOrbitUrl(serverUrl, "achievements", "celebrations", "claim")) {
            header(HttpHeaders.AcceptLanguage, acceptLanguage)
        }

    suspend fun acknowledgeCelebration(claimId: String): HttpResponse =
        client.post(bookOrbitUrl(serverUrl, "achievements", "celebrations", claimId, "acknowledge"))
}
