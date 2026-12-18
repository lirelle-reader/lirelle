package app.tfdn.lirelle.core.session

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import app.tfdn.lirelle.core.session.profile.FakeRegistry
import app.tfdn.lirelle.core.session.profile.FileProfileAvatars
import app.tfdn.lirelle.core.session.profile.GraphMaking
import app.tfdn.lirelle.core.session.profile.OldDataPrefix
import app.tfdn.lirelle.core.session.profile.ProfileCloser
import app.tfdn.lirelle.core.session.profile.ProfileComponent
import app.tfdn.lirelle.core.session.profile.ProfileDataReset
import app.tfdn.lirelle.core.session.profile.ProfileLifeEntry
import app.tfdn.lirelle.core.session.profile.ProfileRoots
import app.tfdn.lirelle.core.session.profile.ProfileStarter
import app.tfdn.lirelle.core.session.profile.profile
import com.google.common.truth.Truth.assertThat
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import okio.Path.Companion.toOkioPath
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Golden-path on-disk upgrade compatibility tests verifying that Okio-based `core:session` path resolution,
 * avatar storage, legacy session adoption, and old-format data reset produce and operate on the exact same
 * filesystem layout written by pre-Okio `java.io.File` releases.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SessionPathsUpgradeCompatibilityTest {

    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `ProfileRoots resolves the exact same on-disk paths as pre-Okio`() {
        val files = folder.newFolder("files")
        val cache = folder.newFolder("cache")
        val roots = ProfileRoots(files.toOkioPath(), cache.toOkioPath())

        val folders = roots.of("ab12cd34")

        assertThat(folders.files.toFile().canonicalPath)
            .isEqualTo(File(files, "profiles/ab12cd34").canonicalPath)
        assertThat(folders.cache.toFile().canonicalPath)
            .isEqualTo(File(cache, "profiles/ab12cd34").canonicalPath)
        assertThat(folders.dataStore("reading").toFile().canonicalPath)
            .isEqualTo(File(files, "profiles/ab12cd34/datastore/reading.preferences_pb").canonicalPath)
        assertThat(roots.asideOfFiles("${OldDataPrefix}ab12cd34").toFile().canonicalPath)
            .isEqualTo(File(files, "profiles/old-data-ab12cd34").canonicalPath)
        assertThat(roots.aside("${OldDataPrefix}ab12cd34").toFile().canonicalPath)
            .isEqualTo(File(cache, "profiles/old-data-ab12cd34").canonicalPath)
    }

    @Test
    fun `FileProfileAvatars reads legacy avatar files and updates them cleanly in place`() =
        runTest(UnconfinedTestDispatcher()) {
            val avatarsDir = folder.newFolder("avatars")
            val legacyPicture = File(avatarsDir, "p0").apply { writeBytes(byteArrayOf(10, 20, 30)) }
            val legacyFor = File(avatarsDir, "p0.for").apply { writeText("/api/v1/users/1/avatar?v=1") }

            val store = FileProfileAvatars(avatarsDir.toOkioPath(), UnconfinedTestDispatcher(testScheduler))

            val before = store.picture("p0").first()
            assertThat(before).isNotNull()
            assertThat(before?.path?.toFile()?.canonicalPath).isEqualTo(legacyPicture.canonicalPath)
            assertThat(before?.path?.toFile()?.readBytes()).isEqualTo(byteArrayOf(10, 20, 30))
            assertThat(store.keptFor("p0")).isEqualTo("/api/v1/users/1/avatar?v=1")

            store.keep("p0", "/api/v1/users/1/avatar?v=2", byteArrayOf(40, 50))

            val after = store.picture("p0").first()
            assertThat(after).isNotNull()
            assertThat(after).isNotEqualTo(before)
            assertThat(after?.path).isEqualTo(before?.path)
            assertThat(legacyPicture.readBytes()).isEqualTo(byteArrayOf(40, 50))
            assertThat(legacyFor.readText()).isEqualTo("/api/v1/users/1/avatar?v=2")
            assertThat(store.keptFor("p0")).isEqualTo("/api/v1/users/1/avatar?v=2")
            assertThat(avatarsDir.list()?.toList()).containsExactly("p0", "p0.for")
        }

    @Test
    fun `SessionAdoption detects and finishes an existing legacy session file and its scratch file`(): Unit =
        runBlocking {
            val datastoreDir = folder.newFolder("datastore")
            val sessionFile = File(datastoreDir, "session.preferences_pb")
            val registryFile = File(datastoreDir, "profiles.preferences_pb")
            val scratchFile = File(datastoreDir, "session.preferences_pb.tmp").apply { writeText("leftover") }
            val cipher = FakeTokenCipher()

            // Write legacy session.preferences_pb using java.io.File DataStore factory.
            val writerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            PreferenceDataStoreFactory.create(scope = writerScope) { sessionFile }.edit { prefs ->
                prefs[stringPreferencesKey("session")] = ProfileCodec(cipher).encodeSession(Sample.session)
                prefs[stringPreferencesKey("server_url")] = Sample.Server
            }
            writerScope.coroutineContext.job.cancelAndJoin()

            val registryScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            try {
                val dataStore = PreferenceDataStoreFactory.createWithPath(scope = registryScope) {
                    registryFile.toOkioPath()
                }
                val registry = DataStoreProfileRegistry(dataStore, cipher) { "p0" }
                val adoption = registry.adoption(sessionFile.toOkioPath(), registryFile.toOkioPath())

                assertThat(adoption.due()).isTrue()
                assertThat(adoption.started()).isFalse()

                val old = adoption.read()
                assertThat(old.session).isEqualTo(Sample.session)

                val moving = checkNotNull(adoption.adopt(old))
                assertThat(moving).isEqualTo(MovingProfile("p0", Sample.Server, userId = "1"))
                assertThat(adoption.started()).isTrue()

                adoption.settle(moving.id)
                adoption.finish()

                assertThat(adoption.due()).isFalse()
                assertThat(sessionFile.exists()).isFalse()
                assertThat(scratchFile.exists()).isFalse()
                assertThat(registryFile.exists()).isTrue()
                assertThat(registry.current.value?.session).isEqualTo(Sample.session)
            } finally {
                registryScope.coroutineContext.job.cancelAndJoin()
            }
        }

    @Test
    fun `ProfileDataReset moves aside and deletes existing legacy profile directories`() =
        runTest(UnconfinedTestDispatcher()) {
            val files = folder.newFolder("files")
            val cache = folder.newFolder("cache")
            val legacyFilesDir = File(files, "profiles/p7")
            val legacyCacheDir = File(cache, "profiles/p7")
            File(legacyFilesDir, "datastore/reading.preferences_pb").apply { parentFile?.mkdirs() }
                .writeText("legacy-positions")
            File(legacyCacheDir, "covers/1").apply { parentFile?.mkdirs() }.writeText("legacy-cover")

            val roots = ProfileRoots(files.toOkioPath(), cache.toOkioPath())
            val registry = FakeRegistry(stored = profile("p7", dataFormat = OldDataFormat)).also { it.load() }
            val reset = ProfileDataReset(
                roots = roots,
                formats = registry,
                making = GraphMaking(
                    build = { _, _, _ -> object : ProfileComponent {} },
                    lifeOf = {
                        object : ProfileLifeEntry {
                            override fun starters() = emptySet<ProfileStarter>()

                            override fun closers() = emptySet<ProfileCloser>()
                        }
                    },
                    warn = { _, _ -> },
                    graph = UnconfinedTestDispatcher(testScheduler),
                    io = UnconfinedTestDispatcher(testScheduler),
                ),
            )

            val ready = reset.readied(profile("p7", dataFormat = OldDataFormat))

            assertThat(ready).isTrue()
            assertThat(legacyFilesDir.exists()).isFalse()
            assertThat(legacyCacheDir.exists()).isFalse()
            assertThat(File(files, "profiles/${OldDataPrefix}p7").exists()).isFalse()
            assertThat(File(cache, "profiles/${OldDataPrefix}p7").exists()).isFalse()
            assertThat(registry.profile("p7")?.dataFormat).isEqualTo(CurrentDataFormat)
        }
}
