package app.tfdn.lirelle.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration

@Composable
internal actual fun currentLocaleTag(): String = LocalConfiguration.current.locales[0].toLanguageTag()
