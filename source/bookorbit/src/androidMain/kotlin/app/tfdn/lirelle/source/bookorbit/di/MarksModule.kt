package app.tfdn.lirelle.source.bookorbit.di

import app.tfdn.lirelle.core.library.MarksRepository
import app.tfdn.lirelle.core.network.di.AuthenticatedClient
import app.tfdn.lirelle.core.session.ServerKind
import app.tfdn.lirelle.core.session.profile.ProfileScope
import app.tfdn.lirelle.core.session.profile.ProfileSession
import app.tfdn.lirelle.core.session.profile.SourceOf
import app.tfdn.lirelle.source.bookorbit.library.DefaultMarksRepository
import app.tfdn.lirelle.source.bookorbit.library.MarksApi
import app.tfdn.lirelle.source.bookorbit.network.ApiProvider
import app.tfdn.lirelle.source.bookorbit.network.ErrorMapper
import app.tfdn.lirelle.source.bookorbit.network.ServerFeatures
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient

/** The highlights, notes and bookmarks as the open profile's server keeps them. */
@BindingContainer
@ContributesTo(ProfileScope::class)
object MarksModule {

    @Provides
    @SingleIn(ProfileScope::class)
    @SourceOf(ServerKind.BookOrbit)
    fun marksRepository(
        @AuthenticatedClient client: OkHttpClient,
        @SourceOf(ServerKind.BookOrbit) json: Json,
        features: ServerFeatures,
        session: ProfileSession,
    ): MarksRepository = DefaultMarksRepository(
        api = ApiProvider(client, json, create = ::MarksApi),
        errors = ErrorMapper(json),
        serverUrl = { session.session.value.serverUrl },
        features = features,
    )
}
