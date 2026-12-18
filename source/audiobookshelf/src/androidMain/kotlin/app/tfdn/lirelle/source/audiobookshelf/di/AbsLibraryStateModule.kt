package app.tfdn.lirelle.source.audiobookshelf.di

import android.os.Build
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

/** What the device's id begins with, as Komga's: the rest is the profile's id, drawn at random when it was made. */
private const val DevicePrefix = "lirelle-"

/**
 * What the open Audiobookshelf profile holds of its server for as long as it is open, one of each for the profile:
 * its way to the server, the account's progress, the libraries and whole lists it keeps, the audiobooks' manifests,
 * the bookmarks it created, what it knows of its ebooks' places and the device its sittings are heard on. Every list
 * and page of the profile reads them through these, so that a screen's load asks the server once for each.
 */
@BindingContainer
@ContributesTo(ProfileScope::class)
object AbsLibraryStateModule {

    /** The way to the profile's server, with its token, at the address its session holds when a call is made. */
    @Provides
    @SingleIn(ProfileScope::class)
    fun server(session: ProfileSession, apis: AbsLibraryClient): AbsProfileServer =
        AbsProfileServer(session, apis, AbsErrors())

    /** The account's progress, read again when what was read is older than a few seconds. */
    @Provides
    @SingleIn(ProfileScope::class)
    fun progress(server: AbsProfileServer): AbsProgress =
        AbsProgress(read = { server.remote().api.me().mediaProgress }, now = Clock.System::now)

    /** The libraries and the whole lists the profile keeps of its server, the libraries for a minute. */
    @Provides
    @SingleIn(ProfileScope::class)
    fun wholeLibrary(): AbsWholeLibrary = AbsWholeLibrary(now = Clock.System::now)

    /**
     * What the profile knows of its ebooks' places, in a file of its own folder, so that it outlives the process:
     * let go of when the profile closes.
     */
    @Provides
    @SingleIn(ProfileScope::class)
    fun ebookSights(folders: ProfileFolders, @ProfileLife life: CoroutineScope): AbsEbookSightStore =
        DataStoreAbsEbookSights(folders.newDataStore(AbsEbookSightsFile, life))

    /** The audiobooks' manifests the profile has met, kept so that a book is read once for its page and its player. */
    @Provides
    @SingleIn(ProfileScope::class)
    fun manifests(): AbsManifests = AbsManifests()

    /**
     * The device the profile's sittings are told to have been heard on. Its id is the profile's, drawn at random by
     * Lirelle, as Komga's device id: never the Android ID, which would name the phone to every server.
     */
    @Provides
    @SingleIn(ProfileScope::class)
    fun device(session: ProfileSession, @AppVersion version: String): AbsDevice = AbsDevice(
        deviceId = DevicePrefix + session.profileId,
        clientVersion = version,
        manufacturer = Build.MANUFACTURER,
        model = Build.MODEL,
        sdkVersion = Build.VERSION.SDK_INT,
    )
}
