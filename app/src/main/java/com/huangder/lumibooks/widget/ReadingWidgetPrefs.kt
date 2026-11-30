package com.huangder.lumibooks.widget

import android.content.Context

internal data class CardOptions(val style: ReadingStyle = ReadingStyle.PAGE, val readable: Boolean = false)

internal class ReadingWidgetPrefs(context: Context) {
    private val keys = listOf("book", "index", "style", "solid")
    // Keep the old prefs file so an existing instance can migrate its selection in place.
    private val prefs = context.applicationContext.getSharedPreferences("cover_flow_widget_prefs", Context.MODE_PRIVATE)
    fun options(id: Int) = CardOptions(ReadingStyle.decode(prefs.getString("style_$id", null)), prefs.getBoolean("solid_$id", false))
    fun save(id: Int, value: CardOptions) {
        prefs.edit().putString("style_$id", value.style.key).putBoolean("solid_$id", value.readable).apply()
    }
    fun needsLegacyIds(id: Int) = !prefs.contains("book_$id") && prefs.getInt("index_$id", 0) > 0

    fun select(id: Int, ids: List<String>, step: Int, target: Int?, legacyIds: List<String>): String? {
        val saved = prefs.getString("book_$id", null)
        val old = if (prefs.contains("index_$id")) prefs.getInt("index_$id", 0) else null
        val selection = ReadingWidgetPolicy.select(ids, saved, old, step, target, legacyIds)
        if (selection.shown != null && (old != null || selection.pinned != saved)) {
            prefs.edit().remove("index_$id").putString("book_$id", selection.pinned).apply()
        }
        return selection.shown
    }
    fun remove(ids: IntArray) {
        val e = prefs.edit()
        ids.forEach { id -> keys.forEach { key -> e.remove("${key}_$id") } }
        e.apply()
    }
    fun restore(oldIds: IntArray, newIds: IntArray) {
        val old = prefs.all
        val e = prefs.edit()
        (oldIds.toList() + newIds.toList()).distinct().forEach { id -> keys.forEach { key -> e.remove("${key}_$id") } }
        oldIds.zip(newIds).forEach { (from, to) ->
            for (key in keys) {
                when (val value = old["${key}_$from"]) {
                    is String -> e.putString("${key}_$to", value)
                    is Boolean -> e.putBoolean("${key}_$to", value)
                    is Int -> e.putInt("${key}_$to", value)
                }
            }
        }
        e.apply()
    }
}
