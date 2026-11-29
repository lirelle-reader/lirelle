package app.tfdn.lirelle.source.audiobookshelf.reading

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import java.io.IOException
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** The profile's preferences file of what it knows of its Audiobookshelf ebooks' places. */
internal const val AbsEbookSightsFile = "audiobookshelf_reading"

private val SightsKey = stringPreferencesKey("ebook_sights")

private val Format = Json { ignoreUnknownKeys = true }

private val SightsSerializer = ListSerializer(StoredEbookSight.serializer())

/**
 * What the profile knows of the ebook's place of the item [itemId], as it is kept: an [AbsEbookSight] whose date is
 * in milliseconds since the epoch.
 */
@Serializable
internal data class StoredEbookSight(val itemId: String, val version: String, val since: Long, val wrote: Boolean)

/**
 * Where what the profile knows of its ebooks' places is kept between two openings of the profile, so that after the
 * process died a listening elsewhere still does not pass for a reading elsewhere. The oldest item first.
 */
internal interface AbsEbookSightStore {
    suspend fun read(): List<StoredEbookSight>

    suspend fun write(sights: List<StoredEbookSight>)
}

/**
 * The sights in a preferences file of the profile's folder, as JSON. They are a convenience: a file that cannot be
 * read, or a value that no longer parses, reads as nothing known (a place sent late is then judged by the record's
 * date); a file that cannot be written is left as it was.
 */
internal class DataStoreAbsEbookSights(private val dataStore: DataStore<Preferences>) : AbsEbookSightStore {

    override suspend fun read(): List<StoredEbookSight> {
        val stored = dataStore.data
            .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
            .first()[SightsKey] ?: return emptyList()
        return try {
            Format.decodeFromString(SightsSerializer, stored)
        } catch (_: SerializationException) {
            emptyList()
        } catch (_: IllegalArgumentException) {
            emptyList()
        }
    }

    override suspend fun write(sights: List<StoredEbookSight>) {
        try {
            dataStore.edit { it[SightsKey] = Format.encodeToString(SightsSerializer, sights) }
        } catch (_: IOException) {
            // Not written: what was kept stays as it was.
        }
    }
}
