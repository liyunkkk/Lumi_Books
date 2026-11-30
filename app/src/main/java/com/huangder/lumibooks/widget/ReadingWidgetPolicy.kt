package com.huangder.lumibooks.widget

import kotlin.math.roundToInt

/** Persistent IDs, not enum ordinals. Compact is a size fallback, not a fourth option. */
internal enum class ReadingStyle(val key: String) {
    PAGE("page"), POSTER("poster"), LENS("lens");
    companion object {
        fun decode(key: String?) = entries.firstOrNull { it.key == key } ?: PAGE
    }
}

internal data class ReadingCardSize(val width: Int, val height: Int) {
    fun compact(fontScale: Float) = width < 260 || (fontScale >= 1.4f && width < 310)
    fun short(fontScale: Float) = height < (135f * fontScale.coerceIn(1f, 1.6f))
}

internal data class CardSelection(val shown: String?, val pinned: String?)

internal object ReadingWidgetPolicy {
    /** Untouched cards follow the newest. Explicit choices survive list reordering. */
    fun select(ids: List<String>, pinned: String?, legacyIndex: Int?, step: Int = 0, target: Int? = null, legacyIds: List<String> = ids): CardSelection {
        if (ids.isEmpty()) return CardSelection(null, pinned)
        val previous = pinned?.takeIf { it in ids }
            ?: legacyIndex?.takeIf { it > 0 && pinned == null && legacyIds.isNotEmpty() }
                ?.let { legacyIds.getOrNull(it.coerceAtMost(legacyIds.lastIndex)) }?.takeIf { it in ids }
        val current = previous?.let(ids::indexOf) ?: 0
        val active = when {
            target != null -> ids[target.coerceIn(ids.indices)]
            step != 0 && ids.size > 1 -> ids[Math.floorMod(current + step, ids.size)]
            else -> previous
        }
        return CardSelection(active ?: ids.first(), active)
    }

    /** Do not label an unfinished book 100% merely because rounding reaches 100. */
    fun percent(progress: Float): Int? = when {
        !progress.isFinite() || progress !in 0f..1f -> null
        progress == 0f -> 0
        progress == 1f -> 100
        else -> (progress * 100).roundToInt().coerceIn(1, 99)
    }
}
