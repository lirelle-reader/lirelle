package app.tfdn.lirelle.source.audiobookshelf.listening

import app.tfdn.lirelle.core.library.model.AudioAsset
import app.tfdn.lirelle.core.library.model.AudioChapter
import app.tfdn.lirelle.core.library.model.AudioManifest
import app.tfdn.lirelle.source.audiobookshelf.library.asAudioFileId
import app.tfdn.lirelle.source.audiobookshelf.library.asBookId
import app.tfdn.lirelle.source.audiobookshelf.library.dto.AbsItemDto
import java.security.MessageDigest

/**
 * An audiobook as the player plays it: the app's [audio] manifest, and the [timeline] that moves a place between
 * the server's book time and a file. Built from the expanded item alone.
 */
internal class AbsManifest(val audio: AudioManifest, val timeline: AbsTimeline) {

    companion object {

        /**
         * The manifest of [item]; null for an item without audio. The tracks are kept in the answer's order, which
         * is Audiobookshelf's own (wrong for a few books, and played as it is). A track without a start follows the
         * previous one, and no chapters means none: the player shows the book as one.
         */
        fun of(item: AbsItemDto): AbsManifest? {
            val tracks = tracksOf(item)
            if (tracks.isEmpty()) return null
            val media = item.media
            val total = media.duration?.millis() ?: tracks.last().let { it.startMs + (it.durationMs ?: 0) }
            val timeline = AbsTimeline(tracks, total)
            val sequences = tracks.withIndex().associate { it.value.ino to it.index + 1 }
            val assets = tracks.map { track ->
                val sequence = sequences.getValue(track.ino)
                AudioAsset(
                    assetId = track.ino,
                    fileId = item.id.asAudioFileId(track.ino),
                    sequence = sequence,
                    format = track.ext?.removePrefix(".")?.uppercase().orEmpty(),
                    durationMs = track.durationMs,
                    sizeBytes = track.sizeBytes,
                    etag = item.id + ":" + track.ino + ":" + track.sizeBytes + ":" + track.mtimeMs,
                )
            }
            val chapters = media.chapters.sortedBy { it.start }.mapIndexed { index, chapter ->
                val startMs = chapter.start.millis()
                val (track, offset) = timeline.placeOf(startMs)
                AudioChapter(
                    id = (chapter.id ?: index).toString(),
                    title = chapter.title,
                    assetId = track.ino,
                    sequence = index,
                    startMs = startMs,
                    endMs = chapter.end.millis(),
                    assetOffsetMs = offset,
                )
            }
            val metadata = media.metadata
            val audio = AudioManifest(
                bookId = item.id.asBookId(),
                contentVersion = contentVersion(tracks),
                title = metadata.title.orEmpty(),
                authors = metadata.authors.map { it.name }.ifEmpty { metadata.authorName.joined() },
                narrators = metadata.narrators.ifEmpty { metadata.narratorName.joined() },
                hasCover = !media.coverPath.isNullOrBlank(),
                assets = assets,
                chapters = chapters,
                totalDurationMs = total,
            )
            return AbsManifest(audio, timeline)
        }

        private fun tracksOf(item: AbsItemDto): List<AbsTrack> {
            var end = 0L
            return item.media.tracks.mapNotNull { dto ->
                val ino = dto.ino?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val start = dto.startOffset?.millis() ?: end
                val duration = dto.duration?.millis()?.takeIf { it > 0 }
                end = start + (duration ?: 0)
                AbsTrack(
                    ino = ino,
                    startMs = start,
                    durationMs = duration,
                    sizeBytes = dto.metadata.size,
                    ext = dto.metadata.ext ?: dto.mimeType?.substringAfter('/', missingDelimiterValue = ""),
                    mtimeMs = dto.metadata.mtimeMs,
                )
            }
        }

        private fun String?.joined(): List<String> =
            orEmpty().split(", ").map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    }
}

/**
 * The version of the book's set of audio files: a digest of each track's inode, size and length, in their order.
 * The server keeps none; a change of files (another file, re-encoded, reordered) changes it and the position is
 * placed again, a metadata edit does not.
 */
internal fun contentVersion(tracks: List<AbsTrack>): String {
    val text = tracks.joinToString("\n") { "${it.ino}|${it.sizeBytes ?: ""}|${it.durationMs ?: ""}" }
    val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
    return digest.joinToString("") { "%02x".format(it) }.take(ContentVersionLength)
}

private const val ContentVersionLength = 16
