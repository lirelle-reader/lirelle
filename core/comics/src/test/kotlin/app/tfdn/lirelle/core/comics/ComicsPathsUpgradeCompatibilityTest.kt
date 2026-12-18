package app.tfdn.lirelle.core.comics

import app.tfdn.lirelle.core.comics.panels.CutVersion
import app.tfdn.lirelle.core.comics.panels.KeptZones
import app.tfdn.lirelle.core.comics.panels.Zone
import app.tfdn.lirelle.core.comics.panels.ZoneKind
import app.tfdn.lirelle.core.comics.panels.ZoneStore
import app.tfdn.lirelle.core.comics.settings.Direction
import app.tfdn.lirelle.core.comics.store.ComicStore
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.ids.fileName
import app.tfdn.lirelle.core.ids.platform.sha256Hex
import com.google.common.truth.Truth.assertThat
import java.io.File
import okio.Path.Companion.toOkioPath
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Golden-path on-disk upgrade compatibility tests verifying that Okio-based storage in `core:comics`
 * (`ComicStore` and `ZoneStore`) discovers, reads, and updates the exact same filesystem layout written
 * by pre-Okio `java.io.File` releases.
 */
class ComicsPathsUpgradeCompatibilityTest {

    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `ComicStore discovers legacy album directories, pages, and remembered count and updates in place`() {
        val pagesRoot = folder.newFolder(ComicsFiles.Pages)
        val fileId = FileId("42")
        val version = "2026-11-17T09:12:44.501Z"
        val sanitized = version.map { if (it.isLetterOrDigit()) it else '_' }.joinToString("")
        val legacyAlbumDir = File(pagesRoot, "42-$sanitized").apply { mkdirs() }
        val legacyPage0 = File(legacyAlbumDir, "0").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
        val legacyCount = File(legacyAlbumDir, "count").apply { writeText("24") }
        val legacyPart = File(legacyAlbumDir, "1.stale.part").apply { writeText("partial") }
        val legacyOldVersionDir = File(pagesRoot, "42-v0").apply { mkdirs() }
        File(legacyOldVersionDir, "0").writeText("old")
        val legacyNoVersionDir = File(pagesRoot, "99-none").apply { mkdirs() }
        val legacyNoVersionPage = File(legacyNoVersionDir, "3").apply { writeBytes(byteArrayOf(5, 6)) }

        val store = ComicStore(pagesRoot.toOkioPath(), limitBytes = Long.MAX_VALUE)

        // Legacy cached pages are discovered at the exact same canonical paths.
        assertThat(store.cached(fileId, version, 0)?.toFile()?.canonicalPath).isEqualTo(legacyPage0.canonicalPath)
        assertThat(store.cached(FileId("99"), null, 3)?.toFile()?.canonicalPath)
            .isEqualTo(legacyNoVersionPage.canonicalPath)

        // Holding and preparing reuses the legacy folder, reads count, drops stale parts and old versions.
        val album = store.hold(ComicKey(fileId, version))
        try {
            assertThat(album.directory.toFile().canonicalPath).isEqualTo(legacyAlbumDir.canonicalPath)
            assertThat(album.rememberedCount()).isEqualTo(24)

            store.prepare(album)

            assertThat(legacyPart.exists()).isFalse()
            assertThat(legacyOldVersionDir.exists()).isFalse()
            assertThat(legacyPage0.readBytes()).isEqualTo(byteArrayOf(1, 2, 3, 4))
            assertThat(File(legacyAlbumDir, "opened").isFile).isTrue()

            // Updating count writes to the exact legacy count file.
            album.rememberCount(25)
            assertThat(legacyCount.readText()).isEqualTo("25")
            assertThat(album.rememberedCount()).isEqualTo(25)
        } finally {
            store.release(album)
        }
    }

    @Test
    fun `ZoneStore reads legacy panel cache files and updates them in place`() {
        val panelsRoot = folder.newFolder(ComicsFiles.Panels)
        val key = ComicKey(FileId("7"), "v1")
        val legacyFile = File(panelsRoot, "${key.fileId.fileName}.v1.ltr.c$CutVersion")
        legacyFile.writeText("0;1024;0.05,0.05,0.5,0.3,P 0.05,0.35,0.95,0.6,W")

        val noVersionKey = ComicKey(FileId("7"), null)
        val legacyNoVersionFile = File(panelsRoot, "${noVersionKey.fileId.fileName}.~none.rtl.c$CutVersion")
        legacyNoVersionFile.writeText("2;2048;0.1,0.1,0.9,0.9,P")

        val longVersion = "v/".repeat(200)
        val longKey = ComicKey(FileId("7"), longVersion)
        val expectedHash = "~sha${sha256Hex(longVersion).take(32)}"
        val legacyLongFile = File(panelsRoot, "${longKey.fileId.fileName}.$expectedHash.ltr.c$CutVersion")
        legacyLongFile.writeText("1;512;0.0,0.0,1.0,0.5,W")

        val store = ZoneStore(panelsRoot.toOkioPath())

        val expectedPage0 = KeptZones(
            pictureBytes = 1024L,
            zones = listOf(
                Zone(0.05f, 0.05f, 0.5f, 0.3f, ZoneKind.Filled),
                Zone(0.05f, 0.35f, 0.95f, 0.6f, ZoneKind.Sparse),
            ),
        )
        assertThat(store.of(key, Direction.LeftToRight)).containsExactly(0, expectedPage0)
        assertThat(store.of(noVersionKey, Direction.RightToLeft))
            .containsExactly(2, KeptZones(2048L, listOf(Zone(0.1f, 0.1f, 0.9f, 0.9f, ZoneKind.Filled))))
        assertThat(store.of(longKey, Direction.LeftToRight))
            .containsExactly(1, KeptZones(512L, listOf(Zone(0.0f, 0.0f, 1.0f, 0.5f, ZoneKind.Sparse))))

        // Adding another page updates the exact legacy file in place, preserving existing entries.
        val page1Zones = listOf(Zone(0.1f, 0.2f, 0.8f, 0.9f, ZoneKind.Filled))
        store.keep(key, Direction.LeftToRight, index = 1, pictureBytes = 2048L, zones = page1Zones)

        assertThat(legacyFile.isFile).isTrue()
        assertThat(panelsRoot.listFiles().orEmpty().filter { it.name.endsWith(".part") }).isEmpty()
        assertThat(ZoneStore(panelsRoot.toOkioPath()).of(key, Direction.LeftToRight))
            .containsExactly(0, expectedPage0, 1, KeptZones(2048L, page1Zones))
    }
}
