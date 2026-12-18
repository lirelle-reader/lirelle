package app.tfdn.lirelle.core.session

import okio.FileSystem

/** The host platform's default [FileSystem] (`FileSystem.SYSTEM` on Android/JVM and iOS). */
expect val PlatformFileSystem: FileSystem
