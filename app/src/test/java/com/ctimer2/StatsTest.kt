package com.ctimer2

import com.ctimer2.util.Stats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

class StatsTest {

    @Test
    fun format_seconds_and_minutes_use_latin_digits() {
        val prev = Locale.getDefault()
        try {
            // 阿拉伯语区域默认输出非拉丁数字，固定 Locale.US 后必须仍是 0-9
            Locale.setDefault(Locale.forLanguageTag("ar-EG"))
            assertEquals("1.23", Stats.format(1234))
            assertEquals("1:05.43", Stats.format(65432))
            assertEquals("12.35", Stats.formatStat(12.345))
            assertEquals("-0.42s", Stats.formatDelta(-420))
            assertEquals("+0.42s", Stats.formatDelta(420))
        } finally {
            Locale.setDefault(prev)
        }
    }

    @Test
    fun format_rounding() {
        assertEquals("0.00", Stats.format(0))
        assertEquals("0.00", Stats.format(4))
        assertEquals("9.99", Stats.format(9999))
        assertEquals("1:00.00", Stats.format(60_000))
    }

    @Test
    fun formatStat_null_is_dash() {
        assertEquals("--", Stats.formatStat(null))
    }

    @Test
    fun ao5_drops_best_and_worst() {
        // 毫秒：10s, 11s, 12s, 13s, 14s → 去掉 10 和 14，剩 11/12/13 → 12.0
        assertEquals(12.0, Stats.ao5(listOf(10_000L, 11_000L, 12_000L, 13_000L, 14_000L))!!, 1e-9)
        assertNull(Stats.ao5(listOf(1L, 2L, 3L, 4L)))
    }

    @Test
    fun summary_basic_fields() {
        val times = listOf(9_000L, 10_000L, 11_000L, 12_000L, 13_000L)
        val s = Stats.summary(times)
        assertEquals(5, s.count)
        assertEquals(9_000L, s.bestMs)
        assertEquals(13_000L, s.worstMs)
        assertEquals(11_000L, s.medianMs)
        assertEquals(11_000L, s.avgMs)
        assertNull(Stats.summary(emptyList()).bestMs)
    }
}
