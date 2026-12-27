package com.ctimer2.ui.native

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ctimer2.data.SessionEntity
import com.ctimer2.ui.SidebarItem
import com.ctimer2.ui.TimerState
import com.ctimer2.ui.TimerViewModel
import com.ctimer2.ui.UpdateState
import com.ctimer2.ui.components.SidebarIcon
import com.ctimer2.ui.theme.GlassMode
import com.ctimer2.ui.theme.GlassStyle
import com.ctimer2.ui.theme.LocalGlass
import com.ctimer2.ui.theme.LocalPerfMode
import com.ctimer2.ui.theme.PerfMode
import com.ctimer2.ui.components.ResultRow
import com.ctimer2.util.Penalty
import com.ctimer2.util.Scramble
import com.ctimer2.util.ScoreBackup
import com.ctimer2.util.Stats
import kotlinx.coroutines.launch

/** 原生 Material 3 风格下的页面 */
internal enum class NativePage { TIMER, SUMMARY, SETTINGS, LEADERBOARD, USER }

/** 原生风格亮色方案：以 Material 3 默认蓝灰为基底，主色用偏冷的蓝 */
internal val NativeLightScheme = lightColorScheme(
    primary = Color(0xFF2F6DB0),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD5E4F7),
    onPrimaryContainer = Color(0xFF0D2B4A),
    secondary = Color(0xFF52657A),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD9E4F0),
    onSecondaryContainer = Color(0xFF16212C),
    background = Color(0xFFF7F8FA),
    onBackground = Color(0xFF191C1F),
    surface = Color(0xFFF7F8FA),
    onSurface = Color(0xFF191C1F),
    surfaceVariant = Color(0xFFE3E8EF),
    onSurfaceVariant = Color(0xFF44505F),
    outline = Color(0xFF74808F),
    outlineVariant = Color(0xFFC4CCD6),
    error = Color(0xFFB3261E),
    onError = Color.White
)

/** 原生风格深色方案 */
internal val NativeDarkScheme = darkColorScheme(
    primary = Color(0xFF9CC8F5),
    onPrimary = Color(0xFF0A2C4A),
    primaryContainer = Color(0xFF1F4E7D),
    onPrimaryContainer = Color(0xFFD2E5FA),
    secondary = Color(0xFFB1C6DC),
    onSecondary = Color(0xFF1C2C3C),
    secondaryContainer = Color(0xFF34465A),
    onSecondaryContainer = Color(0xFFD4E2F1),
    background = Color(0xFF121417),
    onBackground = Color(0xFFE3E5E8),
    surface = Color(0xFF121417),
    onSurface = Color(0xFFE3E5E8),
    surfaceVariant = Color(0xFF2B323B),
    onSurfaceVariant = Color(0xFFBCC7D4),
    outline = Color(0xFF8B96A3),
    outlineVariant = Color(0xFF3E4752),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410)
)

/**
 * 原生安卓（Material 3）风格的整个应用界面。
 *
 * 与毛玻璃版并行存在，由设置里的「主题风格」切换：
 * - 界面全部改用系统 Material 3 组件（Scaffold / TopAppBar / NavigationRail /
 *   NavigationDrawer / Card / Button / Switch / Slider ...）
 * - 不烘焙背景图、不做模糊，纯色表面，省电且更接近系统自带的设置类应用
 * - 侧栏、计时设置、打乱公式等所有设置与毛玻璃版共用同一份 ViewModel 状态
 */
