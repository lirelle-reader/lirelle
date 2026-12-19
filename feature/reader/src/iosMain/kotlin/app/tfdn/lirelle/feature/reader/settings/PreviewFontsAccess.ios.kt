package app.tfdn.lirelle.feature.reader.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.font.FontFamily
import app.tfdn.lirelle.core.reader.settings.ReaderFont

@Composable
internal actual fun rememberPreviewFamilies(): Map<ReaderFont, FontFamily> = remember {
    ReaderFont.entries.associateWith { it.platformPreviewFamily }
}
