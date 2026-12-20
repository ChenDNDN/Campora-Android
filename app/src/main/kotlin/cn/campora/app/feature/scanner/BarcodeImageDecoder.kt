package cn.campora.app.feature.scanner

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.content.Context
import android.net.Uri
import com.google.zxing.PlanarYUVLuminanceSource

/** Bounded local image decoding: no uploads, no broad storage permission. */
internal fun decodeImageBarcode(context:Context,uri:Uri):List<String>? {
    val image = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val ratio = minOf(1f, 2560f / maxOf(info.size.width, info.size.height))
        decoder.setTargetSize((info.size.width * ratio).toInt().coerceAtLeast(1),
            (info.size.height * ratio).toInt().coerceAtLeast(1))
    }
    try {
        val reader = NativeScanReader.create()
        if (image.config == Bitmap.Config.ARGB_8888 && !image.hasAlpha()) {
            reader?.scanImage { read(image, detailed = true) }?.let { return it }
        }
        val width = image.width
        val height = image.height
        val pixels = IntArray(width)
        val luma = ByteArray(width * height)
        for (row in 0 until height) {
            image.getPixels(pixels, 0, width, 0, row, width, 1)
            for (x in 0 until width) luma[row * width + x] = ScanCodes.onWhite(pixels[x])
        }
        val source = PlanarYUVLuminanceSource(luma, width, height, 0, 0, width, height, false)
        val enhanced = ScanCodes.enhance(source)
        if (image.hasAlpha() || image.config != Bitmap.Config.ARGB_8888 || enhanced !== source) {
            reader?.scanImage { read(enhanced, detailed = true) }?.let { return it }
        }
        val found = ScanCodes.photo(enhanced)
        if (found.isNotEmpty()) return found
        // One perpendicular pass also covers vertical bars. No rotated ARGB bitmap.
        val rotated = ByteArray(luma.size)
        for (y in 0 until height) for (x in 0 until width) {
            rotated[x * height + height - 1 - y] = luma[y * width + x]
        }
        return ScanCodes.photo(PlanarYUVLuminanceSource(rotated, height, width, 0, 0, height, width, false))
            .ifEmpty { null }
    } finally {
        image.recycle()
    }
}

private inline fun NativeScanReader.scanImage(block: NativeScanReader.() -> List<com.google.zxing.Result>): List<String>? =
    try {
        block().map { it.text }.ifEmpty { null }
    } catch (_: RuntimeException) {
        null
    } catch (_: LinkageError) {
        null
    }
