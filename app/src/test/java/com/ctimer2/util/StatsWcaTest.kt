package com.ctimer2.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 2.13.5 新增统计逻辑的单测：
 * 罚时换算、WCA 去尾平均（含 DNF 规则）、mo3、观察期倒计时文本与警示等级、WCA 统计面板（今日 / 连续打卡 / 趋势顺序）。
 */
class StatsWcaTest {

    // ---------------- 罚时 ----------------

    @Test
    fun penaltyEffectiveMs() {
        assertEquals(10_000L, Penalty.effectiveMs(10_000L, Penalty.NONE))
        assertEquals(12_000L, Penalty.effectiveMs(10_000L, Penalty.PLUS2))
        assertNull(Penalty.effectiveMs(10_000L, Penalty.DNF))
    }

    // ---------------- aoWca ----------------

    @Test
    fun aoWcaNotEnough() {
        val r = Stats.aoWca(listOf(10_000L, 11_000L, 12_000L, 13_000L), 5)
        assertFalse(r.enough)
        assertEquals("--", r.text)
    }

    @Test
    fun aoWcaNormalRemovesBestAndWorst() {
        // 去掉 9 和 15，剩下 10/11/12 平均 11.00
        val r = Stats.aoWca(listOf(10_000L, 9_000L, 12_000L, 15_000L, 11_000L), 5)
        assertTrue(r.enough)
        assertFalse(r.dnf)
        assertEquals(11.0, r.seconds!!, 1e-6)
        assertEquals("11.00", r.text)
    }

    @Test
    fun aoWcaOneDnfCountsAsWorst() {
        // 一个 DNF 当最差去掉，去掉最好 9，剩下 10/11/12 → 11.00
        val r = Stats.aoWca(listOf(10_000L, 9_000L, 12_000L, null, 11_000L), 5)
        assertTrue(r.enough)
        assertFalse(r.dnf)
        assertEquals(11.0, r.seconds!!, 1e-6)
    }

    @Test
    fun aoWcaTwoDnfIsDnf() {
        val r = Stats.aoWca(listOf(null, 9_000L, 12_000L, null, 11_000L), 5)
        assertTrue(r.enough)
        assertTrue(r.dnf)
        assertEquals("DNF", r.text)
    }

    @Test
    fun aoWcaUsesMostRecentWindow() {
        // 只看前面 5 条（最新在前），第 6 条 100 秒不应影响结果
        val r = Stats.aoWca(listOf(10_000L, 10_000L, 10_000L, 10_000L, 10_000L, 100_000L), 5)
        assertEquals(10.0, r.seconds!!, 1e-6)
    }

    // ---------------- mo3 ----------------

    @Test
    fun mo3Rules() {
        assertFalse(Stats.mo3(listOf(10_000L, 11_000L)).enough)
        val ok = Stats.mo3(listOf(9_000L, 12_000L, 15_000L))
        assertTrue(ok.enough)
        assertFalse(ok.dnf)
        assertEquals(12.0, ok.seconds!!, 1e-6)
        val dnf = Stats.mo3(listOf(9_000L, null, 15_000L))
        assertTrue(dnf.dnf)
        assertEquals("DNF", dnf.text)
    }

    @Test
    fun avgValidIgnoresDnf() {
        assertNull(Stats.avgValid(listOf(null, null)))
        assertEquals(10.0, Stats.avgValid(listOf(10_000L, null, 10_000L))!!, 1e-6)
    }

    // ---------------- 观察期倒计时 ----------------

    @Test
    fun formatInspectionBoundaries() {
        assertEquals("15", Stats.formatInspection(0L))
        assertEquals("15", Stats.formatInspection(1L))
        assertEquals("14", Stats.formatInspection(1_001L))
        assertEquals("1", Stats.formatInspection(14_000L))
        assertEquals("1", Stats.formatInspection(14_001L))
        assertEquals("0", Stats.formatInspection(15_000L))
        assertEquals("+2", Stats.formatInspection(15_001L))
        assertEquals("+2", Stats.formatInspection(17_000L))
        assertEquals("DNF", Stats.formatInspection(17_001L))
    }

    @Test
    fun inspectionLevelBoundaries() {
        assertEquals(0, Stats.inspectionLevel(0L))
        assertEquals(0, Stats.inspectionLevel(12_000L))
        assertEquals(1, Stats.inspectionLevel(12_001L))
        assertEquals(1, Stats.inspectionLevel(17_000L))
        assertEquals(2, Stats.inspectionLevel(17_001L))
    }

    // ---------------- WCA 统计面板 ----------------

    private val day = 86_400_000L
    private val tz = 8 * 3_600_000L  // 固定东八区，避免测试机时区影响
    private val now = 1_796_000_000_000L

    private fun localNoon(daysAgo: Int): Long {
        val today = Math.floorDiv(now + tz, day)
        return (today - daysAgo) * day - tz + 12 * 3_600_000L  // 当天中午 12 点
    }

    @Test
    fun wcaStatsTodayAndStreak() {
        val ts = listOf(
            localNoon(0), localNoon(0),
            localNoon(1), localNoon(2), localNoon(3)
        )
        val st = Stats.wcaStats(listOf(10_000L, 11_000L, 12_000L, null, 14_000L), ts, now, tz)
        assertEquals(5, st.total)
        assertEquals(1, st.dnfCount)
        assertEquals(2, st.todayCount)
        assertEquals(4, st.streakDays)  // 今天 + 前 3 天
        assertEquals(10_000L, st.bestMs)
    }

    @Test
    fun wcaStatsStreakCountsFromYesterdayWhenTodayEmpty() {
        // 今天没测，昨天 / 前天有 → 连续天数 2，不算断
        val ts = listOf(localNoon(1), localNoon(2))
        val st = Stats.wcaStats(listOf(10_000L, 12_000L), ts, now, tz)
        assertEquals(0, st.todayCount)
        assertEquals(2, st.streakDays)
    }

    @Test
    fun wcaStatsStreakBreaksOnGap() {
        val ts = listOf(localNoon(0), localNoon(2), localNoon(3))
        val st = Stats.wcaStats(listOf(10_000L, 11_000L, 12_000L), ts, now, tz)
        assertEquals(1, st.streakDays)
    }

    @Test
    fun wcaStatsTrendIsOldestToNewestAndLimited() {
        // 输入最新在前；取最新的 trendLimit 条后反转为「旧 → 新」
        val times = listOf(1_000L, 2_000L, 3_000L, 4_000L, null)
        val ts = List(5) { localNoon(0) }
        val st = Stats.wcaStats(times, ts, now, tz, trendLimit = 3)
        assertEquals(listOf<Long?>(3_000L, 2_000L, 1_000L), st.trend)
    }

    @Test
    fun wcaStatsEmpty() {
        val st = Stats.wcaStats(emptyList(), emptyList(), now, tz)
        assertEquals(0, st.total)
        assertNull(st.bestMs)
        assertTrue(st.trend.isEmpty())
        assertEquals("--", st.ao5.text)
    }
}