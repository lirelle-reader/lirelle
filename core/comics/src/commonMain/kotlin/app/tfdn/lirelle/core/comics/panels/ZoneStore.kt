package app.tfdn.lirelle.core.comics.panels

import app.tfdn.lirelle.core.comics.ComicKey
import app.tfdn.lirelle.core.comics.deleteQuietly
import app.tfdn.lirelle.core.comics.isRegularFile
import app.tfdn.lirelle.core.comics.settings.Direction
import app.tfdn.lirelle.core.ids.fileName
import app.tfdn.lirelle.core.ids.fileNameOf
import app.tfdn.lirelle.core.ids.platform.PlatformConcurrentMap
import app.tfdn.lirelle.core.ids.platform.PlatformLock
import app.tfdn.lirelle.core.ids.platform.sha256Hex
import app.tfdn.lirelle.core.ids.platform.withLock
import app.tfdn.lirelle.core.session.PlatformFileSystem
import kotlin.time.Clock
import kotlin.uuid.Uuid
import okio.FileSystem
import okio.IOException
import okio.Path

private const val Albums = 300
private const val PartPrefix = "zones"
private const val PartSuffix = ".part"

/** How old, in milliseconds, a file being written is when it is taken for what a crash left behind. */
private const val OrphanMillis = 60_000L

/** The longest name an album's file is given; beyond, the version of its content is written as its hash. */
private const val LongestName = 200

/**
 * What stands for the version of the content in a file's name when it is not written as [fileNameOf] makes it.
 * That one follows its `~` by two upper-case hex digits, and never gives an empty name: none of these can be the
 * name of a version.
 */
private const val NoVersion = "~none"
private const val EmptyVersion = "~empty"
private const val HashedVersion = "~sha"
private const val HashLength = 32

/** Between the parts of a file's name: [fileNameOf] never writes a dot, so no part runs into the next. */
private const val Separator = "."
private const val FilledMark = "P"
private const val SparseMark = "W"

/** A page's line: its number, the length of its picture, its zones. */
private const val LineParts = 3

/** A zone: its four sides and its kind. */
private const val ZoneParts = 5

/** What is kept of a page: its zones, and the length of the picture they were found on. */
internal data class KeptZones(val pictureBytes: Long, val zones: List<Zone>)

/**
 * The zones found, kept in [directory], a folder of the profile's cache: a file per album file, version of its
 * content, reading direction and version of the cut, under a name no other of these shares. The system may empty
 * it, and it goes with the profile: zones are found again. The [limit] albums last written stay. Once the profile
 * closed ([close]) nothing more is kept there. Not for the main thread.
 *
 * Whatever the number of stores on one folder, one of them at a time reads or writes there: a page kept by one is
 * not lost by another keeping a page of the same album at the same moment.
 *
 * @param cutVersion the version of the cut whose zones these are.
 * @param now the time, in milliseconds, an album's file is said written at.
 */
class ZoneStore internal constructor(
    private val directory: Path,
    private val cutVersion: Int = CutVersion,
    private val limit: Int = Albums,
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    private val fileSystem: FileSystem = PlatformFileSystem,
) {
    private var closed = false

    /** What all the stores on this folder share; found when first needed, as it asks the file system. */
    private val folderState: FolderState by lazy {
        states.computeIfAbsent(canonical(fileSystem, directory)) { FolderState() }
    }

    private val turn: PlatformLock get() = folderState.turn

    /** Last written timestamp by album file name in this process; read and changed under [turn] only. */
    private val lastWritten: MutableMap<String, Long> get() = folderState.lastWritten

    /**
     * What is kept of the pages of that album read in that direction, by page; empty when nothing can be read. A
     * line that is not a page's, or that holds a zone that cannot be one, is passed over: the other pages stay.
     */
    internal fun of(key: ComicKey, direction: Direction): Map<Int, KeptZones> =
        turn.withLock { read(fileSystem, file(key, direction)) }

    /**
     * The profile closes: nothing is kept from now on, and the folder is not made again. A reader outlives its
     * profile by a moment, and zones found then would make the folder again in a profile's folder that is being
     * deleted. Waits for zones being written; what is there is still read.
     */
    fun close() {
        turn.withLock { closed = true }
    }

    /**
     * Keeps the [zones] of the page [index], with what was kept of the album's other pages; what was kept of that
     * page before is replaced. Nothing is kept once the profile closed.
     */
    internal fun keep(key: ComicKey, direction: Direction, index: Int, pictureBytes: Long, zones: List<Zone>) {
        turn.withLock {
            if (closed) return
            try {
                fileSystem.createDirectories(directory)
                if (fileSystem.metadataOrNull(directory)?.isDirectory != true) return
                val target = file(key, direction)
                val at = now()
                write(target, read(fileSystem, target) + (index to KeptZones(pictureBytes, zones)), at)
                trim(target, at)
            } catch (_: IOException) {
                // Not kept: the page is cut again the next time.
            }
        }
    }

    /**
     * Written whole beside its place, under a name of its own, then put there: a file half written is never read,
     * and two writers never share one.
     */
    private fun write(target: Path, pages: Map<Int, KeptZones>, at: Long) {
        val part = directory / "$PartPrefix.${Uuid.random()}$PartSuffix"
        try {
            val content = pages.entries.sortedBy { it.key }.joinToString("\n") { (page, kept) -> line(page, kept) }
            fileSystem.write(part) { writeUtf8(content) }
            fileSystem.atomicMove(part, target)
            lastWritten[target.name] = at
        } finally {
            // Gone already when it was put in its place.
            fileSystem.deleteQuietly(part)
        }
    }

    /**
     * Only the [limit] albums last written stay, the one just [written] among them whatever its time; and what a
     * crash left of a file being written goes, once old enough at the time [at] not to be one being written.
     */
    private fun trim(written: Path, at: Long) {
        val (parts, albums) = fileSystem.listOrNull(directory).orEmpty()
            .filter { fileSystem.isRegularFile(it) }
            .partition { it.name.endsWith(PartSuffix) }
        parts.filter { at - (fileSystem.metadataOrNull(it)?.lastModifiedAtMillis ?: 0L) > OrphanMillis }
            .forEach { fileSystem.deleteQuietly(it) }
        albums.filter { it != written }
            .sortedByDescending { lastWritten[it.name] ?: fileSystem.metadataOrNull(it)?.lastModifiedAtMillis ?: 0L }
            .drop((limit - 1).coerceAtLeast(0))
            .forEach {
                fileSystem.deleteQuietly(it)
                lastWritten.remove(it.name)
            }
    }

    private fun file(key: ComicKey, direction: Direction): Path {
        val way = when (direction) {
            Direction.LeftToRight, Direction.Vertical -> "ltr"
            Direction.RightToLeft -> "rtl"
        }
        fun name(version: String) = listOf(key.fileId.fileName, version, way, "c$cutVersion").joinToString(Separator)
        val plain = name(versionName(key.contentVersion))
        // A hash stands for a version too long to be written: a name the file system does not take keeps nothing.
        return directory / if (plain.length <= LongestName) plain else name(hashed(key.contentVersion.orEmpty()))
    }

    private class FolderState {
        val turn = PlatformLock()
        val lastWritten = mutableMapOf<String, Long>()
    }

    private companion object {
        /** By folder, what its stores take turns on and the timestamps they wrote. */
        val states = PlatformConcurrentMap<String, FolderState>()
    }
}

