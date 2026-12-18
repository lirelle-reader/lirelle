package app.tfdn.lirelle.core.reader.archive

import okio.Path

/** More entries than any book has: the largest of those surveyed has a few hundred. */
const val MaxArchiveEntries = 50_000

/** The most one entry may hold once inflated. No page, picture or font of a book comes near it. */
const val MaxEntryBytes = 512L * 1024 * 1024

enum class EpubProblem { NotAnArchive, NotAnEpub, Protected }

sealed interface EpubCheckResult {
    data object Ok : EpubCheckResult
    data class Refused(val problem: EpubProblem) : EpubCheckResult
}

/**
 * Whether [file] is an EPUB the reader can open: a zip of no more than [MaxArchiveEntries]
 * entries, with a container naming a package that is in it, and nothing encrypted beyond
 * obfuscated fonts.
 */
expect fun checkEpub(file: Path): EpubCheckResult
