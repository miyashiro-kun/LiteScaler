package io.github.liteupscale

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.provider.MediaStore
import java.io.File

object Native {
    init { System.loadLibrary("upscale") }
    external fun load(param: String, bin: String): Boolean
    external fun run(pixels: IntArray, w: Int, h: Int): IntArray?
}

const val MAX_PIXELS = 1_500_000

/** Decodes the image, shrinking it if it is too large for phone memory. */
fun decode(c: Context, uri: Uri): Bitmap =
    ImageDecoder.decodeBitmap(ImageDecoder.createSource(c.contentResolver, uri)) { d, info, _ ->
        d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val n = info.size.width.toLong() * info.size.height
        if (n > MAX_PIXELS) {
            val s = Math.sqrt(MAX_PIXELS.toDouble() / n)
            d.setTargetSize((info.size.width * s).toInt(), (info.size.height * s).toInt())
        }
    }.copy(Bitmap.Config.ARGB_8888, false)

fun upscale(c: Context, src: Bitmap, model: String, progress: (Float) -> Unit): Bitmap {
    val (param, bin) = listOf("param", "bin").map { ext ->
        File(c.filesDir, "$model.$ext").also { f ->
            c.assets.open(f.name).use { i -> f.outputStream().use { i.copyTo(it) } }
        }.path
    }
    check(Native.load(param, bin)) { "Could not load the model" }
    val tile = 96
    val pad = 10
    val out = Bitmap.createBitmap(src.width * 4, src.height * 4, Bitmap.Config.ARGB_8888)
    val cols = (src.width + tile - 1) / tile
    val rows = (src.height + tile - 1) / tile
    for (row in 0 until rows) for (col in 0 until cols) {
        val x = col * tile
        val y = row * tile
        // Overlap neighbouring tiles to hide seams.
        val l = maxOf(x - pad, 0)
        val t = maxOf(y - pad, 0)
        val w = minOf(x + tile + pad, src.width) - l
        val h = minOf(y + tile + pad, src.height) - t
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, l, t, w, h)
        val res = checkNotNull(Native.run(px, w, h)) { "Upscaling failed on this device" }
        out.setPixels(res, (y - t) * 4 * w * 4 + (x - l) * 4, w * 4, x * 4, y * 4,
            minOf(tile, src.width - x) * 4, minOf(tile, src.height - y) * 4)
        progress((row * cols + col + 1f) / (rows * cols))
    }
    return out
}

fun save(c: Context, b: Bitmap) {
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, "upscaled_${System.currentTimeMillis()}.png")
        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
        put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/LiteUpscale")
    }
    val uri = checkNotNull(c.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values))
    checkNotNull(c.contentResolver.openOutputStream(uri)).use { check(b.compress(Bitmap.CompressFormat.PNG, 100, it)) }
}
