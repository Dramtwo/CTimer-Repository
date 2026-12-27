package com.ctimer2.ui.native

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ctimer2.network.RemoteScore
import com.ctimer2.util.Changelog
import com.ctimer2.ui.TimerViewModel
import com.ctimer2.ui.UpdateState
import com.ctimer2.ui.components.IconTrash
import com.ctimer2.ui.components.TrendChart
import com.ctimer2.ui.components.IconUser
import com.ctimer2.ui.theme.DragonCatBlue
import com.ctimer2.viewmodel.LeaderboardViewModel
import com.ctimer2.util.AppUpdate
import com.ctimer2.util.Stats
import java.util.Locale

/**
 * 原生 Material 3 风格的「全量套入」页面：
 * 成绩总评、云端排行、用户中心，以及首次引导 / 更新日志 / 应用内更新 三个浮层。
 *
 * 与毛玻璃版功能、文案、回调语义逐项对齐，只是全部改用 Scaffold / TopAppBar /
 * Surface / Card / OutlinedTextField / Button / AlertDialog 等系统原生组件，
 * 颜色全部取自 MaterialTheme.colorScheme，深浅色模式自动适配。
 */

// ---------------- 通用小组件 ----------------

@Composable
private fun NativeSurfaceCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(14.dp), content = content)
    }
}

/** 浮层遮罩：吃掉所有手势，别让下面的计时界面收到触摸（与毛玻璃版 blockGestures 一致） */
@Composable
private fun ModalScrim(content: @Composable BoxScope.() -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x99000000))
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    while (true) {
                        val ev = awaitPointerEvent()
                        ev.changes.forEach { it.consume() }
                        if (ev.changes.none { it.pressed }) break
                    }
                }
            },
        contentAlignment = Alignment.Center,
        content = content
    )
}

/** 浮层卡片的入场动效：淡入 + 轻微放大（120ms），让原生弹窗不那么生硬 */
@Composable
private fun ModalSurface(content: @Composable ColumnScope.() -> Unit) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val scale by animateFloatAsState(
        targetValue = if (shown) 1f else 0.92f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "modalScale"
    )
    val alpha by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = tween(160, easing = FastOutSlowInEasing),
        label = "modalAlpha"
    )
    Surface(
        modifier = Modifier
            .widthIn(max = 620.dp)
            .fillMaxWidth(0.84f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                this.alpha = alpha
            },
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 6.dp,
        shadowElevation = 10.dp
    ) {
        Column(modifier = Modifier.padding(horizontal = 26.dp, vertical = 22.dp), content = content)
    }
}

