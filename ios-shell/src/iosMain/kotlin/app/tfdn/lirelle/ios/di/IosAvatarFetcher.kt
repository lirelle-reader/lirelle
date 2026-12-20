package app.tfdn.lirelle.ios.di

import app.tfdn.lirelle.core.library.net.ProfileNetwork
import app.tfdn.lirelle.core.network.IosSessionAuthorizer
import app.tfdn.lirelle.core.network.UserAgent
import app.tfdn.lirelle.core.network.newIosAuthenticatedKtorClient
import app.tfdn.lirelle.core.session.Session
import app.tfdn.lirelle.core.session.profile.ProfileAvatars
import app.tfdn.lirelle.core.session.profile.ProfileCloser
import app.tfdn.lirelle.core.session.profile.ProfileScope
import app.tfdn.lirelle.core.session.profile.ProfileSession
import app.tfdn.lirelle.core.session.profile.ProfileStarter
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.IntoSet
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.Url
import io.ktor.http.contentLength
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.utils.io.readBuffer
import kotlinx.io.readByteArray
import kotlin.concurrent.Volatile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import okio.IOException

private const val MaxPictureBytes = 2L * 1024 * 1024

/**
 * Fetches and caches the open profile's account avatar on iOS into [ProfileAvatars], mirroring
 * Android's `AvatarFetcher` with same-origin enforcement, `followRedirects = false`, and a 2 MB size cap.
 */
@Inject
@SingleIn(ProfileScope::class)
class IosAvatarFetcher(
    private val session: ProfileSession,
    private val network: ProfileNetwork,
    agent: UserAgent,
    authorizer: IosSessionAuthorizer,
    private val avatars: ProfileAvatars,
) {
    private val client = newIosAuthenticatedKtorClient(
        agent = agent,
        authorizer = authorizer,
        json = null,
        followRedirects = false,
    )

    @Volatile
    private var refused: String? = null

    fun start(scope: CoroutineScope) {
        scope.launch {
            session.session.combine(network.online, ::Pair).collectLatest { (now, online) ->
                follow(now, online)
            }
        }
    }

    fun close() {
        client.close()
    }

    private suspend fun follow(session: Session, online: Boolean) {
        val id = this.session.profileId
        val wanted = session.user.avatarUrl
        if (wanted != refused) refused = null
        try {
            when {
                wanted == null -> avatars.delete(id)
                wanted == refused || wanted == avatars.keptFor(id) || !online -> Unit
                else -> fetchAndStore(id, session.serverUrl, wanted)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            // Leave existing picture or initial in place until the next session/network change.
        }
    }

    private suspend fun fetchAndStore(profileId: String, serverUrl: String, avatarUrl: String) {
        val target = resolveSameOriginAvatarUrl(serverUrl, avatarUrl)
        if (target == null) {
            refused = avatarUrl
            return
        }
        if (!network.isOnline || session.signInNeeded.value || !session.open) return

        runCatching {
            client.prepareGet(target) {
                header(HttpHeaders.Accept, "image/*")
            }.execute { response ->
                if (!response.status.isSuccess()) return@execute
                val contentType = runCatching { response.contentType() }.getOrNull()
                val announcedLength = response.contentLength()
                val validHeader = contentType?.match(ContentType.Image.Any) == true &&
                    (announcedLength == null || announcedLength <= MaxPictureBytes)
                val bytes = if (validHeader) {
                    response.bodyAsChannel().readBuffer(MaxPictureBytes + 1).readByteArray()
                } else {
                    null
                }
                if (bytes != null && bytes.size in 1..MaxPictureBytes) {
                    avatars.keep(profileId, avatarUrl, bytes)
                } else {
                    refused = avatarUrl
                }
            }
        }.onFailure { if (it is CancellationException) throw it }
    }
}

internal fun resolveSameOriginAvatarUrl(serverUrl: String, avatarUrl: String): String? {
    val home = runCatching { Url(serverUrl) }.getOrNull() ?: return null
    val resolved = runCatching {
        when {
            avatarUrl.startsWith("http://", ignoreCase = true) ||
                avatarUrl.startsWith("https://", ignoreCase = true) -> Url(avatarUrl)
            avatarUrl.startsWith("/") && !avatarUrl.startsWith("//") &&
                '\\' !in avatarUrl && !avatarUrl.split('/', '?').any { it == ".." } ->
                Url(serverUrl.trimEnd('/') + avatarUrl)
            else -> null
        }
    }.getOrNull()
    val sameOrigin = resolved != null &&
        resolved.protocol == home.protocol &&
        resolved.host == home.host &&
        resolved.port == home.port
    return if (sameOrigin) resolved.toString() else null
}

@BindingContainer
@ContributesTo(ProfileScope::class)
object IosProfileStartersModule {
    @Provides
    @IntoSet
    fun avatarStarter(fetcher: IosAvatarFetcher): ProfileStarter = ProfileStarter { fetcher.start(it) }

    @Provides
    @IntoSet
    fun avatarCloser(fetcher: IosAvatarFetcher): ProfileCloser = ProfileCloser { fetcher.close() }
}
