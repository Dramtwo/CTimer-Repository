package com.ctimer2.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.ctimer2.ui.theme.DragonCatBlue
import com.ctimer2.util.Changelog

/**
 * 更新日志弹窗：每次版本号变化后进入 App 弹一次。
 * 底部两个操作：「下次不再提醒」永久关闭，「确定」只关这一次（下个版本还会弹）。
 */
@Composable
fun ChangelogDialog(
    entry: Changelog.Entry,
    onConfirm: () -> Unit,
    onMute: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .zIndex(9f)
            .background(Color(0x99000000))
            .pointerInput(Unit) {
                // 吃掉所有手势，避免穿透到下面的计时界面
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    while (true) {
                        val ev = awaitPointerEvent()
                        ev.changes.forEach { it.consume() }
                        if (ev.changes.none { it.pressed }) break
                    }
                }
            }
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .widthIn(max = 620.dp)
                .fillMaxWidth(0.82f)
        ) {
            FrostedGlass(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                tintAlphaShift = 0.10f,
                highlighted = true
            ) {
                Column(modifier = Modifier.padding(horizontal = 30.dp, vertical = 26.dp)) {
                    Text(
                        text = "发现新版本 ${entry.versionName}",
                        fontSize = 23.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = DragonCatBlue.TextPrimary
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = entry.title,
                        fontSize = 13.sp,
                        color = DragonCatBlue.PrimaryBlue
                    )
                    Spacer(Modifier.height(16.dp))
                    entry.items.forEach { line ->
                        Row(modifier = Modifier.padding(bottom = 8.dp)) {
                            Text(
                                text = "·",
                                fontSize = 14.sp,
                                color = DragonCatBlue.PrimaryBlue,
                                modifier = Modifier.padding(end = 8.dp)
                            )
                            Text(
                                text = line,
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                                color = DragonCatBlue.TextSecondary,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = onMute, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) {
                            Text(
                                "下次不再提醒",
                                fontSize = 13.sp,
                                color = DragonCatBlue.TextSecondary.copy(alpha = 0.8f)
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        Button(
                            onClick = onConfirm,
                            modifier = Modifier.height(42.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = DragonCatBlue.PrimaryBlue,
                                contentColor = Color.White
                            )
                        ) {
                            Text("确定", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
        }
    }
}
