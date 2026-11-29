package com.ctimer2.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.ctimer2.ui.theme.DragonCatBlue

/** 拦截所有手势：引导层 / 弹窗层下面的计时区不能被误触 */
private fun Modifier.blockGestures(): Modifier = pointerInput(Unit) {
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

/**
 * 第一次进入 App 的引导卡片：左边默认头像，右边标题 + 用户名输入 + 创建按钮。
 * 创建后由 ViewModel 负责记下引导状态并同步该用户的云端成绩。
 */
@Composable
fun OnboardingCard(
    onCreate: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var name by remember { mutableStateOf("") }
    val canCreate = name.trim().isNotEmpty()

    Box(
        modifier = modifier
            .fillMaxSize()
            .zIndex(8f)
            .background(Color(0x99000000))
            .blockGestures()
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .widthIn(max = 640.dp)
                .fillMaxWidth(0.86f)
        ) {
            FrostedGlass(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(28.dp),
                tintAlphaShift = 0.10f,
                highlighted = true
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 34.dp, vertical = 30.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // 左：默认头像
                    DefaultAvatar(Modifier.size(112.dp))
                    Spacer(Modifier.width(32.dp))
                    // 右：文案 + 输入 + 按钮
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "Hi，欢迎使用 CTimer",
                            fontSize = 30.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = DragonCatBlue.TextPrimary
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "让我们先设置一个用户",
                            fontSize = 15.sp,
                            color = DragonCatBlue.TextSecondary
                        )
                        Spacer(Modifier.height(18.dp))
                        OutlinedTextField(
                            value = name,
                            onValueChange = { if (it.length <= 20) name = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            placeholder = { Text("输入用户名，例如 Boziwan", fontSize = 14.sp) },
                            shape = RoundedCornerShape(12.dp),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { if (canCreate) onCreate(name) }),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = DragonCatBlue.PrimaryBlue,
                                unfocusedBorderColor = DragonCatBlue.PrimaryBlue.copy(alpha = 0.35f),
                                focusedContainerColor = Color(0xCCFFFFFF),
                                unfocusedContainerColor = Color(0x99FFFFFF),
                                focusedTextColor = DragonCatBlue.TextPrimary,
                                unfocusedTextColor = DragonCatBlue.TextPrimary,
                                cursorColor = DragonCatBlue.PrimaryBlue
                            )
                        )
                        Spacer(Modifier.height(16.dp))
                        Button(
                            onClick = { if (canCreate) onCreate(name) },
                            enabled = canCreate,
                            modifier = Modifier.height(44.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = DragonCatBlue.PrimaryBlue,
                                contentColor = Color.White,
                                disabledContainerColor = DragonCatBlue.PrimaryBlue.copy(alpha = 0.35f)
                            )
                        ) {
                            Text("创建新用户", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        }
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = "用户名就是身份，创建后会同步这个账号在云端的成绩",
                            fontSize = 12.sp,
                            color = DragonCatBlue.TextSecondary.copy(alpha = 0.85f)
                        )
                    }
                }
            }
        }
    }
}

/** 默认头像：淡蓝渐变圆 + 简笔人形，不用图片资源 */
@Composable
private fun DefaultAvatar(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(
                Brush.verticalGradient(
                    listOf(
                        DragonCatBlue.PrimaryBlueLight.copy(alpha = 0.55f),
                        DragonCatBlue.PrimaryBlue.copy(alpha = 0.30f)
                    )
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        IconUser(
            tint = DragonCatBlue.PrimaryBlue.copy(alpha = 0.9f),
            iconSize = 58.dp
        )
    }
}
