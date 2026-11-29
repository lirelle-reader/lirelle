package app.tfdn.lirelle.source.audiobookshelf.library

import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.ids.ReadId

// The ids of what lies inside an item, apart from [AbsIds.kt]'s: an audio file carries its item so that what is
// reported by file finds it, and a read of the History is the item itself.

/**
 * The id of the audio file [ino] of the item of this UUID: the item and the file, so that a sitting reported by file
 * finds its item.
 */
internal fun String.asAudioFileId(ino: String): FileId = FileId(this + AudioFileSeparator + ino)

/** An audio file of an item, as its file id names it. */
internal data class AbsAudioFile(val itemId: String, val ino: String)

/** The item and the file this id names; null for an id that is not one of Audiobookshelf's audio files. */
internal fun FileId.absAudioFile(): AbsAudioFile? {
    val itemId = value.substringBefore(AudioFileSeparator, missingDelimiterValue = "").absUuid() ?: return null
    val ino = value.substringAfter(AudioFileSeparator).takeIf { it.isNotBlank() && '/' !in it } ?: return null
    return AbsAudioFile(itemId, ino)
}

/** The id of the History's read of the item of this UUID: Audiobookshelf keeps one record per item. */
internal fun String.asReadId(): ReadId = ReadId(this)

private const val AudioFileSeparator = ":"
