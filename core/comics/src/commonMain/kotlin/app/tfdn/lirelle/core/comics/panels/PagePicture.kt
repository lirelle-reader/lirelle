package app.tfdn.lirelle.core.comics.panels

import app.tfdn.lirelle.core.session.PlatformFileSystem
import okio.FileSystem
import okio.Path

/**
 * The picture in [file] as the cut reads it: at the working size on its long side, or as it is when smaller, and
 * over white where it lets through. Decoded for the cut alone, apart from what the page view shows. Tells a file
 * that will never give a picture to cut from one that gave none this time (see [PageDecoding]). Not for the main
 * thread.
 */
internal expect fun decodeForCut(file: Path, fileSystem: FileSystem = PlatformFileSystem): PageDecoding
