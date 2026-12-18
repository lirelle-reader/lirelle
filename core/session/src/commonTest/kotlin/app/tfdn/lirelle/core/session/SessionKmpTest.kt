package app.tfdn.lirelle.core.session

import app.tfdn.lirelle.core.session.profile.FileProfileAvatars
import app.tfdn.lirelle.core.session.profile.ProfileRoots
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SessionKmpTest {

    @Test
    fun profileFoldersResolveUnderRootsAndDeleteCleanly() {
        val fs = FakeFileSystem()
        val roots = ProfileRoots("/app/files".toPath(), "/app/cache".toPath(), fs)
        val folders = roots.of("prof-1")

        fs.createDirectories(folders.files)
        fs.createDirectories(folders.cache)
        fs.write(folders.files / "marker.txt") { writeUtf8("ok") }

        assertTrue(fs.exists(folders.files / "marker.txt"))
        assertTrue(roots.delete("prof-1"))
        assertFalse(fs.exists(folders.files))
        assertFalse(fs.exists(folders.cache))
    }

    @Test
    fun fileProfileAvatarsRoundTripsAndSweepsOnFakeFileSystem() = runTest {
        val fs = FakeFileSystem()
        val avatars = FileProfileAvatars("/app/files/avatars".toPath(), fileSystem = fs)
        val payload = byteArrayOf(1, 2, 3, 4)

        assertNull(avatars.picture("p1").first())
        avatars.keep("p1", "https://example.test/avatar.png", payload)
        assertEquals("https://example.test/avatar.png", avatars.keptFor("p1"))
        val kept = avatars.picture("p1").first()
        assertNotNull(kept)
        assertTrue(fs.exists(kept.path))

        avatars.keep("p2", "https://example.test/avatar2.png", payload)
        avatars.sweep(setOf("p1"))
        assertNotNull(avatars.picture("p1").first())
        assertNull(avatars.picture("p2").first())

        avatars.delete("p1")
        assertNull(avatars.picture("p1").first())
    }

    @Test
    fun kindAndFramesIncludesClassNameWithoutLeakingMessage() {
        val secret = "https://secret.example.test/token=abc123"
        val failure = IllegalStateException(secret, IllegalArgumentException("inner-secret"))

        val summary = failure.kindAndFrames()

        assertTrue("IllegalStateException" in summary)
        assertTrue("IllegalArgumentException" in summary)
        assertFalse(secret in summary)
        assertFalse("inner-secret" in summary)
    }
}
