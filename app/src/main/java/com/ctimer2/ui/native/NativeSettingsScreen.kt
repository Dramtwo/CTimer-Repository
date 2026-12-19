package com.ctimer2.ui.native

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ctimer2.ui.AppFont
import com.ctimer2.ui.FontPalette
import com.ctimer2.ui.SidebarItem
import com.ctimer2.ui.TimerViewModel
import com.ctimer2.ui.UiStyle
import com.ctimer2.ui.components.SummaryCard
import com.ctimer2.ui.theme.GlassMode
import com.ctimer2.ui.theme.PerfMode

/**
 * 原生安卓（Material 3）风格的设置页。
 *
 * 与毛玻璃版设置页设置项完全对齐：所有开关/单选/滑块都用系统标准组件
 * （FilterChip / Switch / Slider / Button），并且多了「主题风格」切换入口。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NativeSettingsScreen(
    vm: TimerViewModel,
    onBack: () -> Unit,
    onPickBackground: () -> Unit,
    onClearBackground: () -> Unit,
    onExport: () -> Unit,
    onImport: () -> Unit,
    onCheckUpdate: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("设置") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Text("←", fontSize = 20.sp) }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = scheme.surface,
                    titleContentColor = scheme.onSurface
                )
            )
        },
        containerColor = scheme.background
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val hint = vm.hintMessage
            if (!hint.isNullOrBlank()) {
                Text(text = hint, color = scheme.primary, style = MaterialTheme.typography.labelMedium)
            }

            // ---------------- 主题风格 ----------------
            NativeSectionTitle("主题风格")
            NativeCard {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    UiStyle.entries.forEach { style ->
                        FilterChip(
                            selected = vm.uiStyle == style,
                            onClick = { vm.applyUiStyle(style) },
                            label = { Text(style.label) }
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = vm.uiStyle.desc,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant
                )
                NativeSwitchRow(
                    label = "深色模式",
                    desc = "原生安卓风格使用深色 Material 3 主题",
                    checked = vm.nativeDark,
                    onChange = { vm.updateNativeDark(it) }
                )
            }

            // ---------------- 计时 ----------------
            NativeSectionTitle("计时")
            NativeCard {
                Text("计时精度", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurface)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !vm.showMillis, onClick = { vm.updateShowMillis(false) }, label = { Text("0.01 秒") })
                    FilterChip(selected = vm.showMillis, onClick = { vm.updateShowMillis(true) }, label = { Text("0.001 秒") })
                }
                Spacer(Modifier.height(10.dp))
                Text("按住多久变绿", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurface)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(250L to "0.25 秒", 400L to "0.4 秒", 600L to "0.6 秒", 800L to "0.8 秒").forEach { (ms, label) ->
                        FilterChip(
                            selected = vm.holdDelayMs == ms,
                            onClick = { vm.updateHoldDelayMs(ms) },
                            label = { Text(label) }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                NativeSwitchRow(
                    label = "停表后自动换新打乱",
                    desc = "关闭后停表仍保留当前公式，方便重做同一条打乱",
                    checked = vm.autoNextScramble,
                    onChange = { vm.updateAutoNextScramble(it) }
                )
                NativeSwitchRow(
                    label = "计时中隐藏数字",
                    desc = "只看魔方不看表，停表后才显示成绩（专注模式）",
                    checked = vm.hideRunningTime,
                    onChange = { vm.updateHideRunningTime(it) }
                )
                NativeSwitchRow(
                    label = "计时时屏幕常亮",
                    desc = "计时进行中不自动熄屏",
                    checked = vm.keepScreenOn,
                    onChange = { vm.updateKeepScreenOn(it) }
                )
                NativeSwitchRow(
                    label = "停表提示音",
                    desc = "停表时「嘀」一声",
                    checked = vm.soundCue,
                    onChange = { vm.updateSoundCue(it) }
                )
                NativeSwitchRow(
                    label = "停表震动",
                    desc = "停表时轻震一下（适合静音环境）",
                    checked = vm.vibrateCue,
                    onChange = { vm.updateVibrateCue(it) }
                )
            }

            // ---------------- 打乱公式 ----------------
            NativeSectionTitle("打乱公式")
            NativeCard {
                NativeSwitchRow(
                    label = "中文口诀",
                    desc = "显示「上 勾 回 …」这类中文口诀；关闭后只显示标准字母公式",
                    checked = vm.scrambleHintOn,
                    onChange = { vm.setScrambleHint(it) }
                )
            }

            // ---------------- 侧栏自定义 ----------------
            NativeSectionTitle("侧栏")
            NativeCard {
                Text(
                    text = "左侧栏图标（最上面的秒表固定）：可调顺序、隐藏不常用的项，毛玻璃与原生风格共用这份配置。",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                vm.sidebarEntries.forEachIndexed { index, entry ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = entry.item.label,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (entry.visible) scheme.onSurface else scheme.onSurfaceVariant
                        )
                        TextButton(
                            onClick = { vm.moveSidebarItem(index, -1) },
                            enabled = index > 0,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                        ) { Text("↑") }
                        TextButton(
                            onClick = { vm.moveSidebarItem(index, 1) },
                            enabled = index < vm.sidebarEntries.lastIndex,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                        ) { Text("↓") }
                        Switch(
                            checked = entry.visible,
                            onCheckedChange = { vm.setSidebarVisible(entry.item, it) }
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                OutlinedButton(onClick = { vm.resetSidebarConfig() }) { Text("恢复默认侧栏") }
            }

            // ---------------- 外观 ----------------
            NativeSectionTitle("外观")
            NativeCard {
                Text("字体", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurface)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppFont.entries.forEach { f ->
                        FilterChip(
                            selected = vm.fontMode == f,
                            onClick = { vm.setFont(f) },
                            label = { Text(f.label) }
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "12.34  0.00  ao5",
                    fontFamily = vm.fontMode.fontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                    color = vm.fontPalette.color
                )

                Spacer(Modifier.height(12.dp))
                Text("字体颜色", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurface)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FontPalette.entries.forEach { p ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(p.color)
                                    .border(
                                        width = if (p == vm.fontPalette) 2.dp else 0.dp,
                                        color = if (p == vm.fontPalette) scheme.primary else Color.Transparent,
                                        shape = RoundedCornerShape(8.dp)
                                    )
                                    .clickable { vm.applyFontPalette(p) }
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(p.label, fontSize = 9.sp, color = scheme.onSurfaceVariant)
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                Text("背景图", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurface)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = onPickBackground) { Text("选择图片") }
                    if (vm.hasCustomBg) {
                        OutlinedButton(onClick = onClearBackground) { Text("恢复默认背景") }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (vm.hasCustomBg) "当前：自定义背景图" else "当前：内置默认背景",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant
                )

                Spacer(Modifier.height(12.dp))
                Text("材质（毛玻璃风格生效）", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurface)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassMode.entries.forEach { m ->
                        FilterChip(
                            selected = vm.glassMode == m,
                            onClick = { vm.applyGlassMode(m) },
                            label = { Text(m.label) }
                        )
                    }
                }
                if (vm.glassMode != GlassMode.SOLID) {
                    Spacer(Modifier.height(6.dp))
                    NativeSliderRow("面板模糊", vm.glassBlur, 0f..40f) { vm.applyGlassBlur(it) }
                }
                NativeSliderRow("背景模糊", vm.bgBlur, 0f..40f) { vm.applyBgBlur(it) }
            }

            // ---------------- 性能 ----------------
            NativeSectionTitle("性能调节")
            NativeCard {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PerfMode.entries.forEach { m ->
                        FilterChip(
                            selected = vm.perfMode == m,
                            onClick = { vm.applyPerfMode(m) },
                            label = { Text(m.label) }
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = vm.perfMode.desc,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant
                )
            }

            // ---------------- 成绩数据 ----------------
            NativeSectionTitle("成绩数据")
            NativeCard {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = onExport) { Text("导出成绩文件") }
                    OutlinedButton(onClick = onImport) { Text("导入成绩文件") }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "每次停表都会自动备份一份到 下载/CTimer2/ctimer2_scores.json。",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant
                )
            }

            // ---------------- 关于 ----------------
            NativeSectionTitle("关于")
            NativeCard {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("撰稿 / 开发：@Boziwan", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "BOZIWAN™",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = scheme.primary
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "CTimer2 · 魔方计时器 · v${vm.versionName.ifBlank { "—" }}",
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = onCheckUpdate) { Text("检查更新") }
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

// ---------------- 原生总评页 ----------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NativeSummaryScreen(vm: TimerViewModel, onBack: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val summary = vm.summary()
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("成绩总评")
                        Text(
                            text = vm.currentSessionName,
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) { Text("←", fontSize = 20.sp) }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = scheme.surface,
                    titleContentColor = scheme.onSurface
                )
            )
        },
        containerColor = scheme.background
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            // 复用同一张统计卡（材质被压成实色，不会再出现玻璃）
            SummaryCard(summary = summary, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(12.dp))
            Text(
                text = when {
                    summary.count == 0 -> "还没有成绩，先去测几把吧。"
                    summary.count < 5 -> "成绩还少，近 5 次平均和进步率要再多测几条才准。"
                    summary.consistencyScore >= 80 -> "稳定性很好，节奏控制得不错。"
                    summary.consistencyScore >= 60 -> "稳定性中等，注意别忽快忽慢。"
                    else -> "波动偏大，可以先放慢速度求稳再提速。"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant
            )
        }
    }
}

// ---------------- 原生设置页的小组件 ----------------

@Composable
private fun NativeSectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 4.dp, top = 4.dp)
    )
}

@Composable
private fun NativeCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(14.dp), content = content)
    }
}

@Composable
private fun NativeSwitchRow(
    label: String,
    desc: String? = null,
    checked: Boolean,
    onChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            if (!desc.isNullOrBlank()) {
                Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun NativeSliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    var dragValue by remember { mutableStateOf<Float?>(null) }
    val shown = dragValue ?: value
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.width(64.dp)
        )
        Slider(
            value = shown,
            onValueChange = { dragValue = it },
            onValueChangeFinished = {
                dragValue?.let(onChange)
                dragValue = null
            },
            valueRange = range,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = "${shown.toInt()}dp",
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.width(42.dp)
        )
    }
}