// ---------------- 原生成绩总评页 ----------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NativeSummaryScreen(vm: TimerViewModel, onBack: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val summary = vm.summary()
    val wca = vm.wcaStats()
    var showManual by remember { mutableStateOf(false) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("成绩总评", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = vm.currentSessionName,
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = { IconButton(onClick = onBack) { Text("←", fontSize = 20.sp) } },
                actions = {
                    TextButton(onClick = { showManual = true }) { Text("手动添加") }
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
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            NativeSurfaceCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "成绩总评",
                        style = MaterialTheme.typography.titleMedium,
                        color = scheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "共 ${summary.count} 次",
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant
                    )
                }

                if (summary.count == 0) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("还没有成绩", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                    }
                } else {
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NativeMetric("最佳", summary.bestMs?.let { Stats.format(it) } ?: "--", Color(0xFF2E9D5A), Modifier.weight(1f))
                        NativeMetric("最差", summary.worstMs?.let { Stats.format(it) } ?: "--", Color(0xFFD2554F), Modifier.weight(1f))
                        NativeMetric("平均", summary.avgMs?.let { Stats.format(it) } ?: "--", scheme.onSurface, Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NativeMetric("中位数", summary.medianMs?.let { Stats.format(it) } ?: "--", scheme.onSurface, Modifier.weight(1f))
                        NativeMetric("标准差", summary.stdDevMs?.let { Stats.format(it) } ?: "--", scheme.onSurfaceVariant, Modifier.weight(1f))
                        NativeMetric("稳定性", "${summary.consistencyScore}", scheme.primary, Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(12.dp))
                    HorizontalDivider(color = scheme.outlineVariant)
                    Spacer(Modifier.height(10.dp))
                    NativeLineItem("近 5 次平均", summary.recent5AvgMs?.let { Stats.format(it) } ?: "--")
                    NativeLineItem("近 12 次平均", summary.recent12AvgMs?.let { Stats.format(it) } ?: "--")
                    NativeLineItem("最早 10 次平均", summary.first10AvgMs?.let { Stats.format(it) } ?: "--")
                    summary.improvementPct?.let { pct ->
                        Spacer(Modifier.height(6.dp))
                        val better = pct >= 0
                        Text(
                            text = if (better) "近期进步 ${String.format(Locale.US, "%.1f", pct)}%"
                            else "近期退步 ${String.format(Locale.US, "%.1f", -pct)}%",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (better) Color(0xFF2E9D5A) else Color(0xFFD2554F)
                        )
                    }
                }
            }

            // ---- WCA 统计卡 ----
            NativeSurfaceCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "WCA 统计",
                        style = MaterialTheme.typography.titleMedium,
                        color = scheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "今日 ${wca.todayCount} 次 · 连续 ${wca.streakDays} 天",
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.primary
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NativeMetric("单次最佳", wca.bestMs?.let { Stats.format(it) } ?: "--", Color(0xFF2E9D5A), Modifier.weight(1f))
                    NativeMetric("mo3", wca.mo3.text, scheme.onSurface, Modifier.weight(1f))
                    NativeMetric("ao5", wca.ao5.text, scheme.onSurface, Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NativeMetric("ao12", wca.ao12.text, scheme.onSurface, Modifier.weight(1f))
                    NativeMetric("ao50", wca.ao50.text, scheme.onSurfaceVariant, Modifier.weight(1f))
                    NativeMetric("ao100", wca.ao100.text, scheme.onSurfaceVariant, Modifier.weight(1f))
                }
                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = scheme.outlineVariant)
                Spacer(Modifier.height(8.dp))
                NativeLineItem("总成绩", "${wca.total} 条")
                NativeLineItem("DNF", "${wca.dnfCount} 条")
                NativeLineItem("+2 罚时", "${wca.plus2Count} 条")
            }

            // ---- 成绩趋势折线图 ----
            NativeSurfaceCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "成绩趋势",
                        style = MaterialTheme.typography.titleMedium,
                        color = scheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "最近 ${wca.trend.size} 次（旧 → 新）",
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(10.dp))
                TrendChart(
                    points = wca.trend,
                    lineColor = scheme.primary,
                    fillColor = scheme.primary.copy(alpha = 0.14f),
                    gridColor = scheme.outlineVariant,
                    dnfColor = scheme.error,
                    bestColor = Color(0xFF2E9D5A),
                    modifier = Modifier.fillMaxWidth()
                )
            }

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

    if (showManual) {
        var text by remember { mutableStateOf("") }
        var error by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { showManual = false },
            title = { Text("手动添加成绩", style = MaterialTheme.typography.titleMedium) },
            text = {
                Column(Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it; error = null },
                        singleLine = true,
                        label = { Text("成绩（秒），例如 12.34 或 1:02.50") },
                        isError = error != null,
                        modifier = Modifier.fillMaxWidth()
                    )
                    error?.let {
                        Spacer(Modifier.height(6.dp))
                        Text(it, style = MaterialTheme.typography.labelSmall, color = scheme.error)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (vm.addManualSolve(text)) showManual = false
                    else error = "格式不对，请输入 0~3600 秒之间的成绩"
                }) { Text("添加") }
            },
            dismissButton = {
                TextButton(onClick = { showManual = false }) { Text("取消") }
            }
        )
    }
}

@Composable
private fun NativeMetric(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(2.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium, color = color)
    }
}

