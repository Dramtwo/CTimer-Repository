package com.ctimer2.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ctimer2.ui.AppFont
import com.ctimer2.ui.FontPalette
import com.ctimer2.ui.SidebarEntry
import com.ctimer2.ui.SidebarItem
import com.ctimer2.ui.UiStyle
import com.ctimer2.ui.theme.DragonCatBlue
import com.ctimer2.ui.theme.GlassMode
import com.ctimer2.ui.theme.PerfMode

/** 设置页的三个分区 */
private enum class SettingsTab(val label: String) {
    APPEARANCE("外观"),
    FEATURES("功能"),
    ABOUT("关于")
}

/**
 * 设置页。
 *
 * 版式：上方一条**导航栏**（返回 + 三个分区标签 + 选中下划线），下方是可滚动的**内容区**。
 * 分区切换用很短的一次交叉淡入，避免整页重建带来的跳动。
 *
 * 分区划分：
 * - 外观：背景图 / 字体 / 字体颜色 / 材质与模糊
 * - 功能：性能档位 / 成绩数据 / 卡片位置
 * - 关于：版本与作者信息
 */
@Composable
fun SettingsPage(
    useCustomBackground: Boolean,
    font: AppFont,
    palette: FontPalette,
    glassMode: GlassMode,
    glassBlur: Float,
    bgBlur: Float,
    perfMode: PerfMode,
    scrambleHintOn: Boolean,
    uiStyle: UiStyle,
    nativeDark: Boolean,
    sidebarEntries: List<SidebarEntry>,
    showMillis: Boolean,
    autoNextScramble: Boolean,
    hideRunningTime: Boolean,
    keepScreenOn: Boolean,
    soundCue: Boolean,
    vibrateCue: Boolean,
    holdDelayMs: Long,
    inspectionOn: Boolean,
    hintMessage: String?,
    onPickBackground: () -> Unit,
    onClearBackground: () -> Unit,
    onSelectFont: (AppFont) -> Unit,
    onSelectPalette: (FontPalette) -> Unit,
    onSelectGlassMode: (GlassMode) -> Unit,
    onGlassBlurChange: (Float) -> Unit,
    onBgBlurChange: (Float) -> Unit,
    onSelectPerfMode: (PerfMode) -> Unit,
    onSetScrambleHint: (Boolean) -> Unit,
    onSelectUiStyle: (UiStyle) -> Unit,
    onSetNativeDark: (Boolean) -> Unit,
    onMoveSidebar: (Int, Int) -> Unit,
    onSetSidebarVisible: (SidebarItem, Boolean) -> Unit,
    onResetSidebar: () -> Unit,
    onSetShowMillis: (Boolean) -> Unit,
    onSetAutoNextScramble: (Boolean) -> Unit,
    onSetHideRunningTime: (Boolean) -> Unit,
    onSetKeepScreenOn: (Boolean) -> Unit,
    onSetSoundCue: (Boolean) -> Unit,
    onSetVibrateCue: (Boolean) -> Unit,
    onSetHoldDelayMs: (Long) -> Unit,
    onSetInspectionOn: (Boolean) -> Unit,
    onExport: () -> Unit,
    onImport: () -> Unit,
    onResetCards: () -> Unit,
    versionName: String,
    onCheckUpdate: () -> Unit,
    onBack: () -> Unit
) {
    var tab by remember { mutableStateOf(SettingsTab.APPEARANCE) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 8.dp, end = 12.dp, top = 8.dp, bottom = 8.dp)
    ) {
        // ---------------- 上方导航栏 ----------------
        FrostedGlass(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            shape = RoundedCornerShape(14.dp),
            tintAlphaShift = -0.04f
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onBack),
                    contentAlignment = Alignment.Center
                ) {
                    Text("‹", fontSize = 20.sp, color = DragonCatBlue.TextPrimary)
                }

                Spacer(Modifier.width(2.dp))

                SettingsTab.entries.forEach { t ->
                    TabLabel(
                        text = t.label,
                        selected = t == tab,
                        onClick = { tab = t }
                    )
                    Spacer(Modifier.width(2.dp))
                }

                Spacer(Modifier.weight(1f))

                HintChip(
                    text = when (perfMode) {
                        PerfMode.LUXE -> "华丽"
                        PerfMode.BALANCED -> "中等"
                        PerfMode.LOW -> "低性能"
                    }
                )
            }
        }

        if (!hintMessage.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = hintMessage,
                fontSize = 11.sp,
                color = DragonCatBlue.ResultBetter,
                modifier = Modifier.padding(start = 4.dp)
            )
        }

        Spacer(Modifier.height(8.dp))

        // ---------------- 下方内容区 ----------------
        AnimatedContent(
            targetState = tab,
            transitionSpec = {
                fadeIn(tween(180, easing = FastOutSlowInEasing)) togetherWith
                    fadeOut(tween(140, easing = FastOutSlowInEasing))
            },
            label = "settingsTab",
            modifier = Modifier.weight(1f)
        ) { current ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
            ) {
                when (current) {
                    SettingsTab.APPEARANCE -> AppearanceSection(
                        useCustomBackground = useCustomBackground,
                        font = font,
                        palette = palette,
                        glassMode = glassMode,
                        glassBlur = glassBlur,
                        bgBlur = bgBlur,
                        uiStyle = uiStyle,
                        nativeDark = nativeDark,
                        onPickBackground = onPickBackground,
                        onClearBackground = onClearBackground,
                        onSelectFont = onSelectFont,
                        onSelectPalette = onSelectPalette,
                        onSelectGlassMode = onSelectGlassMode,
                        onGlassBlurChange = onGlassBlurChange,
                        onBgBlurChange = onBgBlurChange,
                        onSelectUiStyle = onSelectUiStyle,
                        onSetNativeDark = onSetNativeDark
                    )

                    SettingsTab.FEATURES -> FeaturesSection(
                        perfMode = perfMode,
                        onSelectPerfMode = onSelectPerfMode,
                        scrambleHintOn = scrambleHintOn,
                        onSetScrambleHint = onSetScrambleHint,
                        sidebarEntries = sidebarEntries,
                        showMillis = showMillis,
                        autoNextScramble = autoNextScramble,
                        hideRunningTime = hideRunningTime,
                        keepScreenOn = keepScreenOn,
                        soundCue = soundCue,
                        vibrateCue = vibrateCue,
                        holdDelayMs = holdDelayMs,
                        inspectionOn = inspectionOn,
                        onMoveSidebar = onMoveSidebar,
                        onSetSidebarVisible = onSetSidebarVisible,
                        onResetSidebar = onResetSidebar,
                        onSetShowMillis = onSetShowMillis,
                        onSetAutoNextScramble = onSetAutoNextScramble,
                        onSetHideRunningTime = onSetHideRunningTime,
                        onSetKeepScreenOn = onSetKeepScreenOn,
                        onSetSoundCue = onSetSoundCue,
                        onSetVibrateCue = onSetVibrateCue,
                        onSetHoldDelayMs = onSetHoldDelayMs,
                        onSetInspectionOn = onSetInspectionOn,
                        onExport = onExport,
                        onImport = onImport,
                        onResetCards = onResetCards
                    )

                    SettingsTab.ABOUT -> AboutSection(
                        versionName = versionName,
                        onCheckUpdate = onCheckUpdate
                    )
                }

                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

// ---------------- 导航栏标签 ----------------

@Composable
private fun TabLabel(text: String, selected: Boolean, onClick: () -> Unit) {
    val color by animateColorAsState(
        targetValue = if (selected) DragonCatBlue.PrimaryBlue else DragonCatBlue.TextSecondary,
        animationSpec = tween(170),
        label = "tabColor"
    )
    val barWidth by animateDpAsState(
        targetValue = if (selected) 26.dp else 0.dp,
        animationSpec = tween(200, easing = FastOutSlowInEasing),
        label = "tabBar"
    )
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = text,
            fontSize = 12.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = color
        )
        Spacer(Modifier.height(2.dp))
        Box(
            Modifier
                .width(barWidth)
                .height(2.dp)
                .clip(RoundedCornerShape(1.dp))
                .background(DragonCatBlue.PrimaryBlue)
        )
    }
}

