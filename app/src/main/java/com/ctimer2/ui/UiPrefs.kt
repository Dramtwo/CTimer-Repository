package com.ctimer2.ui

/**
 * 界面风格：
 * - GLASS：CTimer2 原有的「背景图 + 磨砂玻璃面板」视觉
 * - NATIVE：原生安卓 Material 3 组件风格（纯色表面、标准控件、无玻璃）
 */
enum class UiStyle(val label: String, val desc: String) {
    GLASS("毛玻璃", "自定义背景 + 磨砂玻璃面板，沿用原来的 CTimer2 视觉"),
    NATIVE("原生安卓", "Material 3 原生组件：纯色表面、标准按钮 / 开关 / 滑块，更接近系统自带应用")
}

/** 左侧栏里可以自定义的项目（顶部「秒表 / 打开列表」图标固定，不在可配置范围） */
enum class SidebarItem(val id: String, val label: String) {
    SUMMARY("summary", "成绩总评"),
    LEADERBOARD("leaderboard", "云端排行"),
    IMPORT("import", "导入成绩"),
    SETTINGS("settings", "设置"),
    USER("user", "用户中心");

    companion object {
        fun byId(id: String): SidebarItem? = entries.firstOrNull { it.id == id }
    }
}

/** 侧栏配置的一项：项目 + 是否显示（顺序由列表顺序决定） */
data class SidebarEntry(val item: SidebarItem, val visible: Boolean)

/**
 * 侧栏自定义配置的纯逻辑：编码 / 解码 / 移动 / 显隐。
 * 不依赖 Android API，可在 JVM 单测里直接跑。
 */
object SidebarConfig {
    val DEFAULT: List<SidebarEntry> = SidebarItem.entries.map { SidebarEntry(it, true) }

    /** 编码：`summary:1|leaderboard:1|import:0|settings:1|user:1`（1 显示 / 0 隐藏） */
    fun encode(entries: List<SidebarEntry>): String =
        entries.joinToString("|") { "${it.item.id}:${if (it.visible) 1 else 0}" }

    /**
     * 解码：
     * - 空 / 全是不认识的 id → 回退默认；
     * - 未知 id 忽略、重复 id 只取第一次；
     * - 旧配置里没有的新增项目按默认顺序补在末尾（默认显示），保证升级后不会突然少东西。
     */
    fun decode(raw: String?): List<SidebarEntry> {
        if (raw.isNullOrBlank()) return DEFAULT
        val seen = LinkedHashMap<SidebarItem, Boolean>()
        raw.split('|').forEach { part ->
            val pieces = part.split(':')
            val item = SidebarItem.byId(pieces.getOrNull(0)?.trim().orEmpty()) ?: return@forEach
            if (!seen.containsKey(item)) {
                val flag = pieces.getOrNull(1)?.trim()
                seen[item] = flag == null || flag != "0"
            }
        }
        if (seen.isEmpty()) return DEFAULT
        val result = seen.map { SidebarEntry(it.key, it.value) }.toMutableList()
        SidebarItem.entries.forEach { item ->
            if (!seen.containsKey(item)) result.add(SidebarEntry(item, true))
        }
        return result
    }

    /** 把 [from] 位置的项上移（delta = -1）或下移（delta = +1）；越界原样返回 */
    fun move(entries: List<SidebarEntry>, from: Int, delta: Int): List<SidebarEntry> {
        val to = from + delta
        if (from !in entries.indices || to !in entries.indices) return entries
        val list = entries.toMutableList()
        val tmp = list[from]
        list[from] = list[to]
        list[to] = tmp
        return list
    }

    /** 设置某一项的显示 / 隐藏 */
    fun setVisible(entries: List<SidebarEntry>, item: SidebarItem, visible: Boolean): List<SidebarEntry> =
        entries.map { if (it.item == item) it.copy(visible = visible) else it }
}