@Composable
fun NativeTimerScreen(vm: TimerViewModel) {
    val state = vm.timerState
    val isRunning = state == TimerState.RUNNING
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // 计时中屏幕常亮（按设置开关）
    val view = LocalView.current
    val keepOn = vm.keepScreenOn && isRunning
    DisposableEffect(keepOn) {
        view.keepScreenOn = keepOn
        onDispose { view.keepScreenOn = false }
    }

    // ---- 系统相册选背景（与毛玻璃版同一套逻辑）----
    val pickBackground = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) vm.saveCustomBackground(uri)
    }

    // ---- 导出 / 导入成绩 ----
    val exportScores = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val json = vm.buildBackupJson()
                val ok = ScoreBackup.writeToUri(context, uri, json)
                vm.showHint(if (ok) "成绩已导出" else "导出失败")
            }
        }
    }
    val importScores = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            val json = ScoreBackup.readFromUri(context, uri)
            if (json == null) vm.showHint("读取失败") else vm.importFromJson(json)
        }
    }
    val launchImport = { importScores.launch(arrayOf("application/json", "text/plain", "*/*")) }

    val page = when {
        vm.userPageOpen -> NativePage.USER
        vm.settingsPageOpen -> NativePage.SETTINGS
        vm.leaderboardPageOpen -> NativePage.LEADERBOARD
        vm.summaryPageOpen -> NativePage.SUMMARY
        else -> NativePage.TIMER
    }

    BackHandler(enabled = vm.drawerOpen || page != NativePage.TIMER) {
        when {
            vm.userPageOpen -> vm.closeUserPage()
            vm.settingsPageOpen -> vm.closeSettingsPage()
            vm.leaderboardPageOpen -> vm.closeLeaderboardPage()
            vm.summaryPageOpen -> vm.closeSummaryPage()
            else -> vm.closeDrawer()
        }
    }

    // 列表抽屉：与 vm.drawerOpen 双向同步（侧栏/顶栏按钮打开，返回键或点遮罩关闭）
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    LaunchedEffect(vm.drawerOpen) {
        if (vm.drawerOpen && drawerState.isClosed) drawerState.open()
        if (!vm.drawerOpen && drawerState.isOpen) drawerState.close()
    }
    LaunchedEffect(drawerState.currentValue) {
        if (drawerState.currentValue == DrawerValue.Closed && vm.drawerOpen) vm.closeDrawer()
    }

    MaterialTheme(colorScheme = if (vm.nativeDark) NativeDarkScheme else NativeLightScheme) {
        // 复用的旧页面（总评 / 云端排行 / 用户中心）会读取这两个 CompositionLocal：
        // 统一压成「实色」，不出玻璃效果，也不让它们去烘焙背景糊图
        CompositionLocalProvider(
            LocalGlass provides GlassStyle(GlassMode.SOLID, 0f, 1f),
            LocalPerfMode provides PerfMode.LOW
        ) {
            ModalNavigationDrawer(
                drawerState = drawerState,
                gesturesEnabled = vm.drawerOpen,
                drawerContent = {
                    ModalDrawerSheet(modifier = Modifier.width(300.dp)) {
                        NativeDrawerContent(vm)
                    }
                }
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = true)
                                // 非主界面 / 抽屉开着：吃掉手势，不触发计时
                                if (!vm.isTimerPageActive || vm.drawerOpen) {
                                    down.consume()
                                    waitForUpOrCancellation()
                                    return@awaitEachGesture
                                }
                                vm.onPressStart()
                                // 等手指抬起：运行中 → 停表；未运行 → 变绿后松手开表
                                while (true) {
                                    val ev = awaitPointerEvent()
                                    val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!ch.pressed) break
                                }
                                vm.onPressEnd()
                            }
                        }
                ) {
                    // 原生生页面切换动画：进入页从右侧轻推入 + 淡入，退出页向左淡出
                    // （设置里关闭「界面动画」或性能档位为省电时，退化为纯淡入淡出）
                    AnimatedContent(
                        targetState = page,
                        transitionSpec = {
                            val animate = vm.animationsEnabled && vm.perfMode != PerfMode.LOW
                            if (!animate) {
                                fadeIn(tween(180)) togetherWith fadeOut(tween(140))
                            } else {
                                val forward = targetState.ordinal > initialState.ordinal
                                val enterSpec = tween<androidx.compose.ui.unit.IntOffset>(280, easing = FastOutSlowInEasing)
                                val exitSpec = tween<androidx.compose.ui.unit.IntOffset>(220, easing = FastOutSlowInEasing)
                                val dir = if (forward) 1 else -1
                                (slideInHorizontally(enterSpec) { w -> dir * (w / 7) } +
                                    fadeIn(tween<Float>(220, easing = FastOutSlowInEasing))) togetherWith
                                    (slideOutHorizontally(exitSpec) { w -> -dir * (w / 10) } +
                                        fadeOut(tween<Float>(140, easing = FastOutSlowInEasing)))
                            }
                        },
                        label = "nativePage"
                    ) { p ->
                        when (p) {
                            NativePage.TIMER -> NativeTimerPage(
                                vm = vm,
                                isRunning = isRunning,
                                onOpenDrawer = { vm.openDrawer() },
                                onImport = launchImport
                            )

                            NativePage.SETTINGS -> NativeSettingsScreen(
                                vm = vm,
                                onBack = { vm.closeSettingsPage() },
                                onPickBackground = {
                                    pickBackground.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                onClearBackground = { vm.clearCustomBackground() },
                                onExport = { scope.launch { exportScores.launch("ctimer2_scores.json") } },
                                onImport = launchImport,
                                onCheckUpdate = { vm.checkForUpdate(manual = true) }
                            )

                            NativePage.SUMMARY -> NativeSummaryScreen(
                                vm = vm,
                                onBack = { vm.closeSummaryPage() }
                            )

                            NativePage.LEADERBOARD -> NativeLeaderboardScreen(
                                defaultSession = vm.currentSessionName,
                                userName = vm.userName,
                                onBack = { vm.closeLeaderboardPage() }
                            )

                            NativePage.USER -> NativeUserScreen(
                                userName = vm.userName,
                                syncing = vm.cloudSyncing,
                                cloudStatus = vm.cloudStatus,
                                hasToken = vm.hasGithubToken,
                                hasBuiltInToken = vm.hasBuiltInToken,
                                onLogin = { vm.applyUserName(it) },
                                onLogout = { vm.logout() },
                                onSaveToken = { vm.saveGithubToken(it) },
                                onClearToken = { vm.clearGithubToken() },
                                onBack = { vm.closeUserPage() }
                            )
                        }
                    }

                    // ---- 覆盖层：首次引导 / 更新日志 / 应用内更新（全部原生 Material 组件）----
                    if (vm.onboardingVisible) {
                        NativeOnboarding(onCreate = { vm.completeOnboarding(it) })
                    }
                    val entry = vm.changelogEntry
                    if (vm.changelogOpen && entry != null) {
                        NativeChangelogDialog(
                            entry = entry,
                            onConfirm = { vm.dismissChangelog(never = false) },
                            onMute = { vm.dismissChangelog(never = true) }
                        )
                    }
                    if (vm.updateDialogOpen && vm.updateState !is UpdateState.Idle) {
                        NativeUpdateDialog(
                            state = vm.updateState,
                            currentVersion = vm.versionName,
                            onDownload = { vm.downloadUpdate() },
                            onInstall = { vm.installUpdate() },
                            onCancelDownload = { vm.cancelUpdateDownload() },
                            onDismiss = { vm.dismissUpdateDialog() },
                            onSkip = { vm.skipThisUpdate() }
                        )
                    }
                }
            }
        }
    }
}

