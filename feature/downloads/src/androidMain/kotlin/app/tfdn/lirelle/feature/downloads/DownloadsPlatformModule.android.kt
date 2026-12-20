package app.tfdn.lirelle.feature.downloads

import android.content.Context
import app.tfdn.lirelle.core.session.profile.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides

/** Android-specific storage capacity binding for the Downloads screen. */
@BindingContainer
@ContributesTo(AppScope::class)
object DownloadsPlatformModule {

    @Provides
    fun deviceTotalStorage(context: Context): DeviceTotalStorage = DeviceTotalStorage { context.filesDir.totalSpace }
}
