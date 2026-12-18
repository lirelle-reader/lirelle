package app.tfdn.lirelle.source.audiobookshelf.library

import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.ids.ReadId

// The ids of what lies inside an item, apart from [AbsIds.kt]'s: a file of the item (an audio file, its ebook)
// carries its item, so that what is reported by file (a sitting, a place) finds it, and a read of the History is
// the item itself.

/**
 * The id of the file [ino] of the item of this UUID, one of its audio files or its ebook: the item and the file,
 * so that what is reported by file finds its item.
 */
internal fun String.asItemFileId(ino: String): FileId = FileId(this + FileSeparator + ino)

/** A file of an item, as its file id names it. */
internal data class AbsItemFile(val itemId: String, val ino: String)

/** The item and the file this id names; null for an id that is not one of Audiobookshelf's files. */
internal fun FileId.absItemFile(): AbsItemFile? {
    val itemId = value.substringBefore(FileSeparator, missingDelimiterValue = "").absUuid() ?: return null
    val ino = value.substringAfter(FileSeparator).takeIf { it.isNotBlank() && '/' !in it } ?: return null
    return AbsItemFile(itemId, ino)
}

/** The id of the History's read of the item of this UUID: Audiobookshelf keeps one record per item. */
internal fun String.asReadId(): ReadId = ReadId(this)

private const val FileSeparator = ":"
