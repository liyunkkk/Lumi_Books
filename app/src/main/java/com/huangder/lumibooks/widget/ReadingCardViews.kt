package com.huangder.lumibooks.widget

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.core.graphics.ColorUtils
import com.huangder.lumibooks.R
import com.huangder.lumibooks.data.local.DataStoreManager
import com.huangder.lumibooks.data.local.model.CoverFlowBookData
import com.huangder.lumibooks.domain.model.parseAppAccentArgb
import kotlinx.coroutines.flow.first
import org.json.JSONObject
import kotlin.math.roundToInt

internal data class ReadingCardTheme(val dark: Boolean, val opacity: Int, val accent: Int, val eInk: Boolean) {
    val paper get() = if (dark) 0xff233832.toInt() else 0xfffffbf2.toInt()
    val glass get() = if (dark) 0xff203a47.toInt() else 0xffe9f4f1.toInt()
    val ink get() = if (dark) 0xfff7f7e9.toInt() else 0xff213930.toInt()
    val secondary get() = if (dark) 0xffcedbd3.toInt() else 0xff465b53.toInt()
    val accentInk: Int get() = ColorUtils.setAlphaComponent(accent, 255).let { opaque ->
        if (ColorUtils.calculateContrast(opaque, paper) >= 4.5) opaque
        else if (dark) 0xffb7e7d4.toInt() else 0xff205c4d.toInt()
    }
    companion object {
        suspend fun read(context: Context, settings: DataStoreManager): ReadingCardTheme {
            val systemDark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
            val dark = when (settings.widgetThemeMode.first()) {
                "dark" -> true
                "light" -> false
                else -> when (settings.darkMode.first()) { "dark" -> true; "light" -> false; else -> systemDark }
            }
            val accent = parseAppAccentArgb(settings.appAccentColor.first())
            return ReadingCardTheme(dark, settings.widgetBackgroundOpacity.first().coerceIn(0, 100), accent, settings.eInkModeEnabled.first())
        }
    }
}

internal object ReadingCardViews {
    fun empty(ctx: Context, id: Int, theme: ReadingCardTheme) = RemoteViews(ctx.packageName, R.layout.widget_reading_empty).apply {
        val message = ctx.getString(R.string.rw_no_books)
        setInt(R.id.rw_plate, "setBackgroundColor", theme.paper)
        setTextColor(R.id.rw_empty, theme.ink); setTextViewText(R.id.rw_empty, message)
        setContentDescription(R.id.rw_root, message)
        setOnClickPendingIntent(R.id.rw_root, openBookshelfPendingIntent(ctx, id))
    }

    fun forBook(ctx: Context, id: Int, book: CoverFlowBookData, cycling: Boolean, size: ReadingCardSize, options: CardOptions, theme: ReadingCardTheme): RemoteViews =
        create(ctx, id, book, cycling, size, options, theme, sample = false)

    fun preview(ctx: Context, size: ReadingCardSize, options: CardOptions, theme: ReadingCardTheme): RemoteViews {
        val example = CoverFlowBookData("preview", ctx.getString(R.string.rw_sample_title), "", null, .37f)
        return create(ctx, null, example, true, size, options, theme, sample = true)
    }

