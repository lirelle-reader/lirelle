package app.tfdn.lirelle.core.ui

import androidx.annotation.StringRes
import app.tfdn.lirelle.core.library.model.MediaProfile
import app.tfdn.lirelle.core.library.model.PagedKind

/** The words for a media profile; null for text-only books, which carry no badge. */
@StringRes
fun MediaProfile.descriptionRes(): Int? = when (this) {
    MediaProfile.TextOnly -> null
    MediaProfile.AudioOnly -> R.string.media_audio_only
    MediaProfile.TextAndAudio -> R.string.media_text_and_audio
    MediaProfile.ReadAlong -> R.string.media_read_along
}

/** The words for what the pages of a book read by pages are: "Comic", "PDF", "DjVu". */
@StringRes
fun PagedKind.labelRes(): Int = when (this) {
    PagedKind.Comic -> R.string.media_comic
    PagedKind.Pdf -> R.string.media_pdf
    PagedKind.Djvu -> R.string.media_djvu
}