@Composable
private fun HintChip(text: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(DragonCatBlue.PrimaryBlue.copy(alpha = 0.16f))
            .padding(horizontal = 9.dp, vertical = 4.dp)
    ) {
        Text(text = text, fontSize = 10.sp, color = DragonCatBlue.PrimaryBlue)
    }
}

// ---------------- 外观 ----------------

@Composable
private fun AppearanceSection(
    useCustomBackground: Boolean,
    font: AppFont,
    palette: FontPalette,
    glassMode: GlassMode,
    glassBlur: Float,
    bgBlur: Float,
    uiStyle: UiStyle,
    nativeDark: Boolean,
    onPickBackground: () -> Unit,
    onClearBackground: () -> Unit,
    onSelectFont: (AppFont) -> Unit,
    onSelectPalette: (FontPalette) -> Unit,
    onSelectGlassMode: (GlassMode) -> Unit,
    onGlassBlurChange: (Float) -> Unit,
    onBgBlurChange: (Float) -> Unit,
    onSelectUiStyle: (UiStyle) -> Unit,
    onSetNativeDark: (Boolean) -> Unit
) {
    SectionTitle("主题风格")
    SettingsCard {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            UiStyle.entries.forEach { st ->
                ChoiceChip(text = st.label, selected = st == uiStyle, onClick = { onSelectUiStyle(st) })
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(text = uiStyle.desc, fontSize = 11.sp, color = DragonCatBlue.PrimaryBlue, lineHeight = 15.sp)
        Spacer(Modifier.height(6.dp))
        Text(
            text = "「原生安卓」= Material 3 原生组件风格（纯色表面、标准按钮 / 开关 / 滑块），更接近系统自带应用；选中后设置页本身也会换成原生样式。",
            fontSize = 10.sp,
            color = DragonCatBlue.TextSecondary,
            lineHeight = 14.sp
        )
        if (uiStyle == UiStyle.NATIVE) {
            Spacer(Modifier.height(8.dp))
            SwitchRow(
                label = "深色模式",
                desc = "仅原生安卓风格生效：深色 Material 3 主题",
                checked = nativeDark,
                onChange = onSetNativeDark
            )
        }
    }

    Spacer(Modifier.height(12.dp))
    SectionTitle("背景图")
    SettingsCard {
        Text(
            text = if (useCustomBackground) "当前使用自定义背景图" else "当前使用内置默认背景",
            fontSize = 12.sp,
            color = DragonCatBlue.TextSecondary
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PillButton(text = "选择图片", filled = true, onClick = onPickBackground)
            if (useCustomBackground) {
                PillButton(text = "恢复默认背景", onClick = onClearBackground)
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = "调用系统相册选择器（Android 13+ 内置），不需要任何存储权限。选中的图片会保存到应用目录，重启不会丢失。",
            fontSize = 10.sp,
            color = DragonCatBlue.TextSecondary,
            lineHeight = 14.sp
        )
    }

    Spacer(Modifier.height(12.dp))
    SectionTitle("字体")
    SettingsCard {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppFont.entries.forEach { f ->
                ChoiceChip(text = f.label, selected = f == font, onClick = { onSelectFont(f) })
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = "12.34  0.00  ao5",
            fontFamily = font.fontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 20.sp,
            color = palette.color
        )
    }

    Spacer(Modifier.height(12.dp))
    SectionTitle("字体颜色")
    SettingsCard {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FontPalette.entries.forEach { p ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onSelectPalette(p) }
                        .padding(2.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(p.color)
                            .border(
                                width = if (p == palette) 2.dp else 0.dp,
                                color = if (p == palette) DragonCatBlue.TextPrimary else Color.Transparent,
                                shape = RoundedCornerShape(8.dp)
                            )
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(text = p.label, fontSize = 9.sp, color = DragonCatBlue.TextSecondary)
                }
            }
        }
    }

    Spacer(Modifier.height(12.dp))
    SectionTitle("材质")
    SettingsCard {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassMode.entries.forEach { m ->
                ChoiceChip(
                    text = m.label,
                    selected = m == glassMode,
                    onClick = { onSelectGlassMode(m) }
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = "毛玻璃＝强模糊高透；云母＝轻模糊较实；关闭＝原来的淡蓝实色",
            fontSize = 10.sp,
            color = DragonCatBlue.TextSecondary
        )

        if (glassMode != GlassMode.SOLID) {
            Spacer(Modifier.height(12.dp))
            SliderRow(
                label = "面板模糊",
                value = glassBlur,
                range = 0f..40f,
                suffix = "dp",
                onChange = onGlassBlurChange
            )
        }

        Spacer(Modifier.height(10.dp))
        SliderRow(
            label = "背景模糊",
            value = bgBlur,
            range = 0f..40f,
            suffix = "dp",
            onChange = onBgBlurChange
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "背景模糊设为 0 时背景保持清晰通亮，只让面板本身做磨砂。",
            fontSize = 10.sp,
            color = DragonCatBlue.TextSecondary
        )
    }
}

// ---------------- 功能 ----------------

@Composable
private fun FeaturesSection(
    perfMode: PerfMode,
    onSelectPerfMode: (PerfMode) -> Unit,
    scrambleHintOn: Boolean,
    onSetScrambleHint: (Boolean) -> Unit,
    sidebarEntries: List<SidebarEntry>,
    showMillis: Boolean,
    autoNextScramble: Boolean,
    hideRunningTime: Boolean,
    keepScreenOn: Boolean,
    soundCue: Boolean,
    vibrateCue: Boolean,
    holdDelayMs: Long,
    inspectionOn: Boolean,
    onMoveSidebar: (Int, Int) -> Unit,
    onSetSidebarVisible: (SidebarItem, Boolean) -> Unit,
    onResetSidebar: () -> Unit,
    onSetShowMillis: (Boolean) -> Unit,
    onSetAutoNextScramble: (Boolean) -> Unit,
    onSetHideRunningTime: (Boolean) -> Unit,
    onSetKeepScreenOn: (Boolean) -> Unit,
    onSetSoundCue: (Boolean) -> Unit,
    onSetVibrateCue: (Boolean) -> Unit,
    onSetHoldDelayMs: (Long) -> Unit,
    onSetInspectionOn: (Boolean) -> Unit,
    onExport: () -> Unit,
    onImport: () -> Unit,
    onResetCards: () -> Unit
) {
    SectionTitle("性能调节")
    SettingsCard {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PerfMode.entries.forEach { m ->
                ChoiceChip(
                    text = m.label,
                    selected = m == perfMode,
                    onClick = { onSelectPerfMode(m) }
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(text = perfMode.desc, fontSize = 11.sp, color = DragonCatBlue.PrimaryBlue)
        Spacer(Modifier.height(6.dp))
        Text(
            text = "调低档位会关掉背景取景模糊与边缘呼吸高光，动画只保留最短淡入 —— 老机型或发热时选「低」最稳。",
            fontSize = 10.sp,
            color = DragonCatBlue.TextSecondary,
            lineHeight = 14.sp
        )
    }

    Spacer(Modifier.height(12.dp))
    SectionTitle("计时")
    SettingsCard {
        Text("计时精度", fontSize = 11.sp, color = DragonCatBlue.TextPrimary)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChoiceChip(text = "0.01 秒", selected = !showMillis, onClick = { onSetShowMillis(false) })
            ChoiceChip(text = "0.001 秒", selected = showMillis, onClick = { onSetShowMillis(true) })
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = if (showMillis) "显示到毫秒，例如 12.345（计时内部本来就按毫秒记录）" else "显示到百分之一秒，例如 12.34",
            fontSize = 10.sp,
            color = DragonCatBlue.TextSecondary
        )

        Spacer(Modifier.height(10.dp))
        Text("按住多久变绿", fontSize = 11.sp, color = DragonCatBlue.TextPrimary)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HoldDelayOptions.forEach { (ms, label) ->
                ChoiceChip(text = label, selected = holdDelayMs == ms, onClick = { onSetHoldDelayMs(ms) })
            }
        }
        Spacer(Modifier.height(4.dp))
        Text("按住计时区后要等多久变绿才能松手开始（松手前变绿，计时才准确）", fontSize = 10.sp, color = DragonCatBlue.TextSecondary)

        Spacer(Modifier.height(8.dp))
        SwitchRow(
            label = "WCA 15 秒观察",
            desc = "开表前先倒计时 15 秒（8 / 12 秒提示），超过 15 秒自动 +2，超过 17 秒 DNF",
            checked = inspectionOn,
            onChange = onSetInspectionOn
        )
        SwitchRow(
            label = "停表后自动换新打乱",
            desc = "关闭后停表仍保留当前公式，方便重做同一条打乱",
            checked = autoNextScramble,
            onChange = onSetAutoNextScramble
        )
        SwitchRow(
            label = "计时中隐藏数字",
            desc = "只看魔方不看表，停表后才显示成绩（专注模式）",
            checked = hideRunningTime,
            onChange = onSetHideRunningTime
        )
        SwitchRow(
            label = "计时时屏幕常亮",
            desc = "计时进行中不自动熄屏",
            checked = keepScreenOn,
            onChange = onSetKeepScreenOn
        )
        SwitchRow(
            label = "停表提示音",
            desc = "停表时「嘀」一声",
            checked = soundCue,
            onChange = onSetSoundCue
        )
        SwitchRow(
            label = "停表震动",
            desc = "停表时轻震一下（适合静音环境）",
            checked = vibrateCue,
            onChange = onSetVibrateCue
        )
    }

    Spacer(Modifier.height(12.dp))
    SectionTitle("侧栏")
    SettingsCard {
        Text(
            text = "左侧栏图标（最上面的秒表固定）：可以调顺序、隐藏不常用的项。",
            fontSize = 10.sp,
            color = DragonCatBlue.TextSecondary,
            lineHeight = 14.sp
        )
        Spacer(Modifier.height(8.dp))
        sidebarEntries.forEachIndexed { index, entry ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = entry.item.label,
                    modifier = Modifier.weight(1f),
                    fontSize = 12.sp,
                    color = if (entry.visible) DragonCatBlue.TextPrimary else DragonCatBlue.TextSecondary
                )
                MiniBtn(text = "↑", enabled = index > 0) { onMoveSidebar(index, -1) }
                Spacer(Modifier.width(4.dp))
                MiniBtn(text = "↓", enabled = index < sidebarEntries.lastIndex) { onMoveSidebar(index, 1) }
                Spacer(Modifier.width(6.dp))
                ChoiceChip(
                    text = if (entry.visible) "显示" else "隐藏",
                    selected = entry.visible,
                    onClick = { onSetSidebarVisible(entry.item, !entry.visible) }
                )
            }
            if (index < sidebarEntries.lastIndex) Spacer(Modifier.height(6.dp))
        }
        Spacer(Modifier.height(10.dp))
        PillButton(text = "恢复默认侧栏", onClick = onResetSidebar)
    }

    Spacer(Modifier.height(12.dp))
    SectionTitle("打乱公式")
    SettingsCard {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChoiceChip(text = "中文口诀", selected = scrambleHintOn, onClick = { onSetScrambleHint(true) })
            ChoiceChip(text = "关闭", selected = !scrambleHintOn, onClick = { onSetScrambleHint(false) })
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = if (scrambleHintOn) {
                "公式上方显示「上 勾 回 …」这类中文口诀，下面那行才是标准字母。"
            } else {
                "只显示标准字母公式，字号会自动放大一些。"
            },
            fontSize = 10.sp,
            color = DragonCatBlue.TextSecondary,
            lineHeight = 14.sp
        )
    }

    Spacer(Modifier.height(12.dp))
    SectionTitle("成绩数据")
    SettingsCard {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PillButton(text = "导出成绩文件", filled = true, onClick = onExport)
            PillButton(text = "导入成绩文件", onClick = onImport)
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = "每次停表都会自动备份一份到 下载/CTimer2/ctimer2_scores.json。换包名重装后，用「导入成绩文件」选中这个文件即可恢复全部列表和成绩。",
            fontSize = 10.sp,
            color = DragonCatBlue.TextSecondary,
            lineHeight = 14.sp
        )
    }

    Spacer(Modifier.height(12.dp))
    SectionTitle("布局")
    SettingsCard {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PillButton(text = "重置卡片位置", onClick = onResetCards)
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = "把 Logo 卡与成绩卡拖回默认位置。长按卡片可以随意拖动，位置会记住。",
            fontSize = 10.sp,
            color = DragonCatBlue.TextSecondary,
            lineHeight = 14.sp
        )
    }
}

