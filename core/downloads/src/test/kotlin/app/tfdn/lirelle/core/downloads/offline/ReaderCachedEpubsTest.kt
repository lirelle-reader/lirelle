package app.tfdn.lirelle.core.downloads.offline

import app.tfdn.lirelle.core.downloads.delete
import app.tfdn.lirelle.core.downloads.exists
import app.tfdn.lirelle.core.downloads.listNames
import app.tfdn.lirelle.core.downloads.model.FileKind
import app.tfdn.lirelle.core.downloads.model.FileSource
import app.tfdn.lirelle.core.downloads.model.PlannedFile
import app.tfdn.lirelle.core.downloads.readText
import app.tfdn.lirelle.core.downloads.writeText
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.reader.cache.CacheState
import app.tfdn.lirelle.core.reader.cache.CachedBookKey
import app.tfdn.lirelle.core.reader.cache.ReaderCache
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import okio.Path
import okio.Path.Companion.toOkioPath
import okio.Path.Companion.toPath
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ReaderCachedEpubsTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val cache = OneBookCache()
    private val cached = ReaderCachedEpubs(cache)
    private val into: Path by lazy { folder.newFolder("downloads").toOkioPath() / "12.epub.copy" }

    /** A kept file drawn from the book's file [fileId], whatever its [name]. */
    private fun planned(
        name: String = "12.epub",
        version: String? = "v1",
        kind: FileKind = FileKind.Epub,
        fileId: FileId = FileId("12"),
    ) = PlannedFile(name, FileSource.Whole(fileId), version, expectedBytes = null, resumable = false, kind)

    /** The reader's cache has the file 12 in the version v1. */
    private fun shelve(): Path = folder.newFile("12-v1.epub").toOkioPath().also {
        it.writeText("the book")
        cache.files[CachedBookKey(FileId("12"), "v1")] = it
    }

    @Test
    fun `the cache's file of the same version is copied, and stays in the cache`() {
        val source = shelve()

        assertThat(cached.copyOf(planned(), into)).isTrue()

        assertThat(into.readText()).isEqualTo("the book")
        assertThat(source.readText()).isEqualTo("the book")
        assertThat(into.parent?.listNames()).containsExactly(into.name)
    }

    @Test
    fun `a PDF and a Kindle book the readers fetched are copied as an EPUB is`() {
        shelve()

        assertThat(cached.copyOf(planned(name = "12.pdf", kind = FileKind.Pdf), into)).isTrue()
        assertThat(into.readText()).isEqualTo("the book")
        into.delete()
        assertThat(cached.copyOf(planned(name = "12.azw3", kind = FileKind.Book), into)).isTrue()
        val other = planned(name = "13.pdf", kind = FileKind.Pdf, fileId = FileId("13"))
        assertThat(cached.copyOf(other, (into.toString() + "2").toPath())).isFalse()
    }

    @Test
    fun `another version, another file or a file that is not an EPUB is not copied`() {
        shelve()

        assertThat(cached.copyOf(planned(version = "v2"), into)).isFalse()
        assertThat(cached.copyOf(planned(version = null), into)).isFalse()
        assertThat(cached.copyOf(planned(name = "13.epub", fileId = FileId("13")), into)).isFalse()
        assertThat(cached.copyOf(planned(name = "000-12.epub.audio", kind = FileKind.Audio), into)).isFalse()
        assertThat(cached.copyOf(planned(name = "12.epub", kind = FileKind.Audio), into)).isFalse()

        assertThat(into.exists()).isFalse()
        assertThat(cache.asked).doesNotContain(CachedBookKey(FileId("12"), "v1"))
    }

    @Test
    fun `a copy that cannot be written is not one, and leaves nothing`() {
        shelve()
        val nowhere = folder.root.toOkioPath() / "missing" / "12.epub.copy"

        assertThat(cached.copyOf(planned(), nowhere)).isFalse()

        assertThat(nowhere.parent?.exists()).isFalse()
    }

    private class OneBookCache : ReaderCache {
        val files = mutableMapOf<CachedBookKey, Path>()
        val asked = mutableListOf<CachedBookKey>()

        override fun cached(key: CachedBookKey): Path? {
            asked += key
            return files[key]
        }

        override fun open(bookId: BookId, key: CachedBookKey, audioless: Boolean): Flow<CacheState> = emptyFlow()

        override fun hold(key: CachedBookKey) = Unit

        override fun release(key: CachedBookKey) = Unit

        override suspend fun discard(key: CachedBookKey) = Unit
    }
}