    private fun create(ctx: Context, id: Int?, book: CoverFlowBookData, cycling: Boolean, size: ReadingCardSize, options: CardOptions, theme: ReadingCardTheme, sample: Boolean): RemoteViews {
        val font = ctx.resources.configuration.fontScale
        val compact = size.compact(font); val short = size.short(font)
        val solid = options.readable || theme.eInk
        val mode = when {
            compact -> CoverTreatment.STRIP
            options.style == ReadingStyle.POSTER -> CoverTreatment.POSTER
            options.style == ReadingStyle.LENS && !solid -> CoverTreatment.LENS
            else -> CoverTreatment.BOOK
        }
        val dimensions = ReadingWidgetArt.dimensions(ctx, size, mode)
        val image: Bitmap? = if (compact && short) null else if (sample) ReadingWidgetArt.sample(ctx, mode, dimensions)
            else ReadingWidgetArt.load(ctx, book, mode, dimensions)
        val poster = mode == CoverTreatment.POSTER && image != null
        val lens = mode == CoverTreatment.LENS && image != null
        val next = !compact && cycling
        val percent = ReadingWidgetPolicy.percent(book.readingProgress)
        val title = book.title.ifBlank { ctx.getString(R.string.rw_untitled) }
        val loc = if (sample) ctx.getString(R.string.rw_sample_location) else location(ctx, book.locatorJson)
        val start = when (percent) {
            0 -> if (book.locatorJson.isNullOrBlank()) R.string.rw_begin else R.string.continue_reading
            100 -> R.string.rw_reopen // Opens the stored locator; do not silently reset progress.
            else -> R.string.continue_reading
        }
        val action = ctx.getString(start)
        val value = percent?.let { ctx.getString(R.string.widget_reading_progress_percent, it) } ?: ctx.getString(R.string.rw_unknown)
        fun dp(n: Int) = (n * ctx.resources.displayMetrics.density).roundToInt()
        return RemoteViews(ctx.packageName, if (compact) R.layout.widget_reading_compact else R.layout.widget_reading_wide).apply {
            fun visible(view: Int, yes: Boolean) = setViewVisibility(view, if (yes) View.VISIBLE else View.GONE)
            val base = if (lens) theme.glass else theme.paper
            val alpha = if (solid) 255 else ((if (lens) 146 else 255) * theme.opacity / 100)
            setInt(R.id.rw_plate, "setBackgroundColor", ColorUtils.setAlphaComponent(base, alpha))
            val veil = when {
                poster && solid -> if (theme.dark) R.drawable.rw_poster_solid_dark else R.drawable.rw_poster_solid_light
                poster -> if (theme.dark) R.drawable.rw_poster_dark else R.drawable.rw_poster_light
                lens -> if (theme.dark) R.drawable.rw_glass_dark else R.drawable.rw_glass_light
                !solid && theme.opacity < 85 -> if (theme.dark) R.drawable.rw_paper_dark else R.drawable.rw_paper_light
                else -> 0
            }
            setImageViewResource(R.id.rw_veil, veil)
            if (!compact) {
                visible(R.id.rw_media, !poster); visible(R.id.rw_poster, poster); visible(R.id.rw_end_space, poster)
                if (poster && image != null) setImageViewBitmap(R.id.rw_poster, image) else setImageViewResource(R.id.rw_poster, 0)
                visible(R.id.rw_mark, image == null); setTextViewText(R.id.rw_mark, String(Character.toChars(title.codePointAt(0))))
                val endPadding = if (next && !poster) 43 else 2
                setViewPadding(R.id.rw_copy, dp(if (poster) 4 else 9), 0, dp(endPadding), 0)
                visible(R.id.rw_next, next)
                setInt(R.id.rw_next_label, "setBackgroundResource", if (theme.dark) R.drawable.rw_next_dark else R.drawable.rw_next_light)
                setTextViewText(R.id.rw_next_label, ctx.getString(R.string.rw_next)); setTextColor(R.id.rw_next_label, theme.ink)
                setContentDescription(R.id.rw_next, ctx.getString(R.string.rw_next))
                if (id != null && next) setOnClickPendingIntent(R.id.rw_next, coverFlowActionPendingIntent(ctx, id, CoverFlowWidgetProvider.ACTION_NEXT))
            }
            if (!poster && image != null) setImageViewBitmap(R.id.rw_art, image) else setImageViewResource(R.id.rw_art, 0)
            visible(R.id.rw_art, !poster && image != null)
            visible(R.id.rw_kicker, !short && !compact)
            visible(R.id.rw_location, loc != null && !(font >= 1.5f && short))
            visible(R.id.rw_action, !short && (!compact || image == null))
            setViewPadding(R.id.rw_inner, dp(12), dp(if (short) 5 else 9), dp(12), dp(if (short) 5 else 9))
            setTextViewText(R.id.rw_kicker, ctx.getString(R.string.rw_kicker)); setTextColor(R.id.rw_kicker, theme.accentInk)
            setTextViewText(R.id.rw_title, title); setTextColor(R.id.rw_title, theme.ink)
            setInt(R.id.rw_title, "setMaxLines", if (compact || short) 1 else 2)
            setTextViewTextSize(R.id.rw_title, TypedValue.COMPLEX_UNIT_SP, if (compact || short) 17f else if (poster) 22f else 20f)
            setTextViewText(R.id.rw_location, loc.orEmpty()); setTextColor(R.id.rw_location, theme.secondary)
            setTextViewText(R.id.rw_percent, value); setTextColor(R.id.rw_percent, theme.secondary)
            visible(R.id.rw_progress, percent != null); setProgressBar(R.id.rw_progress, 100, percent ?: 0, false)
            setTextViewText(R.id.rw_action, "$action  →"); setTextColor(R.id.rw_action, theme.accentInk)
            setContentDescription(R.id.rw_root, listOfNotNull(title, loc, value, action).joinToString(" · "))
            if (id != null) setOnClickPendingIntent(R.id.rw_root, openBookPendingIntent(ctx, id, book.bookId))
        }
    }

    internal fun location(ctx: Context, raw: String?): String? {
        if (raw.isNullOrBlank() || raw.length > 65_536) return null
        return runCatching {
            val root = JSONObject(raw)
            listOf("title", "chapterTitle").firstNotNullOfOrNull { key ->
                (root.opt(key) as? String)?.trim()?.takeIf(String::isNotEmpty)?.take(160)
            } ?: if (root.optString("type") == "lumi_reader_position") {
                root.optInt("chapterIndex", -1).takeIf { it in 0 until Int.MAX_VALUE }?.let { ctx.getString(R.string.rw_chapter, it + 1) }
            } else {
                root.optJSONObject("locations")?.optInt("position", -1)?.takeIf { it > 0 }?.let { ctx.getString(R.string.rw_position, it) }
            }
        }.getOrNull()
    }
}
