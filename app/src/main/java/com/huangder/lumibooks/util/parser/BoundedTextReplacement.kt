package com.huangder.lumibooks.util.parser

/** Checks the deadline inside the regex engine, rather than leaving an uninterruptible worker behind. */
internal object BoundedTextReplacement {
    class TimedOut : RuntimeException("正则执行超时，请简化表达式")

    fun replace(text: String, pattern: String, replacement: String, timeoutMs: Long): String {
        val deadline = System.nanoTime() + timeoutMs.coerceIn(1L, 10_000L) * 1_000_000L
        val input = DeadlineSequence(text, 0, text.length, deadline)
        val matcher = pattern.toPattern().matcher(input)
        val result = StringBuffer()
        while (matcher.find()) {
            input.checkDeadline()
            matcher.appendReplacement(result, replacement)
        }
        input.checkDeadline()
        matcher.appendTail(result)
        return result.toString()
    }

    private class DeadlineSequence(
        private val text: String,
        private val start: Int,
        private val end: Int,
        private val deadline: Long
    ) : CharSequence {
        fun checkDeadline() {
            if (Thread.currentThread().isInterrupted || System.nanoTime() - deadline >= 0) throw TimedOut()
        }
        override val length: Int get() = end - start
        override fun get(index: Int): Char {
            checkDeadline()
            if (index !in 0 until length) throw IndexOutOfBoundsException()
            return text[start + index]
        }
        override fun subSequence(startIndex: Int, endIndex: Int): CharSequence {
            checkDeadline()
            require(startIndex >= 0 && endIndex >= startIndex && endIndex <= length)
            return DeadlineSequence(text, start + startIndex, start + endIndex, deadline)
        }
        override fun toString(): String {
            checkDeadline()
            return text.substring(start, end)
        }
    }
}
