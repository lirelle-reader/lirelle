package app.tfdn.lirelle.core.ui

import androidx.compose.runtime.Composable

/**
 * [bytes] as the platform writes a file size, in the language of the app: "412 MB", "1.08 GB", "1,08 Go". From
 * a gigabyte the platform's longer form is used, with its two decimals: a tenth of a gigabyte is too coarse for
 * the size of a book.
 */
@Composable
expect fun fileSize(bytes: Long): String
