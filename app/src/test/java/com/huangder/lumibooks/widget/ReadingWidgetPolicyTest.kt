package com.huangder.lumibooks.widget

import org.junit.Assert.*
import org.junit.Test

class ReadingWidgetPolicyTest {
    private val abc = listOf("a", "b", "c")
    @Test fun onlyThreeSavedStylesWithSafeDefault() {
        assertEquals(listOf("page", "poster", "lens"), ReadingStyle.entries.map { it.key })
        assertEquals(ReadingStyle.PAGE, ReadingStyle.decode("unsupported"))
    }
    @Test fun untouchedWidgetFollowsRecentBook() {
        assertEquals(CardSelection("a", null), ReadingWidgetPolicy.select(abc, null, 0))
        assertEquals(CardSelection("c", null), ReadingWidgetPolicy.select(abc.reversed(), null, null))
    }
    @Test fun explicitSelectionIsStableAcrossReordersAndFallsBackWhenRemoved() {
        val chosen = ReadingWidgetPolicy.select(abc, null, null, step = 1)
        assertEquals(CardSelection("b", "b"), chosen)
        assertEquals(chosen, ReadingWidgetPolicy.select(listOf("b", "c", "a"), chosen.pinned, null))
        assertEquals(CardSelection("c", null), ReadingWidgetPolicy.select(listOf("c", "a"), chosen.pinned, null))
    }
    @Test fun oldSlotIsResolvedBeforeFiltering() {
        val oldIds = listOf("hidden", "a", "archived", "b", "c")
        assertEquals(CardSelection("a", "a"), ReadingWidgetPolicy.select(abc, null, 1, legacyIds = oldIds))
        assertEquals(CardSelection("a", null), ReadingWidgetPolicy.select(abc, null, 2, legacyIds = oldIds))
        assertEquals(CardSelection(null, "b"), ReadingWidgetPolicy.select(emptyList(), "b", 2))
    }
    @Test fun cyclesWrapWithoutMutatingSnapshot() {
        assertEquals(CardSelection("c", "c"), ReadingWidgetPolicy.select(abc, null, null, -1))
        assertEquals(CardSelection("a", "a"), ReadingWidgetPolicy.select(abc, "c", null, 1))
        assertEquals(CardSelection("a", null), ReadingWidgetPolicy.select(listOf("a"), null, null, 1))
        assertEquals(listOf("a", "b", "c"), abc)
    }
    @Test fun unknownOrNearlyFinishedIsNotReportedAsFinished() {
        listOf(Float.NaN, Float.POSITIVE_INFINITY, -.2f, 1.1f).forEach { assertNull(ReadingWidgetPolicy.percent(it)) }
        listOf(0f to 0, .001f to 1, .37f to 37, .9999f to 99, 1f to 100).forEach { (p, expected) -> assertEquals(expected, ReadingWidgetPolicy.percent(p)) }
    }
    @Test fun resizingOnlyChangesTheLayout() {
        assertTrue(ReadingCardSize(180, 110).compact(1f))
        assertTrue(ReadingCardSize(285, 145).compact(1.5f))
        assertFalse(ReadingCardSize(344, 154).compact(1f))
        assertTrue(ReadingCardSize(344, 110).short(1f))
    }
}