/** The folder under the one name all its stores know it by, even before it exists on disk. */
private fun canonical(fileSystem: FileSystem, directory: Path): String {
    val normalized = directory.normalized()
    val missing = ArrayDeque<String>()
    var current: Path? = normalized
    while (current != null && !fileSystem.exists(current)) {
        missing.addFirst(current.name)
        current = current.parent
    }
    val base = if (current != null) {
        try {
            fileSystem.canonicalize(current)
        } catch (_: IOException) {
            current
        }
    } else {
        return normalized.toString()
    }
    return missing.fold(base) { acc, segment -> acc / segment }.toString()
}

/** The [version] of a content as a part of a file's name, two versions never sharing one. */
private fun versionName(version: String?): String = when {
    version == null -> NoVersion
    version.isEmpty() -> EmptyVersion
    else -> fileNameOf(version)
}

private fun hashed(version: String): String = HashedVersion + sha256Hex(version).take(HashLength)

/** What the [file] keeps, by page; the lines that cannot be read are passed over. */
private fun read(fileSystem: FileSystem, file: Path): Map<Int, KeptZones> = try {
    if (fileSystem.isRegularFile(file)) {
        fileSystem.read(file) { readUtf8() }.lineSequence().mapNotNull(::parse).toMap()
    } else {
        emptyMap()
    }
} catch (_: IOException) {
    emptyMap()
}

private fun line(page: Int, kept: KeptZones): String {
    val zones = kept.zones.joinToString(" ") { zone ->
        val mark = when (zone.kind) {
            ZoneKind.Filled -> FilledMark
            ZoneKind.Sparse -> SparseMark
        }
        "${zone.left},${zone.top},${zone.right},${zone.bottom},$mark"
    }
    return "$page;${kept.pictureBytes};$zones"
}

/** The page of a [line] and what is kept of it; null when the line is not one this store writes. */
private fun parse(line: String): Pair<Int, KeptZones>? = try {
    val parts = line.split(';')
    require(parts.size == LineParts) { "not a page's line" }
    val (page, bytes, zones) = parts
    val index = page.toInt()
    require(index >= 0) { "not a page" }
    index to KeptZones(bytes.toLong(), zones.split(' ').filter { it.isNotBlank() }.map(::zone))
} catch (_: IllegalArgumentException) {
    null
}

/** The zone written as [text]; throws [IllegalArgumentException] when it is none, or does not lie in a page. */
private fun zone(text: String): Zone {
    val parts = text.split(',')
    require(parts.size == ZoneParts) { "not a zone" }
    val kind = when (parts.last()) {
        FilledMark -> ZoneKind.Filled
        SparseMark -> ZoneKind.Sparse
        else -> throw IllegalArgumentException("unknown kind")
    }
    // In the order they are written: left, top, right, bottom.
    val sides = parts.dropLast(1).map { it.toFloat() }.iterator()
    val zone = Zone(sides.next(), sides.next(), sides.next(), sides.next(), kind)
    // Written this way round so that a side that is no number at all fails too.
    require(zone.left >= 0f && zone.left < zone.right && zone.right <= 1f) { "not across a page" }
    require(zone.top >= 0f && zone.top < zone.bottom && zone.bottom <= 1f) { "not down a page" }
    return zone
}
