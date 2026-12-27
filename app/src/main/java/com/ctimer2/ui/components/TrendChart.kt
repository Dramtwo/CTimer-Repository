package com.ctimer2.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

/**
 * 成绩趋势折线图（纯 Canvas 绘制，无第三方依赖）。
 * [points] 按时间从旧到新排列，null 表示该次为 DNF（画在顶部用 [dnfColor] 标出，不连线）。
 */
@Composable
fun TrendChart(
    points: List<Long?>,
    lineColor: Color,
    fillColor: Color,
    gridColor: Color,
    dnfColor: Color,
    bestColor: Color,
    modifier: Modifier = Modifier
) {
    if (points.size < 2) {
        Box(
            modifier = modifier.height(120.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "至少需要 2 条成绩才能画趋势图",
                style = MaterialTheme.typography.bodySmall,
                color = lineColor.copy(alpha = 0.6f)
            )
        }
        return
    }
    val valid = points.filterNotNull()
    val minV = valid.minOrNull() ?: 0L
    val maxV = valid.maxOrNull() ?: 1L
    val span = (maxV - minV).coerceAtLeast(1L).toFloat()

    Canvas(modifier = modifier.fillMaxWidth().height(150.dp)) {
        val w = size.width
        val h = size.height
        val padTop = 10.dp.toPx()
        val padBottom = 10.dp.toPx()
        val padX = 6.dp.toPx()
        val left = padX
        val right = w - padX
        val plotH = h - padTop - padBottom

        // 三条水平参考线
        for (i in 0..2) {
            val y = padTop + plotH * i / 2f
            drawLine(
                color = gridColor,
                start = Offset(left, y),
                end = Offset(right, y),
                strokeWidth = 1.dp.toPx() * 0.6f
            )
        }

        fun xAt(i: Int): Float =
            left + (right - left) * i / (points.size - 1).coerceAtLeast(1).toFloat()

        fun yAt(v: Long): Float =
            padTop + plotH * (1f - (v - minV) / span)

        // 连续段（遇到 DNF 断开）逐段画：浅色面积 + 折线
        val strokeW = 2.dp.toPx()
        var i = 0
        while (i < points.size) {
            if (points[i] == null) {
                i++
                continue
            }
            val runStart = i
            val run = ArrayList<Int>()
            while (i < points.size && points[i] != null) {
                run.add(i)
                i++
            }
            if (run.size >= 2) {
                val linePath = Path()
                val areaPath = Path()
                run.forEachIndexed { k, idx ->
                    val x = xAt(idx)
                    val y = yAt(points[idx]!!)
                    if (k == 0) {
                        linePath.moveTo(x, y)
                        areaPath.moveTo(x, padTop + plotH)
                        areaPath.lineTo(x, y)
                    } else {
                        linePath.lineTo(x, y)
                        areaPath.lineTo(x, y)
                    }
                }
                val lastX = xAt(run.last())
                areaPath.lineTo(lastX, padTop + plotH)
                areaPath.close()
                drawPath(areaPath, fillColor)
                drawPath(
                    linePath,
                    lineColor,
                    style = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }
            // 只有一个点的段也把点画出来（下面统一画点）
            if (runStart < 0) break
        }

        // 数据点：最佳成绩绿色大点，其余主题色小点，DNF 红点贴顶
        points.forEachIndexed { idx, v ->
            val x = xAt(idx)
            if (v == null) {
                drawCircle(dnfColor, radius = 2.5.dp.toPx(), center = Offset(x, padTop + 3.dp.toPx()))
            } else {
                val isBest = v == minV
                drawCircle(
                    color = if (isBest) bestColor else lineColor,
                    radius = if (isBest) 3.5.dp.toPx() else 2.2.dp.toPx(),
                    center = Offset(x, yAt(v))
                )
            }
        }
    }
}
