package app.tfdn.lirelle.core.network.di

import android.content.Context
import android.os.Build
import app.tfdn.lirelle.core.network.AndroidDeviceLabelProvider
import app.tfdn.lirelle.core.network.DeviceLabelProvider
import app.tfdn.lirelle.core.network.UserAgent
import app.tfdn.lirelle.core.network.formatUserAgent
import app.tfdn.lirelle.core.network.newKtorClient
import app.tfdn.lirelle.core.network.newPublicClient
import app.tfdn.lirelle.core.session.profile.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import io.ktor.client.HttpClient
import okhttp3.OkHttpClient

/**
 * What reaches a server before anyone is signed in: there is no profile yet.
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
