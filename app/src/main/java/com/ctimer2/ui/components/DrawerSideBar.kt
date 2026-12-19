package com.ctimer2.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.ctimer2.ui.SidebarEntry
import com.ctimer2.ui.SidebarItem
import com.ctimer2.ui.theme.DragonCatBlue

/**
 * 左侧竖直侧栏（56dp 宽，便于点击）。
 *
 * 顶部「秒表」图标固定（点它打开列表抽屉）；下面的项目由用户在
 * 「设置 → 功能 → 侧栏」里自定义：可以调整顺序、隐藏不常用的项。
 * 默认顺序：成绩总评 → 云端排行 → 导入 → 设置 → 用户中心。
 */
@Composable
fun DrawerSideBar(
    onOpen: () -> Unit,
    entries: List<SidebarEntry>,
    onItemClick: (SidebarItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val visible = entries.filter { it.visible }
    FrostedGlass(
        modifier = modifier
            .width(56.dp)
            .fillMaxHeight(),
        shape = RectangleShape,
        tintAlphaShift = 0.1f
    ) {
        // 秒表 + 可见项共 (visible.size + 1) 个格子：
        // 横屏矮屏按可用高度自动缩小格子，保证最底部的图标永远不会被挤出屏幕。
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val count = visible.size + 1
            // 固定占用：上下 padding 16 + 秒表下方分隔 21
            val fixed = 16.dp + 21.dp
            val gap = 3.dp
            val cell = ((maxHeight - fixed) / count - gap).coerceIn(22.dp, 44.dp)
            val iconSize = if (cell >= 34.dp) 22.dp else 19.dp

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // 顶部秒表图标加深，避免在浅色玻璃上看不清
                IconCell(onClick = onOpen, cell = cell) {
                    StopwatchIcon(tint = DragonCatBlue.PrimaryBlue, iconSize = iconSize)
                }

                Spacer(Modifier.height(8.dp))
                HLine()
                Spacer(Modifier.height(8.dp))

                visible.forEachIndexed { index, entry ->
                    if (index > 0) Spacer(Modifier.height(gap))
                    IconCell(
                        onClick = { onItemClick(entry.item) },
                        cell = cell,
                        iconSize = iconSize,
                        // 用户中心给一块淡蓝底 + 描边，视觉上更显眼、更好点
                        highlighted = entry.item == SidebarItem.USER
                    ) {
                        SidebarIcon(entry.item, iconSize)
                    }
                }
            }
        }
    }
}

/** 按项目类型画对应图标 */
@Composable
fun SidebarIcon(item: SidebarItem, iconSize: Dp = 22.dp, tint: androidx.compose.ui.graphics.Color? = null) {
    when (item) {
        SidebarItem.SUMMARY -> if (tint != null) IconSummary(tint = tint, iconSize = iconSize) else IconSummary(iconSize = iconSize)
        SidebarItem.LEADERBOARD -> if (tint != null) IconCloud(tint = tint, iconSize = iconSize) else IconCloud(iconSize = iconSize)
        SidebarItem.IMPORT -> if (tint != null) IconImport(tint = tint, iconSize = iconSize) else IconImport(iconSize = iconSize)
        SidebarItem.SETTINGS -> if (tint != null) IconSettings(tint = tint, iconSize = iconSize) else IconSettings(iconSize = iconSize)
        SidebarItem.USER -> if (tint != null) IconUser(tint = tint, iconSize = iconSize) else IconUser(iconSize = iconSize)
    }
}

@Composable
private fun IconCell(
    onClick: () -> Unit,
    cell: Dp = 44.dp,
    iconSize: Dp = 22.dp,
    highlighted: Boolean = false,
    content: @Composable () -> Unit
) {
    // 按下时整格轻轻缩一下 + 底色变蓝，给一点「真的按到了」的反馈
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.85f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "cellScale"
    )
    val bg by animateColorAsState(
        targetValue = when {
            pressed -> DragonCatBlue.PrimaryBlue.copy(alpha = 0.34f)
            highlighted -> DragonCatBlue.PrimaryBlue.copy(alpha = 0.16f)
            else -> androidx.compose.ui.graphics.Color.Transparent
        },
        animationSpec = tween(150),
        label = "cellBg"
    )

    Box(
        modifier = Modifier
            .size(cell)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .then(
                if (highlighted) {
                    Modifier.border(
                        1.dp,
                        DragonCatBlue.PrimaryBlue.copy(alpha = 0.45f),
                        RoundedCornerShape(10.dp)
                    )
                } else Modifier
            )
            .clickable(
                interactionSource = interaction,
                indication = ripple(color = DragonCatBlue.PrimaryBlue),
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(Modifier.size(iconSize), contentAlignment = Alignment.Center) { content() }
    }
}

@Composable
private fun HLine() {
    Box(
        Modifier
            .width(30.dp)
            .height(1.dp)
            .background(DragonCatBlue.Divider)
    )
}