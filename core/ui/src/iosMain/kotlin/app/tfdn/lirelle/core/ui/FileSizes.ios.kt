package app.tfdn.lirelle.core.ui

import androidx.compose.runtime.Composable
import platform.Foundation.NSByteCountFormatter
import platform.Foundation.NSByteCountFormatterCountStyleDecimal

@Composable
actual fun fileSize(bytes: Long): String = formatFileSize(bytes)

internal fun formatFileSize(bytes: Long): String =
    NSByteCountFormatter.stringFromByteCount(bytes, countStyle = NSByteCountFormatterCountStyleDecimal)
