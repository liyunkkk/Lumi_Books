package com.huangder.lumibooks.widget

import android.content.Context
import android.graphics.*
import android.net.Uri
import android.util.LruCache
import coil.annotation.ExperimentalCoilApi
import coil.imageLoader
import com.huangder.lumibooks.R
import com.huangder.lumibooks.data.local.model.CoverFlowBookData
import java.io.File
import java.security.MessageDigest
import kotlin.math.*

internal enum class CoverTreatment { BOOK, POSTER, STRIP, LENS }

/** Only the cover is rasterized. No wallpaper capture, network fetch, timer or bitmap of the text. */
internal object ReadingWidgetArt {
    private data class Key(val book: String, val path: String, val changed: Long, val bytes: Long, val mode: CoverTreatment, val size: BitmapDimensions)
    private val cache = object : LruCache<Key, Bitmap>(4 * 1024 * 1024) {
        override fun sizeOf(key: Key, value: Bitmap): Int = value.allocationByteCount.coerceAtLeast(1)
    }

    fun dimensions(context: Context, card: ReadingCardSize, mode: CoverTreatment): BitmapDimensions {
        val density = context.resources.displayMetrics.density.coerceIn(1f, 2.5f)
        val (w, h) = when (mode) {
            CoverTreatment.POSTER -> card.width to card.height
            CoverTreatment.STRIP -> (card.width - 24).coerceAtLeast(32) to 28
            CoverTreatment.LENS -> 120 to 142
            CoverTreatment.BOOK -> 88 to 126
        }
        val dm = context.resources.displayMetrics
        // Both orientation variants combined stay inside the widget's bitmap budget.
        val limit = (WidgetBitmapBudget.maxBitmapPixels(dm.widthPixels, dm.heightPixels) / 2L).coerceIn(1L, 140_000L)
        return WidgetBitmapBudget.constrain((w * density).roundToInt(), (h * density).roundToInt(), limit)
    }

    @OptIn(ExperimentalCoilApi::class)
    fun load(context: Context, book: CoverFlowBookData, mode: CoverTreatment, size: BitmapDimensions): Bitmap? {
        val path = book.coverPath?.takeIf { it.isNotBlank() } ?: return null
        fun read(file: File): Bitmap? {
            if (!file.isFile) return null
            val key = Key(book.bookId, file.absolutePath, file.lastModified(), file.length(), mode, size)
            cache.get(key)?.let { return it }
            val source = decodeWidgetCover(file.absolutePath, max(size.width, size.height)) ?: return null
            return try { draw(source, mode, size).also { cache.put(key, it) } } finally { source.recycle() }
        }
        return try {
            when {
                path.startsWith("https://", true) || path.startsWith("http://", true) -> {
                    // Prefer the reader's existing Coil disk snapshot. Legacy widget cache is read-only too.
                    context.imageLoader.diskCache?.openSnapshot(path)?.use { snapshot -> read(snapshot.data.toFile()) }
                        ?: read(File(context.filesDir, "widget_covers/${legacyKey(path)}.img"))
                }
                path.startsWith("file://") -> Uri.parse(path).path?.let { read(File(it)) }
                File(path).isAbsolute -> read(File(path))
                else -> null
            }
        } catch (_: Exception) { null }
    }

    private fun legacyKey(url: String): String = MessageDigest.getInstance("MD5").digest(url.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }

    fun sample(context: Context, mode: CoverTreatment, size: BitmapDimensions): Bitmap {
        val source = Bitmap.createBitmap(180, 264, Bitmap.Config.ARGB_8888)
        return try {
            context.getDrawable(R.drawable.rw_sample_cover)?.mutate()?.run {
                setBounds(0, 0, source.width, source.height); draw(Canvas(source))
            }
            draw(source, mode, size)
        } finally { source.recycle() }
    }

