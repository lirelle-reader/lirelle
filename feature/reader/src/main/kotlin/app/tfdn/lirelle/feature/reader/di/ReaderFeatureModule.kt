package app.tfdn.lirelle.feature.reader.di

import android.content.Context
import app.tfdn.lirelle.core.session.profile.AppScope
import app.tfdn.lirelle.feature.reader.CheckedEpubOpener
import app.tfdn.lirelle.feature.reader.EpubOpener
import app.tfdn.lirelle.feature.reader.WebViewVersion
import app.tfdn.lirelle.feature.reader.text.DeviceTextActions
import app.tfdn.lirelle.feature.reader.text.TextActions
import app.tfdn.lirelle.feature.reader.web.systemWebViewMajorVersion
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import kotlinx.coroutines.Dispatchers

/** What the reader takes from the device, whoever is signed in. */
@BindingContainer
@ContributesTo(AppScope::class)
object ReaderFeatureModule {

    @Provides
    fun webViewVersion(context: Context): WebViewVersion =
        WebViewVersion { systemWebViewMajorVersion(context) }

    /** Reading and checking a file is done off the main thread. */
    @Provides
    fun epubOpener(): EpubOpener = CheckedEpubOpener(Dispatchers.IO)

    @Provides
    fun textActions(context: Context): TextActions = DeviceTextActions(context)
}
