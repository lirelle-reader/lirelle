package app.tfdn.lirelle.core.network.di

import app.tfdn.lirelle.core.network.DeviceLabelProvider
import app.tfdn.lirelle.core.network.IosDeviceLabelProvider
import app.tfdn.lirelle.core.network.UserAgent
import app.tfdn.lirelle.core.network.formatPlatformUserAgent
import app.tfdn.lirelle.core.network.newIosKtorClient
import app.tfdn.lirelle.core.session.profile.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import io.ktor.client.HttpClient
import platform.UIKit.UIDevice

/** iOS app-scoped network bindings backed by Ktor's Darwin engine. */
@BindingContainer
@ContributesTo(AppScope::class)
object NetworkModule {

    @Provides
    @SingleIn(AppScope::class)
    fun userAgent(@AppVersion version: String): UserAgent {
        val device = UIDevice.currentDevice
        return formatPlatformUserAgent(
            version = version,
            platformName = device.systemName,
            platformRelease = device.systemVersion,
            model = device.model,
        )
    }

    @Provides
    @SingleIn(AppScope::class)
    @PublicKtorClient
    fun publicKtorClient(agent: UserAgent): HttpClient = newIosKtorClient(agent)

    @Provides
    @SingleIn(AppScope::class)
    fun deviceLabelProvider(): DeviceLabelProvider = IosDeviceLabelProvider()
}
