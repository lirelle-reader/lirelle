package app.tfdn.lirelle.source.audiobookshelf.di

import app.tfdn.lirelle.core.network.di.AppVersion
import app.tfdn.lirelle.core.session.profile.ProfileFolders
import app.tfdn.lirelle.core.session.profile.ProfileLife
import app.tfdn.lirelle.core.session.profile.ProfileScope
import app.tfdn.lirelle.core.session.profile.ProfileSession
import app.tfdn.lirelle.source.audiobookshelf.library.AbsLibraryClient
import app.tfdn.lirelle.source.audiobookshelf.library.AbsProfileServer
import app.tfdn.lirelle.source.audiobookshelf.library.AbsProgress
import app.tfdn.lirelle.source.audiobookshelf.library.AbsWholeLibrary
import app.tfdn.lirelle.source.audiobookshelf.listening.AbsDevice
import app.tfdn.lirelle.source.audiobookshelf.listening.AbsManifests
import app.tfdn.lirelle.source.audiobookshelf.network.AbsErrors
import app.tfdn.lirelle.source.audiobookshelf.reading.AbsEbookSightStore
import app.tfdn.lirelle.source.audiobookshelf.reading.AbsEbookSightsFile
import app.tfdn.lirelle.source.audiobookshelf.reading.DataStoreAbsEbookSights
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import kotlin.time.Clock
import kotlinx.coroutines.CoroutineScope
import platform.UIKit.UIDevice

private const val DevicePrefix = "lirelle-"
private const val AppleManufacturer = "Apple"

/** iOS profile-scoped Audiobookshelf state bindings (server, progress, caches, ebook sights, manifests, device). */
@BindingContainer
@ContributesTo(ProfileScope::class)
object AbsLibraryStateModule {

    @Provides
    @SingleIn(ProfileScope::class)
    fun server(session: ProfileSession, apis: AbsLibraryClient): AbsProfileServer =
        AbsProfileServer(session, apis, AbsErrors())

    @Provides
    @SingleIn(ProfileScope::class)
    fun progress(server: AbsProfileServer): AbsProgress =
        AbsProgress(read = { server.remote().api.me().mediaProgress }, now = Clock.System::now)

    @Provides
    @SingleIn(ProfileScope::class)
    fun wholeLibrary(): AbsWholeLibrary = AbsWholeLibrary(now = Clock.System::now)

    @Provides
    @SingleIn(ProfileScope::class)
    fun ebookSights(folders: ProfileFolders, @ProfileLife life: CoroutineScope): AbsEbookSightStore =
        DataStoreAbsEbookSights(folders.newDataStore(AbsEbookSightsFile, life))

    @Provides
    @SingleIn(ProfileScope::class)
    fun manifests(): AbsManifests = AbsManifests()

    @Provides
    @SingleIn(ProfileScope::class)
    fun device(session: ProfileSession, @AppVersion version: String): AbsDevice {
        val current = UIDevice.currentDevice
        return AbsDevice(
            deviceId = DevicePrefix + session.profileId,
            clientVersion = version,
            manufacturer = AppleManufacturer,
            model = current.model,
            sdkVersion = current.systemVersion.substringBefore('.').toIntOrNull() ?: 0,
        )
    }
}