@Composable
private fun NativeLineItem(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

// ---------------- 原生云端排行页 ----------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NativeLeaderboardScreen(
    defaultSession: String,
    userName: String?,
    onBack: () -> Unit,
    viewModel: LeaderboardViewModel = viewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val visibleScores by viewModel.visibleScores.collectAsStateWithLifecycle()
    val userStats by viewModel.userStats.collectAsStateWithLifecycle()
    val scheme = MaterialTheme.colorScheme

    var timeInput by remember { mutableStateOf("") }
    var sessionInput by remember { mutableStateOf(defaultSession) }
    var pendingDelete by remember { mutableStateOf<RemoteScore?>(null) }
    var userMenuOpen by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { viewModel.refresh() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("云端排行", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = buildString {
                                append("Dramtwo/CTimer-List · ")
                                val sel = state.selectedUser
                                append(if (sel == null) "所有用户" else "仅看 $sel")
                                append(" · ${visibleScores.size} 条")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                navigationIcon = { IconButton(onClick = onBack) { Text("←", fontSize = 20.sp) } },
                actions = {
                    // 用户筛选下拉
                    Box {
                        TextButton(onClick = { userMenuOpen = true }) {
                            Text(
                                text = (state.selectedUser ?: "所有用户") + " ▾",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        DropdownMenu(expanded = userMenuOpen, onDismissRequest = { userMenuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text("所有用户") },
                                onClick = {
                                    viewModel.selectUser(null)
                                    userMenuOpen = false
                                }
                            )
                            userStats.forEach { stat ->
                                DropdownMenuItem(
                                    text = { Text("${stat.name}（${stat.count}）") },
                                    onClick = {
                                        viewModel.selectUser(stat.name)
                                        userMenuOpen = false
                                    }
                                )
                            }
                        }
                    }
                    TextButton(onClick = { viewModel.refresh() }, enabled = !state.loading) {
                        Text("刷新")
                    }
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
                .padding(horizontal = 14.dp, vertical = 6.dp)
        ) {
            // ---- 上传区（一行：成绩秒 / 列表名 / 上传）----
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = timeInput,
                    onValueChange = { timeInput = it },
                    label = { Text("成绩（秒）", fontSize = 11.sp) },
                    placeholder = { Text("12.34", fontSize = 13.sp, textAlign = TextAlign.Center) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal),
                    textStyle = TextStyle(fontSize = 13.sp, textAlign = TextAlign.Center, color = scheme.onSurface),
                    modifier = Modifier.weight(0.28f)
                )
                OutlinedTextField(
                    value = sessionInput,
                    onValueChange = { sessionInput = it },
                    label = { Text("列表名", fontSize = 11.sp) },
                    singleLine = true,
                    textStyle = TextStyle(fontSize = 13.sp, textAlign = TextAlign.Center, color = scheme.onSurface),
                    modifier = Modifier.weight(0.44f)
                )
                Button(
                    onClick = { viewModel.upload(timeInput, sessionInput, userName) },
                    enabled = !state.uploading,
                    contentPadding = PaddingValues(horizontal = 4.dp),
                    modifier = Modifier
                        .weight(0.2f)
                        .height(56.dp)
                ) {
                    Text(
                        text = if (state.uploading) "上传中…" else "上传",
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            val hint = state.error ?: state.message
            AnimatedVisibility(
                visible = hint != null,
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(120))
            ) {
                Text(
                    text = hint.orEmpty(),
                    fontSize = 11.sp,
                    color = if (state.error != null) scheme.error else scheme.primary,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }

            Spacer(Modifier.height(8.dp))

            // ---- 双列成绩卡片 ----
            Box(Modifier.weight(1f)) {
                when {
                    state.loading && visibleScores.isEmpty() -> {
                        CircularProgressIndicator(
                            color = scheme.primary,
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }

                    visibleScores.isEmpty() -> {
                        Text(
                            text = if (state.loading) "正在拉取…"
                            else if (state.selectedUser != null) "该用户暂无云端成绩"
                            else "云端还没有成绩，上传一条试试",
                            fontSize = 12.sp,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }

                    else -> {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            itemsIndexed(
                                items = visibleScores,
                                key = { _, s -> "issue-${s.issueNumber}" }
                            ) { index, score ->
                                NativeScoreCard(
                                    rank = index + 1,
                                    score = score,
                                    deleting = score.issueNumber in state.deleting,
                                    onDelete = { pendingDelete = score },
                                    modifier = Modifier.animateItem(
                                        fadeInSpec = tween(220),
                                        placementSpec = spring(
                                            dampingRatio = Spring.DampingRatioMediumBouncy,
                                            stiffness = Spring.StiffnessLow
                                        ),
                                        fadeOutSpec = tween(150)
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // ---- 删除确认框（原生 AlertDialog）----
    val target = pendingDelete
    if (target != null) {
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("删除云端成绩？") },
            text = {
                Text(
                    "将从 GitHub 仓库永久删除 Issue #${target.issueNumber}\n" +
                        "${target.displayTime} · ${target.session}\n\n" +
                        "只删除云端这条记录，本机列表里的成绩不受影响；只能删除自己上传的成绩。此操作不可撤销。"
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteScore(target, userName)
                    pendingDelete = null
                }) { Text("删除", color = scheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("取消") }
            }
        )
    }
}

/** 原生一条云端成绩卡片：Surface + 排名徽章 + 右上角删除钮，入场有淡入上浮缩放动画 */
@Composable
private fun NativeScoreCard(
    rank: Int,
    score: RemoteScore,
    deleting: Boolean,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val podium = rank <= 3
    val container by animateColorAsState(
        targetValue = when (rank) {
            1 -> scheme.primaryContainer
            2 -> scheme.secondaryContainer
            3 -> scheme.tertiaryContainer
            else -> scheme.surface
        },
        animationSpec = tween(260),
        label = "nativeScoreBg"
    )
    val contentColor = when (rank) {
        1 -> scheme.onPrimaryContainer
        2 -> scheme.onSecondaryContainer
        3 -> scheme.onTertiaryContainer
        else -> scheme.onSurface
    }
    val badgeColor by animateColorAsState(
        targetValue = if (podium) scheme.primary else scheme.surfaceVariant,
        animationSpec = tween(260),
        label = "nativeBadgeColor"
    )
    val badgeText = if (podium) scheme.onPrimary else scheme.onSurfaceVariant

    var appeared by remember(score.key) { mutableStateOf(false) }
    LaunchedEffect(score.key) { appeared = true }
    val enter by animateFloatAsState(
        targetValue = if (appeared) 1f else 0f,
        animationSpec = tween(220, easing = FastOutSlowInEasing),
        label = "nativeCardEnter"
    )
    val pressScale by animateFloatAsState(
        targetValue = if (deleting) 0.955f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
        label = "nativeCardPress"
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(80.dp)
            .graphicsLayer {
                val s = (0.95f + 0.05f * enter) * pressScale
                scaleX = s
                scaleY = s
                alpha = enter
                translationY = (1f - enter) * 12.dp.toPx()
            },
        shape = RoundedCornerShape(14.dp),
        color = container,
        tonalElevation = if (podium) 0.dp else 1.dp,
        border = if (podium) null else BorderStroke(1.dp, scheme.outlineVariant)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(enabled = !deleting, onClick = onDelete)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(badgeColor),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "$rank",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = badgeText
                        )
                    }
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = score.displayTime,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = contentColor,
                        textAlign = TextAlign.Center,
                        maxLines = 1
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = buildString {
                        append(score.session)
                        val author = score.author
                        if (!author.isNullOrBlank()) {
                            append(" · ")
                            append(author)
                        }
                    },
                    fontSize = 10.sp,
                    color = contentColor.copy(alpha = 0.72f),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // 右上角删除按钮（绝对定位，不占文字排版）
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(5.dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(scheme.surface.copy(alpha = 0.55f))
                    .clickable(enabled = !deleting, onClick = onDelete),
                contentAlignment = Alignment.Center
            ) {
                if (deleting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(12.dp),
                        strokeWidth = 1.5.dp,
                        color = scheme.primary
                    )
                } else {
                    IconTrash(tint = contentColor.copy(alpha = 0.7f), iconSize = 12.dp)
                }
            }
        }
    }
}

// ---------------- 原生用户中心页 ----------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NativeUserScreen(
    userName: String?,
    syncing: Boolean,
    cloudStatus: String?,
    hasToken: Boolean,
    hasBuiltInToken: Boolean,
    onLogin: (String) -> Unit,
    onLogout: () -> Unit,
    onSaveToken: (String) -> Unit,
    onClearToken: () -> Unit,
    onBack: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    var input by remember(userName) { mutableStateOf(userName ?: "") }
    var tokenInput by remember { mutableStateOf("") }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("用户系统", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "用户名即身份，无需密码",
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = { IconButton(onClick = onBack) { Text("←", fontSize = 20.sp) } },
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
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // ---- 当前身份 ----
            NativeSurfaceCard {
                Text("当前用户", fontSize = 11.sp, color = scheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                Text(
                    text = userName ?: "未登录（成绩上传不带用户名）",
                    style = MaterialTheme.typography.titleMedium,
                    color = if (userName == null) scheme.onSurfaceVariant else scheme.onSurface
                )
                if (syncing) {
                    Spacer(Modifier.height(6.dp))
                    Text("正在同步云端…", fontSize = 12.sp, color = scheme.onSurfaceVariant)
                } else if (!cloudStatus.isNullOrBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(cloudStatus!!, fontSize = 12.sp, color = scheme.onSurfaceVariant)
                }
            }

            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                label = { Text("用户名") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = { onLogin(input) },
                    modifier = Modifier.weight(1f).height(46.dp)
                ) {
                    Text(if (userName == null) "登录" else "保存用户名")
                }
                if (userName != null) {
                    OutlinedButton(
                        onClick = onLogout,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = scheme.error),
                        border = BorderStroke(1.dp, scheme.error.copy(alpha = 0.5f)),
                        modifier = Modifier.weight(1f).height(46.dp)
                    ) {
                        Text("退出登录")
                    }
                }
            }

            Text(
                text = "登录后：\n" +
                    "· 每次上传的成绩标题会带 [用户名] 前缀，例如 [CTimer2] [Boziwan] 12.34 · 默认列表\n" +
                    "· 启动时会从仓库把属于这个用户名的云端成绩补回本地，别人的不会混进你的列表\n" +
                    "· 用户名保存在本机，重启后仍保持登录",
                fontSize = 12.sp,
                lineHeight = 19.sp,
                color = scheme.onSurfaceVariant
            )

            // ---- 云端访问令牌 ----
            NativeSurfaceCard {
                Text("云端访问令牌", fontSize = 11.sp, color = scheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                Text(
                    text = when {
                        hasToken && hasBuiltInToken -> "已内置（这个包自带令牌，无需再填）"
                        hasToken -> "已配置（只存在本机）"
                        else -> "未配置：上传 / 拉取成绩需要填一次"
                    },
                    fontSize = 13.sp,
                    color = if (hasToken) scheme.onSurface else scheme.error
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = tokenInput,
                    onValueChange = { tokenInput = it },
                    label = { Text("GitHub Token（github_pat_…）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            onSaveToken(tokenInput)
                            tokenInput = ""
                        },
                        enabled = tokenInput.isNotBlank(),
                        modifier = Modifier.weight(1f).height(44.dp)
                    ) {
                        Text("保存令牌")
                    }
                    if (hasToken && !hasBuiltInToken) {
                        OutlinedButton(
                            onClick = onClearToken,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = scheme.error),
                            border = BorderStroke(1.dp, scheme.error.copy(alpha = 0.5f)),
                            modifier = Modifier.weight(1f).height(44.dp)
                        ) {
                            Text("清除令牌")
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "只需目标仓库的 Issues 读写权限。令牌加密存在本机 DataStore，不会上传到任何服务器；" +
                        "安装包本身不含凭证，换机重装时重新填一次即可。",
                    fontSize = 10.5.sp,
                    lineHeight = 15.sp,
                    color = scheme.onSurfaceVariant
                )
            }
        }
    }
}

// ---------------- 原生首次引导浮层 ----------------

@Composable
internal fun NativeOnboarding(onCreate: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    var name by remember { mutableStateOf("") }
    val canCreate = name.trim().isNotEmpty()

    ModalScrim {
        ModalSurface {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                IconUser(tint = scheme.primary, iconSize = 48.dp)
                Spacer(Modifier.height(10.dp))
                Text("Hi，欢迎使用 CTimer", style = MaterialTheme.typography.headlineSmall, color = scheme.onSurface)
                Spacer(Modifier.height(4.dp))
                Text("让我们先设置一个用户", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                Spacer(Modifier.height(16.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= 20) name = it },
                    label = { Text("用户名（最多 20 字）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = { if (canCreate) onCreate(name) },
                    enabled = canCreate,
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Text("创建新用户")
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "用户名就是身份，创建后会同步这个账号在云端的成绩",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

// ---------------- 原生更新日志弹窗 ----------------

@Composable
internal fun NativeChangelogDialog(
    entry: Changelog.Entry,
    onConfirm: () -> Unit,
    onMute: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    ModalScrim {
        ModalSurface {
            Text("发现新版本 ${entry.versionName}", style = MaterialTheme.typography.headlineSmall, color = scheme.onSurface)
            Spacer(Modifier.height(4.dp))
            Text(entry.title, style = MaterialTheme.typography.bodyMedium, color = scheme.primary)
            Spacer(Modifier.height(12.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 250.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                entry.items.forEach { line ->
                    Row(modifier = Modifier.padding(bottom = 8.dp)) {
                        Text("·", color = scheme.primary, modifier = Modifier.padding(end = 8.dp))
                        Text(line, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onMute) { Text("下次不再提醒") }
                Spacer(Modifier.weight(1f))
                Button(onClick = onConfirm) { Text("确定") }
            }
        }
    }
}

// ---------------- 原生应用内更新弹窗 ----------------

@Composable
internal fun NativeUpdateDialog(
    state: UpdateState,
    currentVersion: String,
    onDownload: () -> Unit,
    onInstall: () -> Unit,
    onCancelDownload: () -> Unit,
    onDismiss: () -> Unit,
    onSkip: () -> Unit
) {
    val info: AppUpdate.Candidate? = when (state) {
        is UpdateState.Available -> state.info
        is UpdateState.Downloading -> state.info
        is UpdateState.Ready -> state.info
        is UpdateState.Failed -> state.info
        else -> null
    }
    val scheme = MaterialTheme.colorScheme

    ModalScrim {
        ModalSurface {
            when (state) {
                is UpdateState.Checking -> {
                    Text("正在检查更新", style = MaterialTheme.typography.titleLarge, color = scheme.onSurface)
                    Spacer(Modifier.height(6.dp))
                    Text("正在向 GitHub 查询最新版本…", fontSize = 13.sp, color = scheme.onSurfaceVariant)
                    Spacer(Modifier.height(18.dp))
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().height(4.dp),
                        color = scheme.primary,
                        trackColor = scheme.surfaceVariant
                    )
                }

                is UpdateState.UpToDate -> {
                    Text("已是最新版本", style = MaterialTheme.typography.titleLarge, color = scheme.onSurface)
                    Spacer(Modifier.height(6.dp))
                    Text("当前已经是最新的发布版，不用更新。", fontSize = 13.sp, color = scheme.onSurfaceVariant)
                    Spacer(Modifier.height(18.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        Button(onClick = onDismiss) { Text("好") }
                    }
                }

                else -> NativeCandidateBody(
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

@Composable
private fun NativeCandidateBody(
    state: UpdateState,
    info: AppUpdate.Candidate?,
    currentVersion: String,
    onDownload: () -> Unit,
    onInstall: () -> Unit,
    onCancelDownload: () -> Unit,
    onDismiss: () -> Unit,
    onSkip: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val downloading = state is UpdateState.Downloading
    val ready = state is UpdateState.Ready
    val failed = state as? UpdateState.Failed

    Text(
        text = if (info != null) "发现新版本 ${info.versionName}" else "更新出现问题",
        style = MaterialTheme.typography.titleLarge,
        color = scheme.onSurface
    )
    Spacer(Modifier.height(4.dp))
    Text(
        text = if (info != null) "当前 $currentVersion  ·  安装包 ${AppUpdate.formatSize(info.size)}" else "",
        fontSize = 12.sp,
        color = scheme.primary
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
                color = scheme.onSurfaceVariant
            )
        }
    }

    if (failed != null) {
        Spacer(Modifier.height(12.dp))
        Text(
            text = failed.message,
            fontSize = 13.sp,
            lineHeight = 19.sp,
            color = scheme.error
        )
    }

    if (state is UpdateState.Downloading) {
        Spacer(Modifier.height(14.dp))
        LinearProgressIndicator(
            progress = { state.progress },
            modifier = Modifier.fillMaxWidth().height(5.dp),
            color = scheme.primary,
            trackColor = scheme.surfaceVariant
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = String.format(Locale.US, "正在下载 %d%%", (state.progress * 100).toInt()),
            fontSize = 12.sp,
            color = scheme.onSurfaceVariant
        )
    }

    if (ready) {
        Spacer(Modifier.height(12.dp))
        Text(
            text = "已下载并通过校验（签名与当前版本一致），点「安装」交给系统安装器。",
            fontSize = 12.sp,
            lineHeight = 18.sp,
            color = scheme.onSurfaceVariant
        )
    }

    Spacer(Modifier.height(16.dp))
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (!downloading) {
            TextButton(onClick = onSkip) { Text("跳过此版本", fontSize = 13.sp) }
        }
        Spacer(Modifier.weight(1f))
        if (!downloading) {
            TextButton(onClick = onDismiss) { Text("稍后") }
            Spacer(Modifier.width(8.dp))
        }
        Button(
            onClick = when {
                ready -> onInstall
                downloading -> onCancelDownload
                else -> onDownload
            }
        ) {
            Text(
                text = when {
                    ready -> "安装"
                    downloading -> "取消下载"
                    failed != null -> "重试"
                    else -> "下载并安装"
                },
                fontWeight = FontWeight.Medium
            )
        }
    }
}