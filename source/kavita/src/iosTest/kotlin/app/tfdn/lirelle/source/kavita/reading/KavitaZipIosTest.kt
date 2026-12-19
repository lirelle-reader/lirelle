package app.tfdn.lirelle.source.kavita.reading

import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiErrorException
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.uuid.Uuid
import kotlinx.coroutines.test.runTest
import okio.Buffer
import okio.FileSystem
import okio.Path
import okio.buffer
import okio.use

class KavitaZipIosTest {

    @Test
    fun extractsFirstEpubEntryAndSkipsNonEpubFiles() = runTest {
        val epubBytes = "PK-fake-epub-content".encodeToByteArray()
        val zipBytes = buildStoredZip(
            listOf(
                "cover.jpg" to byteArrayOf(0xFF.toByte(), 0xD8.toByte()),
                "chapter/book.EPUB" to epubBytes,
                "chapter/second.epub" to "second".encodeToByteArray(),
            ),
        )
        val zipPath = writeTempZip(zipBytes)
        try {
            val out = Buffer()
            extractFirstEpub(FileSystem.SYSTEM, zipPath, out)
            assertContentEquals(epubBytes, out.readByteArray())
        } finally {
            FileSystem.SYSTEM.delete(zipPath, mustExist = false)
        }
    }

    @Test
    fun throwsUnexpectedWhenArchiveHasNoEpub() = runTest {
        val zipBytes = buildStoredZip(listOf("readme.txt" to "hello".encodeToByteArray()))
        val zipPath = writeTempZip(zipBytes)
        try {
            val error = assertFailsWith<ApiErrorException> {
                extractFirstEpub(FileSystem.SYSTEM, zipPath, Buffer())
            }
            assertEquals(ApiError.Unexpected, error.error)
        } finally {
            FileSystem.SYSTEM.delete(zipPath, mustExist = false)
        }
    }

    private fun writeTempZip(bytes: ByteArray): Path {
        val path = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "kavita-zip-test-${Uuid.random()}.zip"
        FileSystem.SYSTEM.sink(path).buffer().use { it.write(bytes) }
        return path
    }
}

/** Builds a minimal valid STORED (method 0) ZIP archive so iOS tests exercise real `FileSystem.openZip`. */
private fun buildStoredZip(entries: List<Pair<String, ByteArray>>): ByteArray {
    val body = Buffer()
    val central = Buffer()
    for ((name, data) in entries) {
        val nameBytes = name.encodeToByteArray()
        val crc = crc32(data)
        val localOffset = body.size.toInt()

        body.writeIntLe(0x04034B50)
        body.writeShortLe(20)
        body.writeShortLe(0)
        body.writeShortLe(0)
        body.writeShortLe(0)
        body.writeShortLe(0)
        body.writeIntLe(crc)
        body.writeIntLe(data.size)
        body.writeIntLe(data.size)
        body.writeShortLe(nameBytes.size)
        body.writeShortLe(0)
        body.write(nameBytes)
        body.write(data)

        central.writeIntLe(0x02014B50)
        central.writeShortLe(20)
        central.writeShortLe(20)
        central.writeShortLe(0)
        central.writeShortLe(0)
        central.writeShortLe(0)
        central.writeShortLe(0)
        central.writeIntLe(crc)
        central.writeIntLe(data.size)
        central.writeIntLe(data.size)
        central.writeShortLe(nameBytes.size)
        central.writeShortLe(0)
        central.writeShortLe(0)
        central.writeShortLe(0)
        central.writeShortLe(0)
        central.writeIntLe(0)
        central.writeIntLe(localOffset)
        central.write(nameBytes)
    }

    val centralOffset = body.size.toInt()
    val centralSize = central.size.toInt()
    body.writeAll(central)
    body.writeIntLe(0x06054B50)
    body.writeShortLe(0)
    body.writeShortLe(0)
    body.writeShortLe(entries.size)
    body.writeShortLe(entries.size)
    body.writeIntLe(centralSize)
    body.writeIntLe(centralOffset)
    body.writeShortLe(0)
    return body.readByteArray()
}

private fun crc32(bytes: ByteArray): Int {
    var crc = -1
    for (b in bytes) {
        crc = crc xor (b.toInt() and 0xFF)
        repeat(8) {
            crc = if ((crc and 1) != 0) (crc ushr 1) xor 0xEDB88320.toInt() else (crc ushr 1)
        }
    }
    return crc.inv()
}
