package com.huangder.lumibooks.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.RemoteViews
import com.huangder.lumibooks.util.LocaleHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Keep the original component name and PendingIntent actions: existing launcher placements survive upgrades. */
class CoverFlowWidgetProvider : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        when (intent.action) {
            ACTION_REFRESH, Intent.ACTION_MY_PACKAGE_REPLACED -> update(context, if (id > 0) intArrayOf(id) else widgetIds(context, javaClass))
            ACTION_PREV, ACTION_NEXT -> if (id > 0) update(context, intArrayOf(id), step = if (intent.action == ACTION_NEXT) 1 else -1)
            ACTION_SELECT -> {
                val target = intent.getIntExtra(EXTRA_TARGET_INDEX, -1)
                if (id > 0 && target >= 0) update(context, intArrayOf(id), target = target)
            }
            else -> super.onReceive(context, intent)
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) = update(context, appWidgetIds)
    override fun onAppWidgetOptionsChanged(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle?) = update(context, intArrayOf(appWidgetId))
    override fun onDeleted(context: Context, appWidgetIds: IntArray) = ReadingWidgetPrefs(context).remove(appWidgetIds)
    override fun onRestored(context: Context, oldWidgetIds: IntArray, newWidgetIds: IntArray) = ReadingWidgetPrefs(context).restore(oldWidgetIds, newWidgetIds)

    private fun update(context: Context, ids: IntArray, step: Int = 0, target: Int? = null) {
        if (ids.isEmpty()) return
        val app = context.applicationContext
        runWidgetUpdate("ReadingCard") {
            // Serialize re-render and cycle; concurrent DB/host updates must not lose taps or publish stale bitmaps.
            renderLock.withLock {
                val manager = AppWidgetManager.getInstance(app)
                val owned = manager.getAppWidgetIds(ComponentName(app, CoverFlowWidgetProvider::class.java)).toSet()
                val active = ids.filter { it in owned }.distinct()
                if (active.isEmpty()) return@withLock
                val entry = app.widgetDataEntryPoint(); val books = entry.bookDao().getRecentCoverFlowBooks()
                val bookIds = books.map { it.bookId }; val prefs = ReadingWidgetPrefs(app)
                val legacyIds = if (active.any(prefs::needsLegacyIds)) entry.bookDao().legacyCoverFlowIds() else emptyList()
                val ctx = LocaleHelper.applyLanguage(app); val theme = ReadingCardTheme.read(ctx, entry.dataStoreManager())
                for (id in active) {
                    try {
                        val selection = prefs.select(id, bookIds, step, target, legacyIds)
                        val book = books.firstOrNull { it.bookId == selection }
                        val views = if (book == null) ReadingCardViews.empty(ctx, id, theme) else {
                            val options = prefs.options(id); val bounds = manager.getAppWidgetOptions(id)
                            fun dim(key: String, fallback: Int): Int = bounds.getInt(key).takeIf { it > 0 }?.coerceIn(48, 800) ?: fallback
                            val port = ReadingCardSize(dim(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 320), dim(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 148))
                            val land = ReadingCardSize(dim(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, port.width), dim(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, port.height))
                            fun view(size: ReadingCardSize) = ReadingCardViews.forBook(ctx, id, book, books.size > 1, size, options, theme)
                            val pv = view(port)
                            if (land == port) pv else RemoteViews(view(land), pv)
                        }
                        manager.updateAppWidget(id, views)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        // One removed host or rejected view must not block the other home-screen cards.
                        WidgetDiagnostics.log("reading_card_update_failed", mapOf("widgetId" to id, "errorType" to e.javaClass.simpleName))
                    }
                }
            }
        }
    }

    companion object {
        private val renderLock = Mutex()
        const val ACTION_REFRESH = "com.huangder.lumibooks.widget.action.REFRESH_COVER_FLOW"
        const val ACTION_PREV = "com.huangder.lumibooks.widget.action.COVER_FLOW_PREV"
        const val ACTION_NEXT = "com.huangder.lumibooks.widget.action.COVER_FLOW_NEXT"
        const val ACTION_SELECT = "com.huangder.lumibooks.widget.action.COVER_FLOW_SELECT"
        const val EXTRA_TARGET_INDEX = "extra_target_index"

        fun requestUpdate(context: Context) = requestUpdate(context, AppWidgetManager.INVALID_APPWIDGET_ID)
        internal fun requestUpdate(context: Context, id: Int) {
            val ids = widgetIds(context, CoverFlowWidgetProvider::class.java)
            if (ids.isEmpty() || (id > 0 && id !in ids)) return
            context.sendBroadcast(Intent(context, CoverFlowWidgetProvider::class.java).setAction(ACTION_REFRESH).apply {
                if (id > 0) putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            })
        }
    }
}
