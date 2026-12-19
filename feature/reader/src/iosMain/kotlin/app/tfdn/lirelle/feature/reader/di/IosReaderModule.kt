package app.tfdn.lirelle.feature.reader.di

import app.tfdn.lirelle.core.session.profile.AppScope
import app.tfdn.lirelle.feature.reader.CheckedEpubOpener
import app.tfdn.lirelle.feature.reader.EpubOpener
import app.tfdn.lirelle.feature.reader.WebViewVersion
import app.tfdn.lirelle.feature.reader.text.IosTextActions
import app.tfdn.lirelle.feature.reader.text.TextActions
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO

/** iOS device bindings for the reader. */
@BindingContainer
@ContributesTo(AppScope::class)
object IosReaderModule {

    @Provides
    fun webViewVersion(): WebViewVersion = WebViewVersion { null }

    @Provides
    fun epubOpener(): EpubOpener = CheckedEpubOpener(Dispatchers.IO)

    @Provides
    fun textActions(): TextActions = IosTextActions()
}
