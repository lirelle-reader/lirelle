package app.tfdn.lirelle.source.audiobookshelf.reading

import app.tfdn.lirelle.source.audiobookshelf.library.dto.AbsMediaProgressDto
import java.util.concurrent.ConcurrentHashMap

/**
 * The ebook versions this profile last saw of each item, read with its place or written. The reader's contract
 * gives a place no version to be written over: the source keeps the one the reader's place was made on, so that a
 * place sent late is set aside when the ebook's place moved elsewhere since, and not when only the audio moved.
 * Kept for as long as the profile is open; safe from any thread.
 */
internal class AbsEbookVersions {
    private val byItem = ConcurrentHashMap<String, String>()

    /** The record of [itemId] was read: its ebook version, or that there is no record, is the one known. */
    fun saw(itemId: String, record: AbsMediaProgressDto?) {
        byItem[itemId] = record.versionText
    }

    /** This profile wrote the ebook's place of [itemId]: [version] is the one the record holds now. */
    fun wrote(itemId: String, version: String) {
        byItem[itemId] = version
    }

    /**
     * Whether the ebook's place in [record] moved since this profile last saw or wrote the one of [itemId]; null when
     * it did neither since it was opened.
     */
    fun movedIn(itemId: String, record: AbsMediaProgressDto?): Boolean? =
        byItem[itemId]?.let { it != record.versionText }

    /**
     * The ebook version of [this] record: no record and a record without an ebook place (one a listening made) are
     * the same, no place at all.
     */
    private val AbsMediaProgressDto?.versionText: String
        get() = this?.takeIf { it.hasEbookPlace }?.ebookVersion ?: NoPlace

    private companion object {
        /** The version of no ebook place: an ebook version of a place is never empty. */
        const val NoPlace = ""
    }
}
