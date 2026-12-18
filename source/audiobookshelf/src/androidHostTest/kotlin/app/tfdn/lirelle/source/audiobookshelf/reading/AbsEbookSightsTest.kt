package app.tfdn.lirelle.source.audiobookshelf.reading

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.google.common.truth.Truth.assertThat
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** What the profile knows of its ebooks' places is kept in a preferences file of its own folder. */
class AbsEbookSightsTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val scopes = mutableListOf<CoroutineScope>()

    private fun store(): DataStoreAbsEbookSights {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO).also { scopes += it }
        val file = File(folder.root, "$AbsEbookSightsFile.preferences_pb")
        return DataStoreAbsEbookSights(PreferenceDataStoreFactory.create(scope = scope) { file })
    }

    @After
    fun tearDown() {
        scopes.forEach { it.cancel() }
    }

    @Test
    fun `nothing is known at first, and what is written is read back after a restart`() = runBlocking<Unit> {
        val sights = listOf(
            StoredEbookSight("a", "epubcfi(/6/8!/4/2/1:0)|0.1", since = 1_795_900_000_000L, wrote = false),
            StoredEbookSight("b", "88|0.28", since = 1_795_900_060_000L, wrote = true),
        )
        val first = store()
        assertThat(first.read()).isEmpty()

        first.write(sights)
        scopes.forEach { it.coroutineContext[Job]!!.cancelAndJoin() }

        assertThat(store().read()).isEqualTo(sights)
    }
}