    private fun draw(source: Bitmap, mode: CoverTreatment, size: BitmapDimensions): Bitmap {
        val out = Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888)
        // Avoid host-density rescaling; dimensions were explicitly budgeted for this instance.
        out.density = Bitmap.DENSITY_NONE
        val canvas = Canvas(out)
        val w = out.width.toFloat(); val h = out.height.toFloat()
        val lens = mode == CoverTreatment.LENS
        val cover = if (lens) RectF(w * .09f, h * .055f, w * .84f, h * .945f) else RectF(0f, 0f, w, h)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val shader = BitmapShader(source, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        val scale = max(cover.width() / source.width, cover.height() / source.height)
        shader.setLocalMatrix(Matrix().apply {
            setScale(scale, scale)
            postTranslate(cover.centerX() - source.width * scale / 2, cover.centerY() - source.height * scale / 2)
        })
        canvas.save()
        if (lens) {
            canvas.rotate(-5.5f, cover.centerX(), cover.centerY())
            val edge = RectF(cover).apply { offset(w * .018f, h * .011f) }
            paint.color = 0xffdeceb7.toInt(); canvas.drawRoundRect(edge, w * .035f, w * .035f, paint)
        }
        val radius = if (mode == CoverTreatment.POSTER) 0f else w * .04f
        paint.color = Color.WHITE; paint.shader = shader
        canvas.drawRoundRect(cover, radius, radius, paint); paint.shader = null
        if (lens || mode == CoverTreatment.BOOK) {
            paint.color = 0x50455047; paint.strokeWidth = max(1f, w * .008f)
            canvas.drawLine(cover.left + w * .045f, cover.top + radius, cover.left + w * .045f, cover.bottom - radius, paint)
        }
        canvas.restore()
        if (lens) refractCover(out)
        return out
    }

    /** A radial inverse map keeps the sample continuous at the lens boundary. Only a small patch is copied. */
    private fun refractCover(out: Bitmap) {
        val w = out.width; val h = out.height
        if (w < 12 || h < 12) return
        val radius = min(w * .295f, h * .258f)
        val cx = w * .65f; val cy = h * .59f
        val left = max(0, floor(cx - radius - 2).toInt()); val top = max(0, floor(cy - radius - 2).toInt())
        val pw = min(w - left, ceil(2 * radius + 5).toInt()); val ph = min(h - top, ceil(2 * radius + 5).toInt())
        val pixels = IntArray(pw * ph); out.getPixels(pixels, 0, pw, left, top, pw, ph)
        val lens = pixels.copyOf()
        for (y in 0 until ph) for (x in 0 until pw) {
            val dx = left + x + .5f - cx; val dy = top + y + .5f - cy
            val rr = (dx * dx + dy * dy) / (radius * radius)
            if (rr >= 1f) continue
            val factor = 1f - .39f * sqrt(1f - rr)
            val sx = (cx - left + dx * factor - .5f).roundToInt().coerceIn(0, pw - 1)
            val sy = (cy - top + dy * factor - .5f).roundToInt().coerceIn(0, ph - 1)
            lens[y * pw + x] = pixels[sy * pw + sx]
        }
        out.setPixels(lens, 0, pw, left, top, pw, ph)
        val c = Canvas(out); val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = RadialGradient(cx, cy, radius, intArrayOf(0x08dffffa, 0x05dffffa, 0x50243e4b, 0xaae0faf5.toInt()), floatArrayOf(0f, .78f, .94f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, radius, p); p.shader = null
        val box = RectF(cx - radius, cy - radius, cx + radius, cy + radius)
        p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND
        p.strokeWidth = max(1f, radius * .045f); p.color = 0xeef8fffd.toInt(); c.drawArc(box, 204f, 64f, false, p)
        box.inset(radius * .055f, radius * .055f); p.strokeWidth *= .7f; p.color = 0xc4baf7eb.toInt(); c.drawArc(box, 20f, 57f, false, p)
    }
}
