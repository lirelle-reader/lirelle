package app.tfdn.lirelle.source.audiobookshelf.listening

import app.tfdn.lirelle.core.library.model.BookFile
import app.tfdn.lirelle.core.library.model.BookFileKind
import app.tfdn.lirelle.source.audiobookshelf.library.asAudioFileId
import app.tfdn.lirelle.source.audiobookshelf.library.dto.AbsItemDto

/** The audio files of an item, as its book page lists them. */
internal object AbsAudioFiles {

    /**
     * One file per track of [manifest]: Listen is enabled from them, and the page shows the duration and formats.
     * They are not offered to keep ([BookFile.keepable] is false) until the downloads of audiobooks come (#70).
     */
    fun of(item: AbsItemDto, manifest: AbsManifest?): List<BookFile> {
        manifest ?: return emptyList()
        val chapters = manifest.audio.chapters.size.takeIf { it > 0 }
        return manifest.audio.assets.map { asset ->
            BookFile(
                id = item.id.asAudioFileId(asset.assetId),
                kind = BookFileKind.Audio,
                format = asset.format.ifEmpty { mimeFormat(item, asset.assetId) },
                sizeBytes = asset.sizeBytes,
                isPrimary = false,
                narrationSeconds = asset.durationMs?.let { (it / MillisPerSecond.toDouble()).let(Math::round) },
                chapterCount = chapters,
                contentVersion = manifest.audio.contentVersion,
                keepable = false,
            )
        }
    }

    /** The MIME subtype of a track whose extension is not known, upper case. */
    private fun mimeFormat(item: AbsItemDto, ino: String): String =
        item.media.tracks.firstOrNull { it.ino == ino }?.mimeType?.substringAfter('/', "")?.uppercase().orEmpty()

    private const val MillisPerSecond = 1000L
}
