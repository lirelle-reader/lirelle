package app.tfdn.lirelle.core.downloads.store

import okio.FileSystem
import okio.Path

/** The usable space left on the volume holding [root], or `0` when none of its ancestors exist. */
internal expect fun usableSpaceBytes(fileSystem: FileSystem, root: Path): Long
