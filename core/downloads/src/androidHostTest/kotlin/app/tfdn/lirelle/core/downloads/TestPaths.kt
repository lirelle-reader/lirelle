package app.tfdn.lirelle.core.downloads

import okio.FileSystem
import okio.IOException
import okio.Path

internal fun Path.exists(fs: FileSystem = FileSystem.SYSTEM): Boolean = fs.exists(this)

internal val Path.isFile: Boolean get() = FileSystem.SYSTEM.metadataOrNull(this)?.isRegularFile == true

internal val Path.isDirectory: Boolean get() = FileSystem.SYSTEM.metadataOrNull(this)?.isDirectory == true

internal fun Path.length(fs: FileSystem = FileSystem.SYSTEM): Long = fs.metadataOrNull(this)?.size ?: 0L

internal fun Path.readText(fs: FileSystem = FileSystem.SYSTEM): String = fs.read(this) { readUtf8() }

internal fun Path.readBytes(fs: FileSystem = FileSystem.SYSTEM): ByteArray = fs.read(this) { readByteArray() }

internal fun Path.writeText(text: String, fs: FileSystem = FileSystem.SYSTEM) {
    parent?.let { fs.createDirectories(it) }
    fs.write(this) { writeUtf8(text) }
}

internal fun Path.writeBytes(bytes: ByteArray, fs: FileSystem = FileSystem.SYSTEM) {
    parent?.let { fs.createDirectories(it) }
    fs.write(this) { write(bytes) }
}

internal fun Path.delete(fs: FileSystem = FileSystem.SYSTEM): Boolean = try {
    fs.delete(this, mustExist = true)
    true
} catch (_: IOException) {
    false
}

internal fun Path.deleteRecursively(fs: FileSystem = FileSystem.SYSTEM): Boolean {
    fs.deleteRecursively(this, mustExist = false)
    return !fs.exists(this)
}

internal fun Path.mkdirs(fs: FileSystem = FileSystem.SYSTEM) {
    fs.createDirectories(this)
}

internal fun Path.listNames(fs: FileSystem = FileSystem.SYSTEM): List<String> =
    fs.listOrNull(this).orEmpty().map { it.name }

internal fun Path.walkRegularFiles(fs: FileSystem = FileSystem.SYSTEM): List<Path> {
    if (!fs.exists(this)) return emptyList()
    return fs.listRecursively(this).filter { fs.metadataOrNull(it)?.isRegularFile == true }.toList()
}

internal fun Path.copyTo(target: Path, fs: FileSystem = FileSystem.SYSTEM) {
    target.parent?.let { fs.createDirectories(it) }
    fs.copy(this, target)
}
