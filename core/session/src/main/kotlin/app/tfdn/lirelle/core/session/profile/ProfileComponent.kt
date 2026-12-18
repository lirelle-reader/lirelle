package app.tfdn.lirelle.core.session.profile

import android.content.Context
import app.tfdn.lirelle.core.session.ServerKind
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.GraphExtension
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.Qualifier
import kotlinx.coroutines.CoroutineScope

/** Root application scope (one instance per process). */
abstract class AppScope private constructor()

/** Per-profile scope (built when a profile opens, discarded when it closes). */
abstract class ProfileScope private constructor()

/**
 * Sibling scope of [ProfileScope] for ViewModels and their profile bridges, so [ProfileScope] and [AppScope]
 * bindings never accidentally resolve through a [CurrentProfile] bridge.
 */
abstract class ViewModelScope private constructor()

/**
 * Implemented by the Android [android.app.Application] so services, broadcast receivers, and activities can
 * obtain contributed [AppScope] entry interfaces without Hilt.
 */
interface AppGraphProvider {
    val appGraph: Any
}

/** Returns the [AppScope] entry interface [T] contributed to the application graph. */
inline fun <reified T : Any> Context.appEntry(): T =
    (applicationContext as AppGraphProvider).appGraph as T

/** The scope that lives as long as the profile's objects, and is cancelled when they are thrown away. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ProfileLife

/**
 * What the source of the kind of server [kind] binds in the profile graph: its implementation of a contract
 * of the core modules, beside the others'. The contract itself, unqualified, is the one of the profile's own kind,
 * chosen on [ProfileSession.kind] when the profile opens; only the chosen source's objects are made.
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class SourceOf(val kind: ServerKind)

/**
 * Everything that belongs to one profile: its network client, repositories, stores, caches, downloads, player.
 * Nothing of it is reachable from [AppScope], so nothing that outlives a profile can hold it.
 */
@GraphExtension(ProfileScope::class)
interface ProfileComponent {

    /** What a profile's objects are built with: its own session, its own folders, and the scope they live in. */
    @ContributesTo(AppScope::class)
    @GraphExtension.Factory
    interface Factory {
        fun create(
            @Provides session: ProfileSession,
            @Provides folders: ProfileFolders,
            @Provides @ProfileLife scope: CoroutineScope,
        ): ProfileComponent
    }
}
