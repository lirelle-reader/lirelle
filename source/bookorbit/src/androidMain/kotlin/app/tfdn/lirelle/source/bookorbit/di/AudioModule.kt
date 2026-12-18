package app.tfdn.lirelle.source.bookorbit.di

import app.tfdn.lirelle.core.library.AudioRepository
import app.tfdn.lirelle.core.network.di.AuthenticatedClient
import app.tfdn.lirelle.core.session.ServerKind
import app.tfdn.lirelle.core.session.profile.ProfileScope
import app.tfdn.lirelle.core.session.profile.ProfileSession
import app.tfdn.lirelle.core.session.profile.SourceOf
import app.tfdn.lirelle.source.bookorbit.library.AudioApi
import app.tfdn.lirelle.source.bookorbit.library.DefaultAudioRepository
import app.tfdn.lirelle.source.bookorbit.network.ApiProvider
import app.tfdn.lirelle.source.bookorbit.network.ErrorMapper
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient

/** What the open profile's server says of the books that are listened to. */
@BindingContainer
@ContributesTo(ProfileScope::class)
object AudioModule {

    @Provides
    @SingleIn(ProfileScope::class)
    @SourceOf(ServerKind.BookOrbit)
    fun audioRepository(
        @AuthenticatedClient client: OkHttpClient,
        @SourceOf(ServerKind.BookOrbit) json: Json,
        session: ProfileSession,
    ): AudioRepository = DefaultAudioRepository(
        api = ApiProvider(client, json, create = ::AudioApi),
        errors = ErrorMapper(json),
        serverUrl = { session.session.value.serverUrl },
        json = json,
    )
}
