package app.tfdn.lirelle.core.downloads.store

import okio.FileSystem
import okio.Path.Companion.toPath
import platform.Foundation.NSTemporaryDirectory
import kotlin.test.Test
import kotlin.test.assertTrue

class UsableSpaceIosTest {

    @Test
    fun reportsPositiveSpaceForExistingDirectory() {
        val free = usableSpaceBytes(FileSystem.SYSTEM, NSTemporaryDirectory().toPath())
        assertTrue(free > 0L, "Expected positive usable space on iOS volume, got $free")
    }

    @Test
    fun walksUpToExistingParentForMissingChildPath() {
        val missingChild = NSTemporaryDirectory().toPath() / "non-existent-lirelle-dir" / "downloads"
        val free = usableSpaceBytes(FileSystem.SYSTEM, missingChild)
        assertTrue(free > 0L, "Expected positive usable space for missing child path, got $free")
    }
}
