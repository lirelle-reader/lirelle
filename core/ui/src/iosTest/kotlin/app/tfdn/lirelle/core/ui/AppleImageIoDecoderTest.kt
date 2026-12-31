package app.tfdn.lirelle.core.ui

import coil3.BitmapImage
import coil3.PlatformContext
import coil3.decode.ImageSource
import coil3.request.ImageRequest
import coil3.request.Options
import coil3.request.SuccessResult
import coil3.size.Precision
import coil3.size.Scale
import coil3.size.Size
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import okio.Buffer
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import org.jetbrains.skia.Color
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUUID

// Valid 4x4 solid-red RGB AVIF generated with Pillow.
private const val RedAvif4x4Base64 =
    "AAAAIGZ0eXBhdmlmAAAAAGF2aWZtaWYxbWlhZk1BMUIAAADrbWV0YQAAAAAAAAAhaGRscgAAAAAAAAAA" +
        "cGljdAAAAAAAAAAAAAAAAAAAAAAOcGl0bQAAAAAAAQAAAB5pbG9jAAAAAEQAAAEAAQAAAAEAAAETAAAA" +
        "KgAAAChpaW5mAAAAAAABAAAAGmluZmUCAAAAAAEAAGF2MDFDb2xvcgAAAABqaXBycAAAAEtpcGNvAAAA" +
        "FGlzcGUAAAAAAAAABAAAAAQAAAAQcGl4aQAAAAADCAgIAAAADGF2MUOBAAwAAAAAE2NvbHJuY2x4AAEA" +
        "DQAGgAAAABdpcG1hAAAAAAAAAAEAAQQBAoMEAAAAMm1kYXQSAAoIGAR9ogIaDQgyHBTHh4ZlAgggnlAA" +
        "AABIWtlc1jIgMQsbXgqRN4A="

private const val RedThreshold = 200
private const val LowChannelThreshold = 40
private const val LargePngWidth = 64
private const val LargePngHeight = 32
private const val BytesPerPixel = 4

class AppleImageIoDecoderTest {

    private val context = PlatformContext.INSTANCE
    private val avifBytes = Base64.decode(RedAvif4x4Base64)

    private fun writeTempFile(name: String, bytes: ByteArray): Path {
        val dir = NSTemporaryDirectory().toPath() / "lirelle-imageio-test-${NSUUID().UUIDString}"
        FileSystem.SYSTEM.createDirectories(dir)
        val file = dir / name
        FileSystem.SYSTEM.write(file) { write(bytes) }
        return file
    }

    private fun createSolidPng(width: Int, height: Int): ByteArray {
        val pixels = ByteArray(width * height * BytesPerPixel)
        for (i in 0 until width * height) {
            val offset = i * BytesPerPixel
            pixels[offset] = 0x20
            pixels[offset + 1] = 0x60
            pixels[offset + 2] = 0xE0.toByte()
            pixels[offset + 3] = 0xFF.toByte()
        }
        val info = ImageInfo(
            width = width,
            height = height,
            colorType = ColorType.RGBA_8888,
            alphaType = ColorAlphaType.PREMUL,
        )
        return checkNotNull(
            Image.makeRaster(info, pixels, width * BytesPerPixel).encodeToData(EncodedImageFormat.PNG),
        ).bytes
    }

    @Test
    fun decodesAvifFromFile() = runTest {
        val file = writeTempFile("cover.avif", avifBytes)
        try {
            val source = ImageSource(file, FileSystem.SYSTEM)
            val result = assertNotNull(AppleImageIoDecoder(source, Options(context)).decode())
            assertEquals(4, result.image.width)
            assertEquals(4, result.image.height)
            assertFalse(result.isSampled)
            val bitmap = assertIs<BitmapImage>(result.image).bitmap
            val pixel = bitmap.getColor(2, 2)
            assertTrue(Color.getR(pixel) > RedThreshold, "Expected red > $RedThreshold, got ${Color.getR(pixel)}")
            assertTrue(Color.getG(pixel) < LowChannelThreshold, "Expected green < $LowChannelThreshold")
            assertTrue(Color.getB(pixel) < LowChannelThreshold, "Expected blue < $LowChannelThreshold")
        } finally {
            FileSystem.SYSTEM.delete(file, mustExist = false)
            file.parent?.let { FileSystem.SYSTEM.delete(it, mustExist = false) }
        }
    }

    @Test
    fun decodesAvifFromBufferedSource() = runTest {
        val source = ImageSource(Buffer().write(avifBytes), FileSystem.SYSTEM)
        val result = assertNotNull(AppleImageIoDecoder(source, Options(context)).decode())
        assertEquals(4, result.image.width)
        assertEquals(4, result.image.height)
        assertFalse(result.isSampled)
    }

    @Test
    fun downsamplesLargeImageToRequestedSize() = runTest {
        val pngBytes = createSolidPng(LargePngWidth, LargePngHeight)
        val options = Options(
            context = context,
            size = Size(16, 16),
            scale = Scale.FIT,
            precision = Precision.INEXACT,
        )
        val source = ImageSource(Buffer().write(pngBytes), FileSystem.SYSTEM)
        val result = assertNotNull(AppleImageIoDecoder(source, options).decode())
        assertEquals(16, result.image.width)
        assertEquals(8, result.image.height)
        assertTrue(result.isSampled)
    }

    @Test
    fun inexactPrecisionDoesNotUpscale() = runTest {
        val options = Options(
            context = context,
            size = Size(64, 64),
            scale = Scale.FIT,
            precision = Precision.INEXACT,
        )
        val source = ImageSource(Buffer().write(avifBytes), FileSystem.SYSTEM)
        val result = assertNotNull(AppleImageIoDecoder(source, options).decode())
        assertEquals(4, result.image.width)
        assertEquals(4, result.image.height)
        assertFalse(result.isSampled)
    }

    @Test
    fun returnsNullWithoutConsumingSourceOnInvalidBytes() = runTest {
        val invalid = "not an image"
        val source = ImageSource(Buffer().write(invalid.encodeToByteArray()), FileSystem.SYSTEM)
        val result = AppleImageIoDecoder(source, Options(context)).decode()
        assertNull(result)
        assertEquals(invalid, source.source().readUtf8())
    }

    @Test
    fun singletonImageLoaderDecodesAvifFile() = runTest {
        val file = writeTempFile("singleton.avif", avifBytes)
        val loader = newIosSingletonImageLoader(context)
        try {
            val request = ImageRequest.Builder(context)
                .data(file)
                .build()
            val result = assertIs<SuccessResult>(loader.execute(request))
            assertEquals(4, result.image.width)
            assertEquals(4, result.image.height)
        } finally {
            loader.shutdown()
            FileSystem.SYSTEM.delete(file, mustExist = false)
            file.parent?.let { FileSystem.SYSTEM.delete(it, mustExist = false) }
        }
    }
}