// ---------------- 主计时页 ----------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NativeTimerPage(
    vm: TimerViewModel,
    isRunning: Boolean,
    onOpenDrawer: () -> Unit,
    onImport: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    var showResults by remember { mutableStateOf(false) }
    var detailRow by remember { mutableStateOf<ResultRow?>(null) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("CTimer2", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = vm.currentSessionName,
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onOpenDrawer) {
                        Text("☰", fontSize = 20.sp)
                    }
                },
                actions = {
                    TextButton(onClick = { showResults = true }) { Text("成绩 ${vm.solveCounts[vm.currentSessionId] ?: 0}") }
                    TextButton(onClick = {
                        if (vm.scramblePrev()) vm.showHint("打乱 ${vm.scramblePosition}")
                        else vm.showHint("已经是最早的一条打乱")
                    }) { Text("‹ 上一条打乱") }
                    TextButton(onClick = {
                        vm.scrambleNext()
                        vm.showHint("打乱 ${vm.scramblePosition}")
                    }) { Text("下一条打乱 ›") }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = scheme.surface,
                    titleContentColor = scheme.onSurface
                )
            )
        },
        containerColor = scheme.background
    ) { padding ->
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            // 左侧栏：按用户自定义的顺序 / 显隐显示（NavigationRail 原生组件）
            NativeSideRail(vm = vm, onImport = onImport)

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                // 打乱公式区：计时开始时淡出下滑，停表后淡入上浮；新公式切换用淡入过渡
                AnimatedVisibility(
                    visible = !isRunning,
                    enter = fadeIn(tween(220, easing = FastOutSlowInEasing)) +
                        expandVertically(tween(240, easing = FastOutSlowInEasing)),
                    exit = fadeOut(tween(120)) + shrinkVertically(tween(140))
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .widthIn(max = 520.dp)
                            .padding(bottom = 12.dp)
                    ) {
                        if (vm.scrambleHintOn) {
                            Text(
                                text = Scramble.toChinese(vm.scramble),
                                style = MaterialTheme.typography.titleMedium,
                                textAlign = TextAlign.Center,
                                color = scheme.onSurface
                            )
                            Spacer(Modifier.height(6.dp))
                        }
                        Text(
                            text = vm.scramble,
                            fontFamily = FontFamily.Monospace,
                            fontSize = if (vm.scrambleHintOn) 12.sp else 16.sp,
                            lineHeight = if (vm.scrambleHintOn) 16.sp else 22.sp,
                            textAlign = TextAlign.Center,
                            color = if (vm.scrambleHintOn) scheme.onSurfaceVariant else scheme.onSurface,
                            modifier = Modifier
                                .clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
                                .clickable {
                                    val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                                        as android.content.ClipboardManager
                                    cm.setPrimaryClip(android.content.ClipData.newPlainText("scramble", vm.scramble))
                                    vm.showHint("已复制打乱公式")
                                }
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }

                NativeTimerDisplay(vm = vm, isRunning = isRunning)

                Spacer(Modifier.height(14.dp))

                Row(
                    modifier = Modifier.widthIn(max = 420.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    NativeStat("ao5", Stats.formatStat(vm.ao5), Modifier.weight(1f))
                    NativeStat("avg", Stats.formatStat(vm.avg), Modifier.weight(1f))
                    NativeStat(
                        "last",
                        when {
                            vm.solves.firstOrNull()?.penalty == Penalty.DNF -> "DNF"
                            else -> vm.lastMs?.let { Stats.format(it) } ?: "--"
                        },
                        Modifier.weight(1f)
                    )
                }

                val notice = vm.hintMessage ?: vm.cloudUploadHint
                AnimatedVisibility(
                    visible = !notice.isNullOrBlank(),
                    enter = fadeIn(tween(200)) + expandVertically(tween(200)),
                    exit = fadeOut(tween(140)) + shrinkVertically(tween(160))
                ) {
                    Text(
                        text = notice.orEmpty(),
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.primary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 10.dp)
                    )
                }
            }
        }
    }

    // ---- 成绩列表（原生 AlertDialog 容器，复用同一份 resultRows 数据）----
    if (showResults) {
        AlertDialog(
            onDismissRequest = { showResults = false },
            title = {
                Text(
                    "成绩记录 · ${vm.currentSessionName}",
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            text = {
                val rows = vm.resultRows()
                if (rows.isEmpty()) {
                    Text("暂无成绩", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                } else {
                    Column(
                        modifier = Modifier
                            .heightIn(max = 280.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        rows.forEach { row ->
                            val text = when (row.penalty) {
                                Penalty.DNF -> "DNF"
                                Penalty.PLUS2 -> Stats.format(row.timeMs) + "  +2"
                                else -> Stats.format(row.timeMs)
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable {
                                        showResults = false
                                        detailRow = row
                                    }
                                    .padding(horizontal = 6.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "#${row.index}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = scheme.onSurfaceVariant,
                                    modifier = Modifier.width(40.dp)
                                )
                                Text(
                                    text = text,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontFamily = FontFamily.Monospace,
                                    color = when (row.penalty) {
                                        Penalty.DNF -> scheme.error
                                        Penalty.PLUS2 -> Color(0xFFD9781A)
                                        else -> scheme.onSurface
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                row.deltaMs?.let { d ->
                                    Text(
                                        Stats.formatDelta(d),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = when {
                                            d < 0 -> Color(0xFF2E9D5A)
                                            d > 0 -> scheme.error
                                            else -> scheme.onSurfaceVariant
                                        }
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "点任意一条可设置 +2 / DNF、复制打乱或删除",
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showResults = false }) { Text("关闭") }
            }
        )
    }

    // ---- 单条成绩操作弹窗 ----
    detailRow?.let { row ->
        val target = vm.solves.firstOrNull { it.id == row.id }
        if (target == null) {
            detailRow = null
        } else {
            AlertDialog(
                onDismissRequest = { detailRow = null },
                title = {
                    val t = when (row.penalty) {
                        Penalty.DNF -> "DNF"
                        Penalty.PLUS2 -> Stats.format(row.timeMs) + " (+2)"
                        else -> Stats.format(row.timeMs)
                    }
                    Text("第 ${row.index} 条 · $t", style = MaterialTheme.typography.titleMedium)
                },
                text = {
                    Column(Modifier.fillMaxWidth()) {
                        if (!target.scramble.isNullOrBlank()) {
                            Text(
                                "打乱：${target.scramble}",
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.onSurfaceVariant,
                                modifier = Modifier.padding(bottom = 8.dp)
                            )
                        }
                        NativeActionItem("正常成绩", enabled = row.penalty != Penalty.NONE) {
                            vm.setSolvePenalty(target.id, Penalty.NONE); detailRow = null
                        }
                        NativeActionItem("+2 罚时（成绩 +2 秒）", enabled = row.penalty != Penalty.PLUS2) {
                            vm.setSolvePenalty(target.id, Penalty.PLUS2); detailRow = null
                        }
                        NativeActionItem("DNF（未完成）", enabled = row.penalty != Penalty.DNF) {
                            vm.setSolvePenalty(target.id, Penalty.DNF); detailRow = null
                        }
                        if (!target.scramble.isNullOrBlank()) {
                            NativeActionItem("复制打乱公式") {
                                val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                                    as android.content.ClipboardManager
                                cm.setPrimaryClip(android.content.ClipData.newPlainText("scramble", target.scramble))
                                vm.showHint("已复制打乱公式")
                                detailRow = null
                            }
                        }
                        NativeActionItem("删除这条成绩", danger = true) {
                            vm.deleteSolveById(target.id); detailRow = null
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { detailRow = null }) { Text("关闭") }
                }
            )
        }
    }
}

/** 原生风格弹窗里的操作行 */
@Composable
private fun NativeActionItem(
    text: String,
    enabled: Boolean = true,
    danger: Boolean = false,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = when {
            !enabled -> scheme.onSurfaceVariant.copy(alpha = 0.45f)
            danger -> scheme.error
            else -> scheme.onSurface
        },
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 9.dp)
    )
}

/** 原生风格的时间显示：逐帧只重组这一块；隐藏数字（专注模式）时显示 • • • */
@Composable
private fun NativeTimerDisplay(vm: TimerViewModel, isRunning: Boolean) {
    var displayText by remember { mutableStateOf("0.00") }
    LaunchedEffect(isRunning) {
        while (isRunning) {
            withFrameNanos { displayText = Stats.format(vm.currentElapsedMs()) }
        }
    }
    LaunchedEffect(isRunning, vm.lastFinishedMs, vm.showMillis, vm.lastFinishedPenalty) {
        if (!isRunning) displayText = when {
            vm.lastFinishedPenalty == Penalty.DNF -> "DNF"
            else -> vm.lastFinishedMs?.let { Stats.format(it) } ?: "0.00"
        }
    }
    // WCA 观察期倒计时（15..1 / 0 / +2 / DNF）：逐帧刷新只重组这一块
    val inspecting = vm.inspectionActive
    var inspectText by remember { mutableStateOf("15") }
    LaunchedEffect(inspecting) {
        while (vm.inspectionActive) {
            withFrameNanos { inspectText = Stats.formatInspection(vm.inspectionElapsedMs()) }
        }
    }
    val state = vm.timerState
    val inspectingLevel = if (inspecting) Stats.inspectionLevel(vm.inspectionElapsedMs()) else -1
    // 状态色平滑过渡：待机深色 → 按住橙 → 就绪绿 → 计时主色；观察期蓝 → 橙 → 红
    val color by animateColorAsState(
        targetValue = when {
            inspecting -> when (inspectingLevel) {
                2 -> MaterialTheme.colorScheme.error
                1 -> Color(0xFFD9781A)
                else -> MaterialTheme.colorScheme.primary
            }
            state == TimerState.RUNNING -> MaterialTheme.colorScheme.primary
            state == TimerState.HOLDING -> Color(0xFFD9781A)
            state == TimerState.READY -> Color(0xFF2E9D5A)
            else -> MaterialTheme.colorScheme.onBackground
        },
        animationSpec = tween(180),
        label = "nativeTimerColor"
    )
    val shown = when {
        inspecting -> inspectText
        isRunning && vm.hideRunningTime -> "• • •"
        else -> displayText
    }
    Text(
        text = shown,
        fontSize = if (isRunning || inspecting) 104.sp else 92.sp,
        fontWeight = FontWeight.Light,
        fontFamily = FontFamily.Monospace,
        color = color,
        maxLines = 1
    )
}

@Composable
private fun NativeStat(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Column(
            modifier = Modifier.padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

/** 原生 NavigationRail 侧栏：项目与顺序来自 vm.sidebarEntries（与毛玻璃版共用同一份配置） */
@Composable
private fun NativeSideRail(vm: TimerViewModel, onImport: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    NavigationRail(
        containerColor = scheme.surfaceVariant,
        contentColor = scheme.onSurfaceVariant
    ) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            vm.sidebarEntries.filter { it.visible }.forEach { entry ->
                val selected = when (entry.item) {
                    SidebarItem.SUMMARY -> vm.summaryPageOpen
                    SidebarItem.LEADERBOARD -> vm.leaderboardPageOpen
                    SidebarItem.SETTINGS -> vm.settingsPageOpen
                    SidebarItem.USER -> vm.userPageOpen
                    SidebarItem.IMPORT -> false
                }
                NavigationRailItem(
                    selected = selected,
                    onClick = {
                        when (entry.item) {
                            SidebarItem.SUMMARY -> vm.toggleSummaryPage()
                            SidebarItem.LEADERBOARD -> vm.toggleLeaderboardPage()
                            SidebarItem.IMPORT -> onImport()
                            SidebarItem.SETTINGS -> vm.toggleSettingsPage()
                            SidebarItem.USER -> vm.toggleUserPage()
                        }
                    },
                    icon = { SidebarIcon(entry.item, iconSize = 22.dp) },
                    label = { Text(entry.item.label, fontSize = 10.sp, maxLines = 1) },
                    alwaysShowLabel = true
                )
            }
        }
    }
}

// ---------------- 列表抽屉（原生 ModalDrawerSheet 内容） ----------------

@Composable
private fun NativeDrawerContent(vm: TimerViewModel) {
    var showCreate by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<SessionEntity?>(null) }
    var deleteTarget by remember { mutableStateOf<SessionEntity?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        Text(
            text = "列表",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 8.dp)
        ) {
            vm.sessions.forEach { session ->
                val selected = session.id == vm.currentSessionId
                NavigationDrawerItem(
                    label = {
                        Column {
                            Text(
                                text = session.name,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${vm.solveCounts[session.id] ?: 0} 条成绩",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    selected = selected,
                    onClick = { vm.selectSession(session.id) },
                    modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 8.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = { renameTarget = session }) { Text("重命名") }
                    TextButton(onClick = { deleteTarget = session }) {
                        Text("删除", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
        HorizontalDivider()
        Button(
            onClick = { showCreate = true },
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Text("新建列表")
        }
    }

    if (showCreate) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreate = false },
            title = { Text("新建列表") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("列表名称") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.createSession(name)
                    showCreate = false
                }) { Text("创建") }
            },
            dismissButton = {
                TextButton(onClick = { showCreate = false }) { Text("取消") }
            }
        )
    }

    renameTarget?.let { target ->
        var name by remember(target.id) { mutableStateOf(target.name) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("重命名列表") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("列表名称") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.renameSession(target.id, name)
                    renameTarget = null
                }) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("取消") }
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("删除列表") },
            text = { Text("确定删除「${target.name}」及其全部成绩？此操作不可恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    vm.deleteSession(target.id)
                    deleteTarget = null
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("取消") }
            }
        )
    }
}