package app.tfdn.lirelle.source.bookorbit.di

import app.tfdn.lirelle.core.library.AudioBookmarkRepository
import app.tfdn.lirelle.core.network.di.AuthenticatedClient
import app.tfdn.lirelle.core.session.ServerKind
import app.tfdn.lirelle.core.session.profile.ProfileScope
import app.tfdn.lirelle.core.session.profile.ProfileSession
import app.tfdn.lirelle.core.session.profile.SourceOf
import app.tfdn.lirelle.source.bookorbit.library.AudioBookmarkApi
import app.tfdn.lirelle.source.bookorbit.library.DefaultAudioBookmarkRepository
import app.tfdn.lirelle.source.bookorbit.network.ApiProvider
import app.tfdn.lirelle.source.bookorbit.network.ErrorMapper
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient

/** The audio bookmarks as the open profile's server keeps them. */
@BindingContainer
@ContributesTo(ProfileScope::class)
object AudioBookmarkModule {

    @Provides
    @SingleIn(ProfileScope::class)
    @SourceOf(ServerKind.BookOrbit)
    fun audioBookmarkRepository(
        @AuthenticatedClient client: OkHttpClient,
        @SourceOf(ServerKind.BookOrbit) json: Json,
        session: ProfileSession,
    ): AudioBookmarkRepository = DefaultAudioBookmarkRepository(
        api = ApiProvider(client, json, create = ::AudioBookmarkApi),
        errors = ErrorMapper(json),
        serverUrl = { session.session.value.serverUrl },
    )
}
