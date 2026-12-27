package com.ctimer2.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ctimer2.ui.theme.DragonCatBlue
import com.ctimer2.util.Stats
import com.ctimer2.util.Summary

/** 成绩总评独立页面：全屏、可滚动、左上角返回；含 WCA 统计、趋势图与手动录入 */
@Composable
fun SummaryPage(
    summary: Summary,
    wca: Stats.WcaStats,
    sessionName: String,
    onBack: () -> Unit,
    onAddManual: (String) -> Boolean,
    modifier: Modifier = Modifier
) {
    val scroll = rememberScrollState()
    var showManual by remember { mutableStateOf(false) }

    FrostedGlass(
        modifier = modifier.fillMaxSize(),
        shape = RectangleShape,
        showBorder = false,
        tintAlphaShift = -0.14f
    ) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(20.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(DragonCatBlue.CardSurface)
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center
            ) {
                BackArrow(tint = DragonCatBlue.TextPrimary)
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "成绩总评",
                    style = MaterialTheme.typography.titleLarge,
                    color = DragonCatBlue.TextPrimary
                )
                Text(
                    sessionName,
                    style = MaterialTheme.typography.labelSmall,
                    color = DragonCatBlue.TextSecondary
                )
            }
            // 手动录入成绩（外接 Stackmat / 忘记按表时补录）
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(DragonCatBlue.CardSurface)
                    .clickable { showManual = true }
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("手动添加", fontSize = 12.sp, color = DragonCatBlue.PrimaryBlue)
            }
        }

        Spacer(Modifier.height(20.dp))

        SummaryCard(
            summary = summary,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(12.dp))

        // ---- WCA 统计卡片 ----
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(DragonCatBlue.CardSurface)
                .padding(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "WCA 统计",
                    style = MaterialTheme.typography.titleMedium,
                    color = DragonCatBlue.TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "今日 ${wca.todayCount} 条 · 连续 ${wca.streakDays} 天",
                    style = MaterialTheme.typography.labelSmall,
                    color = DragonCatBlue.PrimaryBlue
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WcaBox("单次最佳", wca.bestMs?.let { Stats.format(it) } ?: "--", DragonCatBlue.ResultBetter, Modifier.weight(1f))
                WcaBox("mo3", wca.mo3.text, DragonCatBlue.TextPrimary, Modifier.weight(1f))
                WcaBox("ao5", wca.ao5.text, DragonCatBlue.TextPrimary, Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WcaBox("ao12", wca.ao12.text, DragonCatBlue.TextPrimary, Modifier.weight(1f))
                WcaBox("ao50", wca.ao50.text, DragonCatBlue.TextPrimary, Modifier.weight(1f))
                WcaBox("ao100", wca.ao100.text, DragonCatBlue.TextPrimary, Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = "共 ${wca.total} 条 · DNF ${wca.dnfCount} 条 · +2 已计入成绩；点成绩列表里任意一条可改 +2 / DNF",
                fontSize = 10.sp,
                color = DragonCatBlue.TextSecondary
            )
        }

        Spacer(Modifier.height(12.dp))

        // ---- 成绩趋势图 ----
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(DragonCatBlue.CardSurface)
                .padding(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "成绩趋势",
                    style = MaterialTheme.typography.titleMedium,
                    color = DragonCatBlue.TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "最近 ${wca.trend.size} 次",
                    style = MaterialTheme.typography.labelSmall,
                    color = DragonCatBlue.TextSecondary
                )
            }
            Spacer(Modifier.height(8.dp))
            TrendChart(
                points = wca.trend,
                lineColor = DragonCatBlue.PrimaryBlue,
                fillColor = DragonCatBlue.PrimaryBlue.copy(alpha = 0.14f),
                gridColor = DragonCatBlue.Divider,
                dnfColor = DragonCatBlue.ResultWorse,
                bestColor = DragonCatBlue.ResultBetter,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "绿点 = 本列表最佳；红点 = DNF（画在顶部）；越往下越快",
                fontSize = 10.sp,
                color = DragonCatBlue.TextSecondary
            )
        }

        Spacer(Modifier.height(16.dp))

        Text(
            text = summaryHint(summary),
            style = MaterialTheme.typography.bodyMedium,
            color = DragonCatBlue.TextSecondary
        )

        Spacer(Modifier.height(24.dp))
    }
    }

    if (showManual) {
        ManualSolveDialog(
            onDismiss = { showManual = false },
            onConfirm = { text ->
                val ok = onAddManual(text)
                if (ok) showManual = false
                ok
            }
        )
    }
}

@Composable
private fun WcaBox(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(DragonCatBlue.CardSurfaceAlt)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = DragonCatBlue.TextSecondary)
        Spacer(Modifier.height(2.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium, color = color)
    }
}

/** 手动录入成绩弹窗：支持 "12.34" 或 "1:02.50" 两种写法 */
@Composable
private fun ManualSolveDialog(
    onDismiss: () -> Unit,
    onConfirm: (String) -> Boolean
) {
    var text by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("手动添加成绩", fontSize = 16.sp, color = DragonCatBlue.TextPrimary) },
        text = {
            Column {
                Text(
                    "输入秒数，例如 12.34；超过一分钟写 1:02.50",
                    fontSize = 11.sp,
                    color = DragonCatBlue.TextSecondary
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = {
                        text = it
                        error = null
                    },
                    placeholder = { Text("12.34", fontSize = 14.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                error?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(it, fontSize = 11.sp, color = DragonCatBlue.ResultWorse)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (text.isBlank()) {
                    error = "请输入成绩"
                } else if (!onConfirm(text)) {
                    error = "格式不对：例如 12.34 或 1:02.50（需大于 0 且不超过 1 小时）"
                }
            }) { Text("添加", color = DragonCatBlue.PrimaryBlue) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消", color = DragonCatBlue.TextSecondary) }
        }
    )
}

private fun summaryHint(s: Summary): String = when {
    s.count == 0 -> "还没有成绩，先去测几把吧。"
    s.count < 5 -> "成绩还少，近 5 次平均和进步率要再多测几条才准。"
    s.consistencyScore >= 80 -> "稳定性很好，节奏控制得不错。"
    s.consistencyScore >= 60 -> "稳定性中等，注意别忽快忽慢。"
    else -> "波动偏大，可以先放慢速度求稳再提速。"
}

@Composable
private fun BackArrow(tint: Color) {
    Canvas(Modifier.size(18.dp)) {
        val w = size.width
        val h = size.height
        val stroke = 2.dp.toPx()
        drawLine(
            color = tint,
            start = androidx.compose.ui.geometry.Offset(w * 0.62f, 0f),
            end = androidx.compose.ui.geometry.Offset(w * 0.22f, h / 2f),
            strokeWidth = stroke
        )
        drawLine(
            color = tint,
            start = androidx.compose.ui.geometry.Offset(w * 0.22f, h / 2f),
            end = androidx.compose.ui.geometry.Offset(w * 0.62f, h),
            strokeWidth = stroke
        )
    }
}