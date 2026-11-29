package com.huangder.lumibooks.util.parser

import org.junit.Assert.assertEquals
import org.junit.Test

class BoundedTextReplacementTest {
    @Test fun supportsCaptureGroups() {
        assertEquals("chapter 12", BoundedTextReplacement.replace("第12章", "第(\\d+)章", "chapter $1", 500L))
    }

    @Test fun preservesUnmatchedText() {
        assertEquals("正文", BoundedTextReplacement.replace("正文", "广告", "", 500L))
    }

    @Test fun deletesOnlyMatchingText() {
        assertEquals("前后", BoundedTextReplacement.replace("前广告后", "广告", "", 500L))
    }

    @Test(expected = BoundedTextReplacement.TimedOut::class)
    fun interruptedCallerStopsRegexWithoutLeavingAWorker() {
        Thread.currentThread().interrupt()
        try {
            BoundedTextReplacement.replace("正文", ".+", "", 500L)
        } finally {
            Thread.interrupted()
        }
    }
}
