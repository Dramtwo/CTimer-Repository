package com.ctimer2

import com.ctimer2.ui.SidebarConfig
import com.ctimer2.ui.SidebarEntry
import com.ctimer2.ui.SidebarItem
import com.ctimer2.util.Stats
import com.ctimer2.util.TimeFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 侧栏自定义配置 + 毫秒精度格式的纯 JVM 测试 */
class UiPrefsTest {

    @Test
    fun sidebarDefaultIsAllVisibleInOrder() {
        val d = SidebarConfig.DEFAULT
        assertEquals(SidebarItem.entries.size, d.size)
        assertTrue(d.all { it.visible })
        assertEquals(SidebarItem.SUMMARY, d.first().item)
        assertEquals(SidebarItem.USER, d.last().item)
    }

    @Test
    fun sidebarEncodeDecodeRoundTrip() {
        val modified = SidebarConfig.setVisible(
            SidebarConfig.move(SidebarConfig.DEFAULT, 0, 1), // 总评下移一位 → 云端排行在前
            SidebarItem.SETTINGS,
            false
        )
        val decoded = SidebarConfig.decode(SidebarConfig.encode(modified))
        assertEquals(modified, decoded)
        assertEquals(SidebarItem.LEADERBOARD, decoded.first().item)
        assertFalse(decoded.first { it.item == SidebarItem.SETTINGS }.visible)
    }

    @Test
    fun sidebarDecodeTolerant() {
        // 空 / 垃圾 → 默认
        assertEquals(SidebarConfig.DEFAULT, SidebarConfig.decode(null))
        assertEquals(SidebarConfig.DEFAULT, SidebarConfig.decode(""))
        assertEquals(SidebarConfig.DEFAULT, SidebarConfig.decode("nonsense|x:1"))
        // 未知 id 忽略、重复只取第一次、缺失的新项目补到末尾且默认显示
        val d = SidebarConfig.decode("summary:0|unknown:1|summary:1|user:0")
        assertEquals(SidebarItem.entries.size, d.size)
        assertEquals(SidebarItem.SUMMARY, d.first().item)
        assertFalse(d.first().visible) // 取第一次出现的值（0 = 隐藏）
        assertFalse(d.first { it.item == SidebarItem.USER }.visible)
        assertTrue(d.first { it.item == SidebarItem.SETTINGS }.visible) // 补进来的默认显示
    }

    @Test
    fun sidebarMoveBounds() {
        val d = SidebarConfig.DEFAULT
        assertEquals(d, SidebarConfig.move(d, 0, -1))          // 已在最上
        assertEquals(d, SidebarConfig.move(d, d.lastIndex, 1))  // 已在最下
        assertEquals(d, SidebarConfig.move(d, 99, 1))           // 越界下标
        val moved = SidebarConfig.move(d, 0, 1)
        assertEquals(SidebarItem.SUMMARY, moved[1].item)
        assertEquals(SidebarItem.LEADERBOARD, moved[0].item)
    }

    @Test
    fun timeFormatMillisSwitch() {
        try {
            TimeFormat.showMillis = false
            assertEquals("12.34", Stats.format(12345))
            assertEquals("1:02.34", Stats.format(62345))

            TimeFormat.showMillis = true
            assertEquals("12.345", Stats.format(12345))
            assertEquals("12.000", Stats.format(12000))
            assertEquals("1:02.345", Stats.format(62345))
        } finally {
            TimeFormat.showMillis = false
        }
    }
}
