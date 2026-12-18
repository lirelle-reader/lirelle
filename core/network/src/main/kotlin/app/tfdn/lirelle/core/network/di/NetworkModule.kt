package app.tfdn.lirelle.core.network.di

import android.content.Context
import android.os.Build
import app.tfdn.lirelle.core.network.AndroidDeviceLabelProvider
import app.tfdn.lirelle.core.network.DeviceLabelProvider
import app.tfdn.lirelle.core.network.UserAgent
import app.tfdn.lirelle.core.network.formatUserAgent
import app.tfdn.lirelle.core.network.newKtorClient
import app.tfdn.lirelle.core.network.newPublicClient
import app.tfdn.lirelle.core.session.ServerKind
import app.tfdn.lirelle.core.session.profile.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.Qualifier
import dev.zacsweers.metro.SingleIn
import io.ktor.client.HttpClient
import okhttp3.OkHttpClient

/**
 * OkHttp client without credentials: sign-in, renewal, and anything public. Every other client is made from it, so
 * that each request names Lirelle ([app.tfdn.lirelle.core.network.UserAgent]).
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class PublicClient

/** Ktor [HttpClient] backed by [PublicClient], sharing its [UserAgent] and connection pool. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class PublicKtorClient

/** The app's version name (`BuildConfig.VERSION_NAME`), which the `app` module binds: the [UserAgent] names it. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class AppVersion

/**
 * OkHttp client that adds the access token of one profile and renews it; book files, audio streams and covers
 * are fetched with clients made from it. A profile binding: nothing that outlives a profile can hold it.
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class AuthenticatedClient

/** Ktor [HttpClient] backed by [AuthenticatedClient], scoped to one profile. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class AuthenticatedKtorClient

/**
 * The interceptor, an [okhttp3.Interceptor], that waits longer for the first bytes of a long transfer than for an
 * ordinary answer: a book's file the server may prepare before it sends anything, an audio file, a read-along
 * map, a download that stalls for a moment. Which requests are long is the profile's source's to say: it binds
 * its own ([LongTransferOf]) in the profile component, and the profile's kind chooses it. Every client that
 * fetches files installs it: the reader's, the read-along's, the audio's and the downloads'.
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class LongTransfer

/**
 * The [LongTransfer] interceptor of the source of the kind of server [kind], beside the others' (a binding takes
 * one qualifier: this one says both). The [LongTransfer] one is that of the profile's own kind, chosen on it.
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class LongTransferOf(val kind: ServerKind)

/**
 * What reaches a server before anyone is signed in: there is no profile yet. The sign-in itself
 * ([app.tfdn.lirelle.core.network.AuthRepository]) is the app's dispatcher, over what each source provides for
 * its kind: its [app.tfdn.lirelle.core.network.ServerProbe] and its [app.tfdn.lirelle.core.network.SourceSignIn].
 */
@BindingContainer
@ContributesTo(AppScope::class)
object NetworkModule {

    @Provides
    @SingleIn(AppScope::class)
    fun userAgent(@AppVersion version: String): UserAgent =
        formatUserAgent(version = version, androidRelease = Build.VERSION.RELEASE, model = Build.MODEL)

    @Provides
    @SingleIn(AppScope::class)
    @PublicClient
    fun publicClient(agent: UserAgent): OkHttpClient = newPublicClient(agent)

    @Provides
    @SingleIn(AppScope::class)
    @PublicKtorClient
    fun publicKtorClient(@PublicClient client: OkHttpClient): HttpClient = newKtorClient(client)

    @Provides
    @SingleIn(AppScope::class)
    fun deviceLabelProvider(context: Context): DeviceLabelProvider =
        AndroidDeviceLabelProvider(context)
}
