package com.ctimer2.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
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
import com.ctimer2.ui.UpdateState
import com.ctimer2.ui.theme.DragonCatBlue
import com.ctimer2.util.AppUpdate
import java.util.Locale

/**
 * 应用内更新弹窗。
 *
 * 一个弹窗走完全流程：发现有新版 → 下载（带进度）→ 校验通过 → 拉起系统安装器。
 * 状态全部由 [UpdateState] 驱动，避免「按钮写着下载但其实已经在下载」这种矛盾状态。
 */
@Composable
fun UpdateDialog(
    state: UpdateState,
    currentVersion: String,
    onDownload: () -> Unit,
    onInstall: () -> Unit,
    onCancelDownload: () -> Unit,
    onDismiss: () -> Unit,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier
) {
    val info: AppUpdate.Candidate? = when (state) {
        is UpdateState.Available -> state.info
        is UpdateState.Downloading -> state.info
        is UpdateState.Ready -> state.info
        is UpdateState.Failed -> state.info
        else -> null
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .zIndex(10f)
            .background(Color(0x99000000))
            .pointerInput(Unit) {
                // 吃掉所有手势，别让下面的计时界面收到 touch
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
                .widthIn(max = 640.dp)
                .fillMaxWidth(0.84f)
        ) {
            FrostedGlass(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                tintAlphaShift = 0.10f,
                highlighted = true
            ) {
                Column(modifier = Modifier.padding(horizontal = 30.dp, vertical = 24.dp)) {
                    when (state) {
                        is UpdateState.Checking -> CheckingBody()
                        is UpdateState.UpToDate -> UpToDateBody(onDismiss)
                        else -> CandidateBody(
                            state = state,
                            info = info,
                            currentVersion = currentVersion,
                            onDownload = onDownload,
                            onInstall = onInstall,
                            onCancelDownload = onCancelDownload,
                            onDismiss = onDismiss,
                            onSkip = onSkip
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CheckingBody() {
    Text(
        text = "正在检查更新",
        fontSize = 22.sp,
        fontWeight = FontWeight.SemiBold,
        color = DragonCatBlue.TextPrimary
    )
    Spacer(Modifier.height(6.dp))
    Text(
        text = "正在向 GitHub 查询最新版本…",
        fontSize = 13.sp,
        color = DragonCatBlue.TextSecondary
    )
    Spacer(Modifier.height(18.dp))
    LinearProgressIndicator(
        modifier = Modifier.fillMaxWidth().height(4.dp),
        color = DragonCatBlue.PrimaryBlue,
        trackColor = DragonCatBlue.Divider
    )
}

@Composable
private fun UpToDateBody(onDismiss: () -> Unit) {
    Text(
        text = "已是最新版本",
        fontSize = 22.sp,
        fontWeight = FontWeight.SemiBold,
        color = DragonCatBlue.TextPrimary
    )
    Spacer(Modifier.height(6.dp))
    Text(
        text = "当前已经是最新的发布版，不用更新。",
        fontSize = 13.sp,
        color = DragonCatBlue.TextSecondary
    )
    Spacer(Modifier.height(18.dp))
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Button(
            onClick = onDismiss,
            modifier = Modifier.height(42.dp),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = DragonCatBlue.PrimaryBlue,
                contentColor = Color.White
            )
        ) {
            Text("好", fontSize = 15.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun CandidateBody(
    state: UpdateState,
    info: AppUpdate.Candidate?,
    currentVersion: String,
    onDownload: () -> Unit,
    onInstall: () -> Unit,
    onCancelDownload: () -> Unit,
    onDismiss: () -> Unit,
    onSkip: () -> Unit
) {
    val downloading = state is UpdateState.Downloading
    val ready = state is UpdateState.Ready
    val failed = state as? UpdateState.Failed

    Text(
        text = if (info != null) "发现新版本 ${info.versionName}" else "更新出现问题",
        fontSize = 23.sp,
        fontWeight = FontWeight.SemiBold,
        color = DragonCatBlue.TextPrimary
    )
    Spacer(Modifier.height(4.dp))
    Text(
        text = if (info != null) "当前 $currentVersion  ·  安装包 ${AppUpdate.formatSize(info.size)}" else "",
        fontSize = 12.sp,
        color = DragonCatBlue.PrimaryBlue
    )

    if (info?.notes?.isNotBlank() == true) {
        Spacer(Modifier.height(12.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 190.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text(
                text = info.notes,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = DragonCatBlue.TextSecondary
            )
        }
    }

    if (failed != null) {
        Spacer(Modifier.height(12.dp))
        Text(
            text = failed.message,
            fontSize = 13.sp,
            lineHeight = 19.sp,
            color = Color(0xFFD2554F)
        )
    }

    if (state is UpdateState.Downloading) {
        Spacer(Modifier.height(14.dp))
        LinearProgressIndicator(
            progress = { state.progress },
            modifier = Modifier.fillMaxWidth().height(5.dp),
            color = DragonCatBlue.PrimaryBlue,
            trackColor = DragonCatBlue.Divider
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = String.format(Locale.US, "正在下载 %d%%", (state.progress * 100).toInt()),
            fontSize = 12.sp,
            color = DragonCatBlue.TextSecondary
        )
    }

    if (ready) {
        Spacer(Modifier.height(12.dp))
        Text(
            text = "已下载并通过校验（签名与当前版本一致），点「安装」交给系统安装器。",
            fontSize = 12.sp,
            lineHeight = 18.sp,
            color = DragonCatBlue.TextSecondary
        )
    }

    Spacer(Modifier.height(16.dp))
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (!downloading) {
            TextButton(onClick = onSkip, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) {
                Text("跳过此版本", fontSize = 13.sp, color = DragonCatBlue.TextSecondary.copy(alpha = 0.85f))
            }
        }
        Spacer(Modifier.weight(1f))
        if (!downloading) {
            TextButton(onClick = onDismiss, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)) {
                Text("稍后", fontSize = 14.sp, color = DragonCatBlue.TextSecondary)
            }
            Spacer(Modifier.width(8.dp))
        }
        Button(
            onClick = when {
                ready -> onInstall
                downloading -> onCancelDownload
                else -> onDownload
            },
            modifier = Modifier.height(42.dp),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = DragonCatBlue.PrimaryBlue,
                contentColor = Color.White
            )
        ) {
            Text(
                text = when {
                    ready -> "安装"
                    downloading -> "取消下载"
                    failed != null -> "重试"
                    else -> "下载并安装"
                },
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}
