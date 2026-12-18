package app.tfdn.lirelle.core.session

import okio.FileSystem

actual val PlatformFileSystem: FileSystem = FileSystem.SYSTEM
