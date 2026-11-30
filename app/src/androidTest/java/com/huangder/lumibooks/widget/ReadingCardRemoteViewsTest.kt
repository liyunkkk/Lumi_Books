package com.huangder.lumibooks.widget

import android.content.Context
import android.graphics.Color
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.huangder.lumibooks.R
import com.huangder.lumibooks.data.local.model.CoverFlowBookData
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReadingCardRemoteViewsTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private val theme = ReadingCardTheme(false, 90, Color.BLACK, false)
    private val wide = ReadingCardSize(344, 154)
    private val book = CoverFlowBookData("widget-test", "Real title", "", null, .37f)

    @Test fun allThreePreviewsCanBeAppliedAndReapplied() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val parent = FrameLayout(ctx)
            val root = ReadingCardViews.preview(ctx, wide, CardOptions(), theme).apply(ctx, parent)
            for (style in ReadingStyle.entries) {
                val rv = ReadingCardViews.preview(ctx, wide, CardOptions(style), theme)
                rv.reapply(ctx, root)
                assertEquals(ctx.getString(R.string.rw_sample_title), root.findViewById<TextView>(R.id.rw_title).text.toString())
                assertEquals(if (style == ReadingStyle.POSTER) View.VISIBLE else View.GONE, root.findViewById<ImageView>(R.id.rw_poster).visibility)
            }
        }
    }

    @Test fun missingCoverSingleBookDoesNotLeavePosterOrSwitchControls() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val root = ReadingCardViews.preview(ctx, wide, CardOptions(ReadingStyle.POSTER), theme).apply(ctx, FrameLayout(ctx))
            ReadingCardViews.forBook(ctx, 20, book, false, wide, CardOptions(ReadingStyle.POSTER), theme).reapply(ctx, root)
            assertEquals(View.GONE, root.findViewById<View>(R.id.rw_poster).visibility)
            assertEquals(View.GONE, root.findViewById<View>(R.id.rw_next).visibility)
            assertEquals(View.VISIBLE, root.findViewById<View>(R.id.rw_mark).visibility)
            assertEquals(View.GONE, root.findViewById<View>(R.id.rw_location).visibility)
            assertEquals("Real title", root.findViewById<TextView>(R.id.rw_title).text.toString())
        }
    }

    @Test fun compactAndEmptyViewsAreNotSampleCards() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val parent = FrameLayout(ctx)
            val narrow = ReadingCardViews.forBook(ctx, 21, book.copy(readingProgress = Float.NaN), true, ReadingCardSize(180, 110), CardOptions(ReadingStyle.LENS), theme).apply(ctx, parent)
            assertNull(narrow.findViewById<View>(R.id.rw_next))
            assertEquals(ctx.getString(R.string.rw_unknown), narrow.findViewById<TextView>(R.id.rw_percent).text.toString())
            val empty = ReadingCardViews.empty(ctx, 21, theme).apply(ctx, parent)
            assertEquals(ctx.getString(R.string.rw_no_books), empty.findViewById<TextView>(R.id.rw_empty).text.toString())
        }
    }
    @Test fun chapterIndexesAndReadiumPositionsAreNotConfused() {
        assertEquals(ctx.getString(R.string.rw_chapter, 12), ReadingCardViews.location(ctx, """{"type":"lumi_reader_position","chapterIndex":11}"""))
        assertEquals(ctx.getString(R.string.rw_position, 57), ReadingCardViews.location(ctx, """{"locations":{"position":57}}"""))
        assertNull(ReadingCardViews.location(ctx, "not a locator"))
    }
}
