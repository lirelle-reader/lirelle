package app.tfdn.lirelle.core.audio.di

import app.tfdn.lirelle.core.audio.ListeningFiles
import app.tfdn.lirelle.core.audio.narration.FileReadAlongMapStore
import app.tfdn.lirelle.core.audio.narration.ReadAlongMapStore
import app.tfdn.lirelle.core.library.ReadAlongRepository
import app.tfdn.lirelle.core.session.profile.ProfileCloser
import app.tfdn.lirelle.core.session.profile.ProfileFolders
import app.tfdn.lirelle.core.session.profile.ProfileScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.IntoSet
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import okio.FileSystem

/** The read-along maps of one profile. */
@BindingContainer
@ContributesTo(ProfileScope::class)
object NarrationModule {

    /**
     * In what the profile keeps, not its cache area: the system does not remove a map while its book is listened
     * to. A map says which books were listened to, and holds their text: it goes with the profile's folder.
     */
    @Provides
    @SingleIn(ProfileScope::class)
    fun fileReadAlongMapStore(
        folders: ProfileFolders,
        repository: ReadAlongRepository,
        fileSystem: FileSystem,
    ): FileReadAlongMapStore =
        FileReadAlongMapStore(folders.files / ListeningFiles.ReadAlong, repository, fileSystem = fileSystem)

    @Provides
    fun readAlongMapStore(store: FileReadAlongMapStore): ReadAlongMapStore = store

    /**
     * A map still being fetched when the profile closes is not kept: written later, it would make again the
     * folder of a profile that is being deleted.
     */
    @Provides
    @IntoSet
    fun keepNoMapAfterClose(store: FileReadAlongMapStore): ProfileCloser = ProfileCloser { store.close() }
}
