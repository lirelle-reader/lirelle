package app.tfdn.lirelle.core.reader

import app.tfdn.lirelle.core.reader.archive.EpubCheckResult
import app.tfdn.lirelle.core.reader.archive.EpubProblem
import app.tfdn.lirelle.core.reader.archive.checkEpub
import app.tfdn.lirelle.core.reader.settings.ReaderSettings
import app.tfdn.lirelle.core.reader.settings.ReaderTheme
import okio.Path.Companion.toPath
import kotlin.test.Test
import kotlin.test.assertEquals

class ReaderKmpTest {

    @Test
    fun checkEpubRejectsMissingFileAsNotAnArchive() {
        val result = checkEpub("/nonexistent/lirelle-kmp-test.epub".toPath())
        assertEquals(EpubCheckResult.Refused(EpubProblem.NotAnArchive), result)
    }

    @Test
    fun readerSettingsDefaultsAreConstructibleAcrossPlatforms() {
        val defaults = ReaderSettings()
        assertEquals(ReaderTheme.System, defaults.theme)
    }
}