// ---------------- 关于 ----------------

@Composable
private fun AboutSection(
    versionName: String,
    onCheckUpdate: () -> Unit
) {
    SettingsCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "撰稿 / 开发：@Boziwan",
                fontSize = 12.sp,
                color = DragonCatBlue.TextSecondary,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(14.dp))
            Text(
                text = "BOZIWAN™",
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 3.sp,
                color = DragonCatBlue.PrimaryBlue,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(14.dp))
            Text(
                text = "使用 Deepseek V4.1Flash",
                fontSize = 12.sp,
                color = DragonCatBlue.TextSecondary,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(18.dp))
            Box(
                Modifier
                    .width(46.dp)
                    .height(1.dp)
                    .background(DragonCatBlue.Divider)
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = "CTimer2 · 魔方计时器 · v${versionName.ifBlank { "—" }}",
                fontSize = 10.sp,
                color = DragonCatBlue.TextSecondary
            )
            Spacer(Modifier.height(14.dp))
            // 应用内更新入口：手动检查不受 24 小时限频，会立刻给出「已是最新 / 发现新版」
            PillButton(text = "检查更新", filled = true, onClick = onCheckUpdate)
        }
    }
}

// ---------------- 通用小组件 ----------------

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold,
        color = DragonCatBlue.TextSecondary,
        modifier = Modifier.padding(start = 4.dp, bottom = 6.dp)
    )
}

