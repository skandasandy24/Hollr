package com.hollr.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import android.provider.ContactsContract
import android.util.LruCache
import java.io.File
import java.lang.ref.SoftReference
import kotlin.math.max

/** A picture being framed, with what Hollr worked out about it. */
class PickedPhoto(val picture: Bitmap, val plain: Plain?, val edge: Int)

/**
 * Caller photos, kept in the app's private storage. Each one is a framed square (what the app and calls show)
 * plus the whole picture next to it, so it can be framed again or shown large.
 */
object Photos {
    private const val SIZE = 800
    private const val FULL = 2000
    private const val FRAMED = "_framed.jpg"
    private val tiles = LruCache<String, Bitmap>(24)

    private fun fullPath(path: String) = path.removeSuffix(".jpg") + "_full.jpg"

    private fun shrink(b: Bitmap, side: Int): Bitmap {
        val k = side.toFloat() / max(b.width, b.height)
        return if (k >= 1f) b else Bitmap.createScaledBitmap(b, (b.width * k).toInt().coerceAtLeast(1), (b.height * k).toInt().coerceAtLeast(1), true)
    }

    /** Puts a see-through picture on white, or on near-black when the picture itself is light. */
    private fun flatten(b: Bitmap): Bitmap {
        if (!b.hasAlpha()) return b
        val t = shrink(b, 160).copy(Bitmap.Config.ARGB_8888, false)
        val px = IntArray(t.width * t.height).also { t.getPixels(it, 0, t.width, 0, 0, t.width, t.height) }
        val solid = px.filter { it ushr 24 > 128 }
        val light = solid.isNotEmpty() && solid.size < px.size * 0.97f &&
            solid.map { (((it shr 16) and 255) * 3 + ((it shr 8) and 255) * 6 + (it and 255)) / 10 }.average() > 190
        return Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888).also {
            Canvas(it).apply { drawColor(if (light) 0xFF19191C.toInt() else 0xFFFFFFFF.toInt()); drawBitmap(b, 0f, 0f, null) }
        }
    }

    private fun study(b: Bitmap): PickedPhoto {
        val t = shrink(b, 200).copy(Bitmap.Config.ARGB_8888, false)
        val w = t.width; val h = t.height
        val px = IntArray(w * h).also { t.getPixels(it, 0, w, 0, 0, w, h) }
        val plain = findPlain(px, w, h)
        // Without a plain background, "Fit" fills the rest with the average colour of the edges.
        val rim = px.filterIndexed { i, _ -> i / w == 0 || i / w == h - 1 || i % w == 0 || i % w == w - 1 }
        fun avg(shift: Int) = rim.map { (it shr shift) and 255 }.average().toInt()
        return PickedPhoto(b, plain, plain?.color ?: ((255 shl 24) or (avg(16) shl 16) or (avg(8) shl 8) or avg(0)))
    }

    private fun render(p: PickedPhoto, f: Framing, side: Int): Bitmap {
        var src = p.picture
        var k = f.scale * side
        while (k < 0.5f && src.width > 2 && src.height > 2) { // halve first, so big shrinks stay smooth
            val half = Bitmap.createScaledBitmap(src, src.width / 2, src.height / 2, true)
            k *= src.width.toFloat() / half.width
            src = half
        }
        val out = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val m = Matrix().apply { setScale(k, k); postTranslate(f.cx * side - src.width * k / 2, f.cy * side - src.height * k / 2) }
        Canvas(out).apply { drawColor(p.edge); drawBitmap(src, m, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)) }
        return out
    }

    /** From the photo picker. */
    fun fromUri(c: Context, uri: Uri): PickedPhoto? = runCatching {
        val bmp = ImageDecoder.decodeBitmap(ImageDecoder.createSource(c.contentResolver, uri)) { d, info, _ ->
            val k = FULL.toFloat() / max(info.size.width, info.size.height)
            if (k < 1f) d.setTargetSize((info.size.width * k).toInt().coerceAtLeast(1), (info.size.height * k).toInt().coerceAtLeast(1))
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        study(flatten(bmp))
    }.getOrNull()

    /** From a picked contact: its name and, if it has one, its photo. */
    fun fromContact(c: Context, contactUri: Uri): Pair<String?, PickedPhoto?> {
        val name = runCatching {
            c.contentResolver.query(contactUri, arrayOf(ContactsContract.Contacts.DISPLAY_NAME), null, null, null)?.use { cur ->
                if (cur.moveToFirst()) cur.getString(0) else null
            }
        }.getOrNull()
        val photo = runCatching {
            ContactsContract.Contacts.openContactPhotoInputStream(c.contentResolver, contactUri, true)
                ?.use { BitmapFactory.decodeStream(it) }?.let { study(flatten(it)) }
        }.getOrNull()
        return name to photo
    }

    /** A saved photo again, to frame it differently. Photos from older versions only have their square. */
    @Synchronized
    fun reopen(path: String): PickedPhoto? {
        last?.get()?.let { (p, photo) -> if (p == path) return photo }
        return (load(fullPath(path)) ?: load(path))?.let(::study)?.also { last = SoftReference(path to it) }
    }

    /** The last whole picture opened: the call previews in Settings all show the same one. */
    private var last: SoftReference<Pair<String, PickedPhoto>>? = null

    /** Saves the framed square and the whole picture; returns the square's path. */
    fun save(c: Context, id: Long, p: PickedPhoto, f: Framing): String? = runCatching {
        val file = File(Storage.dir(c), "photo_${id}_${System.currentTimeMillis()}$FRAMED")
        File(fullPath(file.path)).outputStream().use { shrink(p.picture, FULL).compress(Bitmap.CompressFormat.JPEG, 88, it) }
        file.outputStream().use { render(p, f, SIZE).compress(Bitmap.CompressFormat.JPEG, 92, it) }
        file.path
    }.getOrNull()

    /** The app's own logo as a stand-in photo for previews. */
    fun sample(c: Context): String {
        val f = File(c.cacheDir, "sample.jpg")
        if (!f.exists()) runCatching {
            f.outputStream().use { BitmapFactory.decodeResource(c.resources, R.drawable.brand_icon).compress(Bitmap.CompressFormat.JPEG, 92, it) }
        }
        return f.path
    }

    fun delete(path: String?) {
        if (path == null) return
        File(path).delete()
        File(fullPath(path)).delete()
    }

    fun load(path: String?): Bitmap? = path?.let { p -> runCatching { BitmapFactory.decodeFile(p) }.getOrNull() }

    /** For the square tiles in the app. Logos saved before framing existed get their even space here; the file is left alone. */
    fun tile(path: String?): Bitmap? {
        if (path == null) return null
        tiles.get(path)?.let { return it }
        val b = load(path) ?: return null
        val t = if (path.endsWith(FRAMED)) shrink(b, 400) else study(b).let { p ->
            if (p.plain == null) shrink(b, 400) else render(p, fitFraming(b.width, b.height, p.plain), 400)
        }
        tiles.put(path, t)
        return t
    }
}
