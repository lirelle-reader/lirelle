package app.tfdn.lirelle.source.kavita.di

import android.content.Context
import app.tfdn.lirelle.core.session.profile.ProfileScope
import app.tfdn.lirelle.source.kavita.library.KavitaTitles
import app.tfdn.lirelle.source.kavita.library.ResourceKavitaTitles
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides

/** Android string-backed fallback titles for books Kavita knows no title of. */
@BindingContainer
@ContributesTo(ProfileScope::class)
object KavitaTitlesModule {

    /** The titles of the books Kavita knows no title of, in the language the app is shown in. */
    @Provides
    fun titles(context: Context): KavitaTitles = ResourceKavitaTitles(context)
}