@Composable
private fun SettingsCard(content: @Composable ColumnScope.() -> Unit) {
    FrostedGlass(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        tintAlphaShift = -0.08f
    ) {
        Column(modifier = Modifier.padding(12.dp), content = content)
    }
}

@Composable
private fun PillButton(text: String, filled: Boolean = false, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (filled) DragonCatBlue.PrimaryBlue else DragonCatBlue.CardSurface)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(
            text = text,
            fontSize = 12.sp,
            color = if (filled) Color.White else DragonCatBlue.TextPrimary
        )
    }
}

@Composable
private fun ChoiceChip(text: String, selected: Boolean, onClick: () -> Unit) {
    val bg by animateColorAsState(
        targetValue = if (selected) DragonCatBlue.PrimaryBlue else DragonCatBlue.CardSurface,
        animationSpec = tween(160),
        label = "chipBg"
    )
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 6.dp)
    ) {
        Text(
            text = text,
            fontSize = 11.5.sp,
            color = if (selected) Color.White else DragonCatBlue.TextPrimary
        )
    }
}

@Composable
private fun SliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    suffix: String,
    onChange: (Float) -> Unit
) {
    // 2.13.4：滑块改为全局实时生效——拖动时每一格都直接写回全局 ViewModel 状态
    // （两个主题共用同一份值，写盘由 ViewModel 做 300ms 防抖）。
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            fontSize = 11.sp,
            color = DragonCatBlue.TextPrimary,
            modifier = Modifier.width(58.dp)
        )
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = "${value.toInt()}$suffix",
            fontSize = 10.sp,
            color = DragonCatBlue.TextSecondary,
            modifier = Modifier.width(38.dp),
            textAlign = TextAlign.End
        )
    }
}

/** 按住时长的可选项（毫秒 → 展示文案） */
private val HoldDelayOptions = listOf(
    250L to "0.25 秒",
    400L to "0.4 秒",
    600L to "0.6 秒",
    800L to "0.8 秒"
)

@Composable
private fun SwitchRow(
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
            Text(text = label, fontSize = 12.sp, color = DragonCatBlue.TextPrimary)
            if (!desc.isNullOrBlank()) {
                Text(text = desc, fontSize = 10.sp, color = DragonCatBlue.TextSecondary, lineHeight = 13.sp)
            }
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun MiniBtn(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(DragonCatBlue.CardSurface)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 5.dp)
    ) {
        Text(
            text = text,
            fontSize = 11.sp,
            color = if (enabled) DragonCatBlue.TextPrimary else DragonCatBlue.TextSecondary.copy(alpha = 0.4f)
        )
    }
}
