package app.tfdn.lirelle.source.bookorbit.library

import app.tfdn.lirelle.source.bookorbit.library.dto.AnnotationColorNamesDto
import app.tfdn.lirelle.source.bookorbit.network.bookOrbitUrl
import app.tfdn.lirelle.source.bookorbit.network.optionalParameter
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.contentType

internal class NotebookApi(
    private val client: HttpClient,
    private val serverUrl: String,
) {
    @Suppress("LongParameterList")
    suspend fun overview(
        starred: Boolean? = null,
        colors: String? = null,
        hasNote: Boolean? = null,
        bookId: Long? = null,
        q: String? = null,
    ): HttpResponse = client.get(bookOrbitUrl(serverUrl, "notebook", "overview")) {
        optionalParameter("starred", starred)
        optionalParameter("colors", colors)
        optionalParameter("hasNote", hasNote)
        optionalParameter("bookId", bookId)
        optionalParameter("q", q)
    }

    @Suppress("LongParameterList")
    suspend fun entries(
        kinds: String? = null,
        starred: Boolean? = null,
        colors: String? = null,
        hasNote: Boolean? = null,
        bookId: Long? = null,
        q: String? = null,
        sort: String? = null,
        cursor: String? = null,
        limit: Int? = null,
    ): HttpResponse = client.get(bookOrbitUrl(serverUrl, "notebook", "entries")) {
        optionalParameter("kinds", kinds)
        optionalParameter("starred", starred)
        optionalParameter("colors", colors)
        optionalParameter("hasNote", hasNote)
        optionalParameter("bookId", bookId)
        optionalParameter("q", q)
        optionalParameter("sort", sort)
        optionalParameter("cursor", cursor)
        optionalParameter("limit", limit)
    }

    suspend fun books(
        q: String? = null,
        cursor: String? = null,
        limit: Int? = null,
    ): HttpResponse = client.get(bookOrbitUrl(serverUrl, "notebook", "books")) {
        optionalParameter("q", q)
        optionalParameter("cursor", cursor)
        optionalParameter("limit", limit)
    }

    @Suppress("LongParameterList")
    suspend fun review(
        date: String? = null,
        seed: Int? = null,
        starred: Boolean? = null,
        colors: String? = null,
        hasNote: Boolean? = null,
        bookId: Long? = null,
        q: String? = null,
    ): HttpResponse = client.get(bookOrbitUrl(serverUrl, "notebook", "review")) {
        optionalParameter("date", date)
        optionalParameter("seed", seed)
        optionalParameter("starred", starred)
        optionalParameter("colors", colors)
        optionalParameter("hasNote", hasNote)
        optionalParameter("bookId", bookId)
        optionalParameter("q", q)
    }

    suspend fun onThisDay(date: String, timeZone: String): HttpResponse =
        client.get(bookOrbitUrl(serverUrl, "notebook", "on-this-day")) {
            parameter("date", date)
            parameter("tz", timeZone)
        }

    suspend fun annotationColorNames(): HttpResponse =
        client.get(bookOrbitUrl(serverUrl, "user-preferences", "annotation-colors"))

    suspend fun saveAnnotationColorNames(body: AnnotationColorNamesDto): HttpResponse =
        client.put(bookOrbitUrl(serverUrl, "user-preferences", "annotation-colors")) {
            contentType(ContentType.Application.Json)
            setBody(body)
        }
}
