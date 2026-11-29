package app.tfdn.lirelle.source.audiobookshelf.library.dto

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive

// How the account's progress records are read, whatever Audiobookshelf's readers wrote into them: the server keeps a
// field as it was sent, and its own web readers do not all send the same type.

/**
 * An ebook's place, read as text: a JSON string as it is, a number as its digits (Audiobookshelf's web PDF and
 * comic readers write the page as a number, `89`, where its EPUB reader and Lirelle write text, `"89"`: the same
 * place). Null for null, and for anything that is no place (an object, a list). Written as text.
 */
internal object AbsEbookLocationSerializer : KSerializer<String?> {
    private val text = String.serializer().nullable

    override val descriptor: SerialDescriptor = text.descriptor

    override fun deserialize(decoder: Decoder): String? {
        val json = decoder as? JsonDecoder ?: return text.deserialize(decoder)
        val element = json.decodeJsonElement()
        return (element as? JsonPrimitive)?.takeUnless { it is JsonNull }?.content
    }

    override fun serialize(encoder: Encoder, value: String?) = text.serialize(encoder, value)
}

/**
 * The account's progress records, each read on its own: a record that cannot be read (a field of a type no reader
 * of Audiobookshelf writes today) is left out, as a book without a record, rather than failing the whole progress,
 * which every list, Search and the book page merge. Nothing tells the user: the book reads as unread until its
 * record is readable again.
 */
internal object AbsProgressRecordsSerializer : KSerializer<List<AbsMediaProgressDto>> {
    private val records = ListSerializer(AbsMediaProgressDto.serializer())

    override val descriptor: SerialDescriptor = records.descriptor

    override fun deserialize(decoder: Decoder): List<AbsMediaProgressDto> {
        val json = decoder as? JsonDecoder ?: return records.deserialize(decoder)
        val list = json.decodeJsonElement() as? JsonArray ?: return emptyList()
        return list.mapNotNull { record ->
            try {
                json.json.decodeFromJsonElement(AbsMediaProgressDto.serializer(), record)
            } catch (_: SerializationException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            }
        }
    }

    override fun serialize(encoder: Encoder, value: List<AbsMediaProgressDto>) = records.serialize(encoder, value)
}
