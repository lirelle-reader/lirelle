package app.tfdn.lirelle.feature.comics.strip

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

private const val TestWidth = 8
private const val TestHeight = 16
private const val BytesPerPixel = 4

@OptIn(ExperimentalCoroutinesApi::class)
class IosSliceDecodersTest {

    private fun createTwoTonePng(): Path {
        val pixels = ByteArray(TestWidth * TestHeight * BytesPerPixel)
        for (y in 0 until TestHeight) {
            val isTop = y < TestHeight / 2
            for (x in 0 until TestWidth) {
                val idx = (y * TestWidth + x) * BytesPerPixel
                pixels[idx] = if (isTop) 0xFF.toByte() else 0x00
                pixels[idx + 1] = 0x00
                pixels[idx + 2] = if (isTop) 0x00 else 0xFF.toByte()
                pixels[idx + 3] = 0xFF.toByte()
            }
        }
        val info = ImageInfo(
            width = TestWidth,
            height = TestHeight,
            colorType = ColorType.RGBA_8888,
            alphaType = ColorAlphaType.PREMUL,
        )
        val encoded = checkNotNull(
            Image.makeRaster(info, pixels, TestWidth * BytesPerPixel).encodeToData(EncodedImageFormat.PNG),
        )
        val dir = NSTemporaryDirectory().toPath() / "lirelle-slice-test-${NSUUID().UUIDString}"
        FileSystem.SYSTEM.createDirectories(dir)
        val file = dir / "page.png"
        FileSystem.SYSTEM.write(file) { write(encoded.bytes) }
        return file
    }

    @Test
    fun decodesSliceAndClosesCleanly() = runTest {
        val file = createTwoTonePng()
        val decoders = SliceDecoders(UnconfinedTestDispatcher(testScheduler))
        try {
            val full = assertNotNull(decoders.decodeSlice(file, StripSlice(4, 12), sample = 1))
            assertEquals(TestWidth, full.width)
            assertEquals(8, full.height)
            assertEquals(1, decoders.openCount)

            val sampled = assertNotNull(decoders.decodeSlice(file, StripSlice(4, 12), sample = 2))
            assertEquals(TestWidth / 2, sampled.width)
            assertEquals(4, sampled.height)

            assertNull(decoders.decodeSlice(file, StripSlice(TestHeight, TestHeight + 4), sample = 1))

            decoders.close()
            assertEquals(0, decoders.openCount)
            assertNull(decoders.decodeSlice(file, StripSlice(0, 4), sample = 1))
        } finally {
            FileSystem.SYSTEM.delete(file, mustExist = false)
        }
    }
}
