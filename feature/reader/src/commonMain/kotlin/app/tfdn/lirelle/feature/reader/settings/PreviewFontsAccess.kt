package app.tfdn.lirelle.feature.reader.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontFamily
import app.tfdn.lirelle.core.reader.settings.ReaderFont

@Composable
internal expect fun rememberPreviewFamilies(): Map<ReaderFont, FontFamily>

internal val ReaderFont.platformPreviewFamily: FontFamily
    get() = when (this) {
        ReaderFont.Book, ReaderFont.Serif -> FontFamily.Serif
        ReaderFont.Sans, ReaderFont.Dyslexic -> FontFamily.SansSerif
    }
