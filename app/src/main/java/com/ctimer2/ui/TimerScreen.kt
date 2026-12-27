package com.ctimer2.ui

import android.net.Uri
import android.os.Build
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import com.ctimer2.R
import com.ctimer2.ui.components.*
import com.ctimer2.ui.theme.DragonCatBlue
import com.ctimer2.ui.theme.LocalAppFontColor
import com.ctimer2.ui.theme.LocalAppFontFamily
import com.ctimer2.ui.theme.LocalGlass
import com.ctimer2.ui.theme.LocalGlassBackdrop
import com.ctimer2.ui.theme.buildGlassBackdrop
import com.ctimer2.ui.theme.GlassBackdrop
import com.ctimer2.ui.theme.LocalBackgroundSpec
import com.ctimer2.ui.theme.BackgroundSpec
import com.ctimer2.ui.native.NativeTimerScreen
import com.ctimer2.util.BackgroundStore
import com.ctimer2.util.InputDevices
import com.ctimer2.util.Penalty
import com.ctimer2.util.Scramble
import com.ctimer2.util.ScoreBackup
import com.ctimer2.util.Stats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 内容区的页面：正常计时界面 / 成绩总评 / 公式速记 / 设置 */
private enum class AppPage { NORMAL, SUMMARY, SETTINGS, LEADERBOARD, USER }

/** 背景图 + 它对应的版本号；版本与当前 [TimerViewModel.bgVersion] 不符说明这张图已经过期 */
private data class ReadyBackground(val version: Int, val bitmap: androidx.compose.ui.graphics.ImageBitmap?)

@Composable
fun TimerScreen(vm: TimerViewModel = viewModel()) {
    // 主题风格：原生安卓 Material 3 风格走另一套界面（NativeTimerScreen）
    if (vm.uiStyle == com.ctimer2.ui.UiStyle.NATIVE) {
        NativeTimerScreen(vm)
        return
    }
    val state = vm.timerState
    val isRunning = state == TimerState.RUNNING

    // 计时中保持屏幕常亮（可在设置里关闭）
    val view = LocalView.current
    val keepOn = vm.keepScreenOn && isRunning
    DisposableEffect(keepOn) {
        view.keepScreenOn = keepOn
        onDispose { view.keepScreenOn = false }
    }
    val drawerOpen = vm.drawerOpen
    val menuOpen = vm.actionMenuOpen
    val summaryOpen = vm.summaryPageOpen
    val settingsOpen = vm.settingsPageOpen
    val leaderboardOpen = vm.leaderboardPageOpen
    val userOpen = vm.userPageOpen

    // 计时数字的逐帧状态已下移到 LiveTimerDisplay（只重组那一小块），
    // 不再写在 TimerScreen 顶层，否则运行中 60fps 每帧都会重组整个界面。
    val timerColor = when (state) {
        TimerState.RUNNING -> vm.fontPalette.color
        TimerState.HOLDING -> DragonCatBlue.HoldColor
        TimerState.READY -> DragonCatBlue.ReadyColor
        TimerState.IDLE -> vm.flashColor ?: vm.fontPalette.color
    }

    val page = when {
        userOpen -> AppPage.USER
        settingsOpen -> AppPage.SETTINGS
        leaderboardOpen -> AppPage.LEADERBOARD
        summaryOpen -> AppPage.SUMMARY
        else -> AppPage.NORMAL
    }

    // 键鼠连接状态：每 3 秒探测一次
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var inputHint by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        while (true) {
            inputHint = InputDevices.hint(context)
            delay(3000)
        }
    }

    // 背景图只解码一次，供底图与各玻璃面板共用
    val appCtx = LocalContext.current

    // ---- 背景就绪状态 ----
    // 关键修复：背景解码与玻璃烘焙原来是两条独立的异步链，烘焙会抢在解码完成前
    // 读到旧图（或 null → 默认图），之后就再也不重算 ——「换成自定义背景，玻璃里还是默认背景」。
    // 现在用「版本号 + 解码结果」打包成一个状态，只有版本对得上才算就绪。
    var bgReady by remember { mutableStateOf<ReadyBackground?>(null) }
    LaunchedEffect(vm.hasCustomBg, vm.bgVersion) {
        val targetVersion = vm.bgVersion
        val bmp = withContext(Dispatchers.IO) {
            if (vm.hasCustomBg) {
                runCatching { BackgroundStore.load(appCtx)?.asImageBitmap() }.getOrNull()
            } else null
        }
        bgReady = ReadyBackground(targetVersion, bmp)
    }
    val readyBg = bgReady?.takeIf { it.version == vm.bgVersion }
    val isBgReady = readyBg != null
    val customBitmap: ImageBitmap? = readyBg?.bitmap

    // 预烘焙的玻璃底图：模糊只算一次，面板只做平移裁切（滚动不掉帧）
    val density = LocalDensity.current
    val densityScale = density.density
    val cfg = LocalConfiguration.current
    var rootSize by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    val screenWpx = if (rootSize.width > 0) rootSize.width
        else with(density) { cfg.screenWidthDp.dp.roundToPx() }
    val screenHpx = if (rootSize.height > 0) rootSize.height
        else with(density) { cfg.screenHeightDp.dp.roundToPx() }
    val glassBackdrop by produceState<GlassBackdrop?>(
        initialValue = null,
        isBgReady,
        customBitmap,
        vm.glassMode,
        vm.effectiveGlassBlur,
        vm.effectiveBgBlur,
        screenWpx,
        screenHpx
    ) {
        // 背景还没就绪：保持上一份结果，宁可暂时用旧图，也不烘焙出「默认背景」的错图
        if (!isBgReady) return@produceState
        // 实色模式（含性能档「低」）不需要背景糊图：直接放弃烘焙，省掉一次全屏模糊，滑动更稳
        if (vm.glassStyle.mode == com.ctimer2.ui.theme.GlassMode.SOLID) {
            value = null
            return@produceState
        }
        value = buildGlassBackdrop(
            context = appCtx,
            custom = customBitmap,
            blurDp = if (vm.glassMode == com.ctimer2.ui.theme.GlassMode.SOLID) 0f else vm.effectiveGlassBlur,
            bgBlurDp = if (vm.glassMode == com.ctimer2.ui.theme.GlassMode.SOLID) 0f else vm.effectiveBgBlur,
            screenWpx = screenWpx,
            screenHpx = screenHpx,
            density = densityScale,
            version = vm.bgVersion
        )
    }

    BackHandler(enabled = drawerOpen || menuOpen || summaryOpen || settingsOpen || leaderboardOpen || userOpen) {
        when {
            userOpen -> vm.closeUserPage()
            settingsOpen -> vm.closeSettingsPage()
            leaderboardOpen -> vm.closeLeaderboardPage()
            summaryOpen -> vm.closeSummaryPage()
            menuOpen -> vm.closeActionMenu()
            else -> vm.closeDrawer()
        }
    }

    // ---- 系统相册选图（Android 13+ Photo Picker，无需权限）----
    val pickBackground = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        // Photo Picker 给的临时 URI 只在本次进程内可读，且不支持 takePersistableUriPermission；
        // 这里直接把图片复制进应用私有目录（BackgroundStore），所以不需要持久化权限。
        if (uri != null) vm.saveCustomBackground(uri)
    }

    // ---- 导出成绩（SAF 保存到用户选定位置）----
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

    // ---- 导入成绩（SAF 选择文件）----
    val importScores = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            val json = ScoreBackup.readFromUri(context, uri)
            if (json == null) vm.showHint("读取失败") else vm.importFromJson(json)
        }
    }

    val launchImport = { importScores.launch(arrayOf("application/json", "text/plain", "*/*")) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = true)

                    // 只要不在主计时页（总评 / 公式 / 云端排行 / 设置 / 用户中心任一页开着），
                    // 或者抽屉 / 成绩悬浮菜单开着，就不响应整屏计时手势，避免在别的页面点按钮时误计时。
                    // 注意：这里必须直接读 vm 的状态（组合期局部变量在 pointerInput 闭包里会停留在旧值）。
                    val onOtherPage = vm.summaryPageOpen ||
                        vm.leaderboardPageOpen || vm.settingsPageOpen || vm.userPageOpen
                    if (onOtherPage || vm.drawerOpen || vm.actionMenuOpen) {
                        down.consume()
                        waitForUpOrCancellation()
                        return@awaitEachGesture
                    }

                    val wasRunning = vm.timerState == TimerState.RUNNING
                    vm.onPressStart()

                    if (wasRunning) {
                        while (true) {
                            val ev = awaitPointerEvent()
                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                            if (!ch.pressed) break
                        }
                        vm.onPressEnd()
                        return@awaitEachGesture
                    }

                    var total = Offset.Zero
                    var dragged = false
                    // 触发阈值放小，轮盘几乎是「一划就出来」，更跟手
                    val threshold = 16.dp.toPx()
                    // 轮盘几何全部取自 WheelGeometry，和渲染端共用一套数字
                    val deadZonePx = with(density) {
                        WheelGeometry.CenterSize.toPx() / 2f + WheelGeometry.DeadZonePadding.toPx()
                    }
                    val slotSweep = 360.0 / WheelSlot.COUNT
                    while (true) {
                        val ev = awaitPointerEvent()
                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                        if (!ch.pressed) break
                        total += ch.positionChange()
                        if (!dragged && total.getDistance() > threshold) {
                            dragged = true
                            vm.onCancel()
                            // 在手指按下的位置弹出轮盘（CS-Timer 的手感）
                            vm.openWheel(down.position.x, down.position.y)
                        }
                        if (dragged) {
                            val dx = ch.position.x - vm.wheelCenterX
                            val dy = ch.position.y - vm.wheelCenterY
                            val dist = kotlin.math.sqrt(dx * dx + dy * dy)
                            if (dist < deadZonePx) {
                                vm.updateWheelSlot(WheelSlot.CANCEL)
                            } else {
                                // 按钮附近直接判定为最近的那个，命中半径外再退回按角度分扇区，
                                // 保证「滑到哪个按钮就亮哪个」，手指稍偏也不会闪成隔壁
                                val deg = Math.toDegrees(kotlin.math.atan2(dy, dx).toDouble())
                                val rel = ((deg + 90.0 + slotSweep / 2.0) % 360.0 + 360.0) % 360.0
                                // 按角度分扇区：每个按钮占 72°，滑向哪个方向就亮哪个
                                vm.updateWheelSlot(
                                    (rel / slotSweep).toInt().coerceIn(0, WheelSlot.COUNT - 1)
                                )
                            }
                            ch.consume()
                        }
                    }
                    if (dragged) vm.releaseWheel() else vm.onPressEnd()
                }
            }
    ) {
        CompositionLocalProvider(
            LocalAppFontFamily provides vm.fontMode.fontFamily,
            LocalAppFontColor provides vm.fontPalette.color,
            LocalGlass provides vm.glassStyle,
            com.ctimer2.ui.theme.LocalPerfMode provides vm.perfMode,
            LocalBackgroundSpec provides BackgroundSpec(customBitmap, vm.bgVersion),
            LocalGlassBackdrop provides glassBackdrop
        ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onGloballyPositioned { if (it.size.width > 0) rootSize = it.size }
        ) {
        // 底层：自定义背景图或内置默认背景图（默认保持清晰）
        AppBackground(customBitmap, vm.effectiveBgBlur)

        // 云端上传提示（底部浮出的小玻璃条：从下方滑入 + 淡入 + 轻微放大，慢慢「凝成玻璃」）
        AnimatedVisibility(
            visible = vm.cloudUploadHint != null,
            enter = slideInVertically(animationSpec = tween(300, easing = FastOutSlowInEasing)) { it } +
                fadeIn(tween(220)) + scaleIn(initialScale = 0.86f, animationSpec = tween(300, easing = FastOutSlowInEasing)),
            exit = slideOutVertically(animationSpec = tween(200, easing = FastOutSlowInEasing)) { it } +
                fadeOut(tween(140)) + scaleOut(targetScale = 0.9f, animationSpec = tween(200)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .zIndex(3f)
        ) {
            FrostedGlass(
                modifier = Modifier.padding(bottom = 26.dp),
                shape = RoundedCornerShape(14.dp),
                tintAlphaShift = 0.10f,
                highlighted = true
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.size(22.dp)) { IconCloud() }
                    Spacer(Modifier.width(9.dp))
                    Text(
                        text = vm.cloudUploadHint ?: "",
                        fontSize = 13.sp,
                        color = DragonCatBlue.TextPrimary
                    )
                }
            }
        }

        // 内容区整块切换页面：新页面从侧栏这一侧「释放」滑入
        val sidePad by animateDpAsState(
            targetValue = if (isRunning) 0.dp else 56.dp,
            animationSpec = tween(220),
            label = "sidePad"
        )
        AnimatedContent(
            targetState = page,
            transitionSpec = {
                // 性能档位决定切页动效强度：华丽=完整空间推近；中等=缩短；低=只淡入
                val perf = vm.perfMode
                val dur = when (perf) {
                    com.ctimer2.ui.theme.PerfMode.LUXE -> 400
                    com.ctimer2.ui.theme.PerfMode.BALANCED -> 260
                    com.ctimer2.ui.theme.PerfMode.LOW -> 180
                }
                val slideSpec = tween<IntOffset>(dur, easing = FastOutSlowInEasing)
                val fadeSpec = tween<Float>(dur - 40, easing = FastOutSlowInEasing)
                val scaleSpec = tween<Float>(dur, easing = FastOutSlowInEasing)
                if (perf == com.ctimer2.ui.theme.PerfMode.LOW || !vm.animationsEnabled) {
                    fadeIn(fadeSpec) togetherWith fadeOut(fadeSpec)
                } else {
                // 新页面从右侧推近（滑入 + 淡入 + 0.94→1 放大），旧页面向左淡出并轻微缩小
                (slideInHorizontally(animationSpec = slideSpec) { it / 2 } +
                    fadeIn(fadeSpec) +
                    scaleIn(
                        initialScale = 0.94f,
                        transformOrigin = TransformOrigin(0.15f, 0.5f),
                        animationSpec = scaleSpec
                    ))
                    .togetherWith(
                        slideOutHorizontally(animationSpec = slideSpec) { -it / 4 } +
                            fadeOut(tween(260, easing = FastOutSlowInEasing)) +
                            scaleOut(
                                targetScale = 0.92f,
                                transformOrigin = TransformOrigin(0.15f, 0.5f),
                                animationSpec = scaleSpec
                            )
                    )
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .padding(start = sidePad),
            label = "page"
        ) { p ->
                when (p) {
                    AppPage.NORMAL -> NormalPage(
                        vm = vm,
                        isRunning = isRunning,
                        timerColor = timerColor,
                        menuOpen = menuOpen,
                        inputHint = inputHint
                    )

                    AppPage.SUMMARY -> {
                        val currentName = vm.sessions
                            .firstOrNull { it.id == vm.currentSessionId }?.name ?: "默认列表"
                        SummaryPage(
                            summary = vm.summary(),
                            wca = vm.wcaStats(),
                            sessionName = currentName,
                            onBack = { vm.closeSummaryPage() },
                            onAddManual = { text -> vm.addManualSolve(text) }
                        )
                    }

                    AppPage.LEADERBOARD -> LeaderboardScreen(
                        defaultSession = vm.currentSessionName,
                        userName = vm.userName,
                        onBack = { vm.closeLeaderboardPage() }
                    )

                    AppPage.USER -> UserScreen(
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

                    AppPage.SETTINGS -> SettingsPage(
                        useCustomBackground = vm.hasCustomBg,
                        font = vm.fontMode,
                        palette = vm.fontPalette,
                        glassMode = vm.glassMode,
                        glassBlur = vm.glassBlur,
                        bgBlur = vm.bgBlur,
                        perfMode = vm.perfMode,
                        scrambleHintOn = vm.scrambleHintOn,
                        uiStyle = vm.uiStyle,
                        nativeDark = vm.nativeDark,
                        sidebarEntries = vm.sidebarEntries,
                        showMillis = vm.showMillis,
                        autoNextScramble = vm.autoNextScramble,
                        hideRunningTime = vm.hideRunningTime,
                        keepScreenOn = vm.keepScreenOn,
                        soundCue = vm.soundCue,
                        vibrateCue = vm.vibrateCue,
                        holdDelayMs = vm.holdDelayMs,
                        inspectionOn = vm.inspectionOn,
                        hintMessage = vm.hintMessage,
                        onPickBackground = {
                            pickBackground.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        onClearBackground = { vm.clearCustomBackground() },
                        onSelectFont = { vm.setFont(it) },
                        onSelectPalette = { vm.applyFontPalette(it) },
                        onSelectGlassMode = { vm.applyGlassMode(it) },
                        onGlassBlurChange = { vm.applyGlassBlur(it) },
                        onBgBlurChange = { vm.applyBgBlur(it) },
                        onSelectPerfMode = { vm.applyPerfMode(it) },
                        onSetScrambleHint = { vm.setScrambleHint(it) },
                        onSelectUiStyle = { vm.applyUiStyle(it) },
                        onSetNativeDark = { vm.updateNativeDark(it) },
                        onMoveSidebar = { index, delta -> vm.moveSidebarItem(index, delta) },
                        onSetSidebarVisible = { item, visible -> vm.setSidebarVisible(item, visible) },
                        onResetSidebar = { vm.resetSidebarConfig() },
                        onSetShowMillis = { vm.updateShowMillis(it) },
                        onSetAutoNextScramble = { vm.updateAutoNextScramble(it) },
                        onSetHideRunningTime = { vm.updateHideRunningTime(it) },
                        onSetKeepScreenOn = { vm.updateKeepScreenOn(it) },
                        onSetSoundCue = { vm.updateSoundCue(it) },
                        onSetVibrateCue = { vm.updateVibrateCue(it) },
                        onSetHoldDelayMs = { vm.updateHoldDelayMs(it) },
                        onSetInspectionOn = { vm.updateInspectionOn(it) },
                        onExport = {
                            scope.launch {
                                exportScores.launch("ctimer2_scores.json")
                            }
                        },
                        onImport = { launchImport() },
                        onResetCards = { vm.resetCardOffsets() },
                        versionName = vm.versionName,
                        onCheckUpdate = { vm.checkForUpdate(manual = true) },
                        onBack = { vm.closeSettingsPage() }
                    )
                }
        }

        // 侧栏常驻最上层：抽屉从它背后被「拉开」，而不是盖在它身上
        AnimatedVisibility(
            visible = !isRunning,
            enter = fadeIn() + expandHorizontally(animationSpec = tween(220)),
            exit = fadeOut() + shrinkHorizontally(animationSpec = tween(220)),
            modifier = Modifier
                .align(Alignment.CenterStart)
                .zIndex(2f)
        ) {
            DrawerSideBar(
                onOpen = { vm.openDrawer() },
                entries = vm.sidebarEntries,
                onItemClick = { item ->
                    when (item) {
                        SidebarItem.SUMMARY -> vm.toggleSummaryPage()
                        SidebarItem.LEADERBOARD -> vm.toggleLeaderboardPage()
                        SidebarItem.IMPORT -> launchImport()
                        SidebarItem.SETTINGS -> vm.toggleSettingsPage()
                        SidebarItem.USER -> vm.toggleUserPage()
                    }
                }
            )
        }

        // 轮盘菜单（在手指按下的位置弹出，松手执行高亮项，拖回中心则取消）
        AnimatedVisibility(
            visible = vm.wheelOpen && !isRunning,
            enter = fadeIn(tween(140)),
            exit = fadeOut(tween(120)),
            modifier = Modifier
                .fillMaxSize()
                .zIndex(4f)
        ) {
            RadialWheelMenu(
                centerX = vm.wheelCenterX,
                centerY = vm.wheelCenterY,
                selected = vm.wheelSelected,
                items = DefaultWheelItems
            )
        }

        // 抽屉遮罩（只压暗内容区，侧栏本身在最上层不受影响）
        AnimatedVisibility(
            visible = drawerOpen,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.zIndex(1f)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(DragonCatBlue.Scrim)
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            vm.closeDrawer()
                        }
                    }
            )
        }

        // 抽屉面板：与侧栏联动。上层侧栏不动，抽屉从它背后滑出 = 侧栏被拉开的效果
        AnimatedVisibility(
            visible = drawerOpen,
            // 弹性呼出：低刚度 + 中弹跳，会轻轻过冲再回位，比线性时间动画「Q 弹」
            enter = slideInHorizontally(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessLow
                )
            ) { -it } + fadeIn(tween(180)),
            exit = slideOutHorizontally(
                animationSpec = tween(240, easing = FastOutSlowInEasing)
            ) { -it } + fadeOut(tween(160)),
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 56.dp)
                .zIndex(1f)
        ) {
            DrawerContent(
                sessions = vm.sessions,
                currentSessionId = vm.currentSessionId,
                viewMode = vm.viewModeState,
                countOf = { sid -> vm.solveCounts[sid] ?: 0 },
                onSelect = { vm.selectSession(it) },
                onSelectView = { vm.setViewMode(it) },
                onOpenSummary = { vm.toggleSummaryPage() },
                onOpenLeaderboard = { vm.toggleLeaderboardPage() },
                onCreate = { vm.createSession(it) },
                onRename = { id, name -> vm.renameSession(id, name) },
                onDelete = { vm.deleteSession(it) }
            )
        }

        // ---- 覆盖层：首次引导 / 更新日志（永远在最上层，且吃掉所有手势）----
        if (vm.onboardingVisible) {
            OnboardingCard(onCreate = { vm.completeOnboarding(it) })
        }
        val entry = vm.changelogEntry
        if (vm.changelogOpen && entry != null) {
            ChangelogDialog(
                entry = entry,
                onConfirm = { vm.dismissChangelog(never = false) },
                onMute = { vm.dismissChangelog(never = true) }
            )
        }
        // 应用内更新：比更新日志更高一层（新版本提示最优先）
        if (vm.updateDialogOpen && vm.updateState !is UpdateState.Idle) {
            UpdateDialog(
                state = vm.updateState,
                currentVersion = vm.versionName,
                onDownload = { vm.downloadUpdate() },
                onInstall = { vm.installUpdate() },
                onCancelDownload = { vm.cancelUpdateDownload() },
                onDismiss = { vm.dismissUpdateDialog() },
                onSkip = { vm.skipThisUpdate() }
            )
        }
        }}
    }
}

/** 背景：自定义图（私有目录）优先，否则用内置默认背景图。默认保持清晰，只在设置里调高时才模糊 */
@Composable
private fun AppBackground(customBitmap: ImageBitmap?, blurDp: Float) {
    Box(modifier = Modifier.fillMaxSize().background(DragonCatBlue.BackgroundDeep)) {
        if (customBitmap != null) {
            Image(
                bitmap = customBitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (blurDp > 0f) Modifier.backgroundBlur(blurDp) else Modifier)
            )
        } else {
            Image(
                painter = painterResource(R.drawable.default_background),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (blurDp > 0f) Modifier.backgroundBlur(blurDp) else Modifier)
            )
        }
        // 一层极淡的奶白雾面，压低背景对比度，让前景文字更清楚
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0x14FFFFFF))
        )
    }
}

/** 背景整体模糊（可选，默认 0 即不模糊） */
@Composable
private fun Modifier.backgroundBlur(blurDp: Float): Modifier {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        this.blur(radius = blurDp.dp, edgeTreatment = BlurredEdgeTreatment.Unbounded)
    } else {
        this
    }
}

/**
 * 实时刷新的计时数字：逐帧状态只留在这个小组件里，运行中每帧只重组它自己，
 * 不会带着整个 TimerScreen / NormalPage 一起重组。
 */
@Composable
private fun LiveTimerDisplay(
    vm: TimerViewModel,
    isRunning: Boolean,
    menuOpen: Boolean,
    color: Color
) {
    var displayText by remember { mutableStateOf("0.00") }
    LaunchedEffect(isRunning) {
        while (isRunning) {
            withFrameNanos {
                displayText = Stats.format(vm.currentElapsedMs())
            }
        }
    }
    LaunchedEffect(isRunning, vm.lastFinishedMs, vm.lastFinishedPenalty) {
        if (!isRunning) {
            displayText = when {
                vm.lastFinishedPenalty == Penalty.DNF -> "DNF"
                else -> vm.lastFinishedMs?.let { Stats.format(it) } ?: "0.00"
            }
        }
    }
    // 观察期倒计时（15..1 / 0 / +2 / DNF）：逐帧刷新只重组这一块
    val inspecting = vm.inspectionActive
    var inspectText by remember { mutableStateOf("15") }
    LaunchedEffect(inspecting) {
        while (vm.inspectionActive) {
            withFrameNanos {
                inspectText = Stats.formatInspection(vm.inspectionElapsedMs())
            }
        }
    }
    val shownText = when {
        inspecting -> inspectText
        menuOpen -> vm.browsedSolve()?.let { s ->
            val eff = Penalty.effectiveMs(s.timeMs, s.penalty)
            when {
                eff == null -> "DNF"
                s.penalty == Penalty.PLUS2 -> Stats.format(eff)
                else -> Stats.format(eff)
            }
        } ?: displayText
        isRunning && vm.hideRunningTime -> "• • •"
        else -> displayText
    }
    val shownColor = when {
        inspecting -> when (Stats.inspectionLevel(vm.inspectionElapsedMs())) {
            2 -> DragonCatBlue.ResultWorse
            1 -> DragonCatBlue.HoldColor
            else -> DragonCatBlue.PrimaryBlue
        }
        else -> color
    }
    TimerDisplay(
        text = shownText,
        color = shownColor,
        enlarged = isRunning || inspecting
    )
}

@Composable
private fun NormalPage(
    vm: TimerViewModel,
    isRunning: Boolean,
    timerColor: Color,
    menuOpen: Boolean,
    inputHint: String?
) {
    val ctx = LocalContext.current
    // 点某条成绩后弹出的操作目标（罚时 / 删除 / 复制打乱）
    var detailRow by remember { mutableStateOf<ResultRow?>(null) }
    Row(modifier = Modifier.fillMaxSize()) {
        // 卡片区：长按卡片可拖动
        AnimatedVisibility(
            visible = !isRunning,
            enter = fadeIn() + expandHorizontally(),
            exit = fadeOut() + shrinkHorizontally()
        ) {
            Column(
                modifier = Modifier
                    .width(240.dp)
                    .fillMaxHeight()
                    .padding(start = 8.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                DraggableCard(
                    cardKey = "logo",
                    initialOffset = vm.logoOffset,
                    onOffsetCommit = { x, y -> vm.saveCardOffset("logo", x, y) }
                ) {
                    LogoCard(
                        modifier = Modifier.fillMaxWidth(),
                        marqueeText = vm.achievement,
                        badgeLabel = vm.achievementLabel,
                        inputHint = inputHint
                    )
                }

                DraggableCard(
                    cardKey = "list",
                    initialOffset = vm.listOffset,
                    onOffsetCommit = { x, y -> vm.saveCardOffset("list", x, y) },
                    modifier = Modifier.weight(1f),
                    fillRemaining = true
                ) {
                    // 切换条与成绩列表合成一张完整卡片（玻璃面板）
                    FrostedGlass(
                        modifier = Modifier.fillMaxSize(),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(modifier = Modifier.fillMaxSize()) {
                        ListModeSwitcher(
                            mode = vm.viewModeState,
                            onChange = { vm.setViewMode(it) },
                            embedded = true
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(DragonCatBlue.Divider)
                        )
                        AnimatedContent(
                            targetState = vm.viewModeState to vm.currentSessionId,
                            transitionSpec = { fadeIn() togetherWith fadeOut() },
                            label = "listContent",
                            modifier = Modifier.weight(1f)
                        ) { _ ->
                            ResultListCard(
                                rows = vm.resultRows(),
                                modifier = Modifier.fillMaxSize(),
                                embedded = true,
                                onRowClick = { detailRow = it }
                            )
                        }
                        }
                    }
                }
            }
        }

        // 主计时区
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            // 未开始复原前显示打乱公式（中文口诀 + 字母对照）
            AnimatedVisibility(visible = !isRunning && !menuOpen) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .widthIn(max = 420.dp)
                        .padding(horizontal = 24.dp)
                ) {
                    if (vm.scrambleHintOn) {
                        Text(
                            text = Scramble.toChinese(vm.scramble),
                            fontWeight = FontWeight.Medium,
                            fontSize = 16.sp,
                            lineHeight = 22.sp,
                            textAlign = TextAlign.Center,
                            color = DragonCatBlue.TextPrimary
                        )
                        Spacer(Modifier.height(4.dp))
                    } else {
                        Spacer(Modifier.height(2.dp))
                    }
                    Text(
                        text = vm.scramble,
                        fontFamily = FontFamily.Monospace,
                        fontSize = if (vm.scrambleHintOn) 11.sp else 14.sp,
                        lineHeight = if (vm.scrambleHintOn) 15.sp else 20.sp,
                        textAlign = TextAlign.Center,
                        color = if (vm.scrambleHintOn) DragonCatBlue.TextSecondary else DragonCatBlue.TextPrimary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                cm.setPrimaryClip(android.content.ClipData.newPlainText("scramble", vm.scramble))
                                vm.showHint("已复制打乱公式")
                            }
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }
            Spacer(Modifier.height(10.dp))

            // 计时数字：扁平显示，不加任何材质底板
            LiveTimerDisplay(
                vm = vm,
                isRunning = isRunning,
                menuOpen = menuOpen,
                color = timerColor
            )
            Spacer(Modifier.height(18.dp))
            StatsRow(
                ao5 = Stats.formatStat(vm.ao5),
                avg = Stats.formatStat(vm.avg),
                last = when {
                    vm.solves.firstOrNull()?.penalty == Penalty.DNF -> "DNF"
                    else -> vm.lastMs?.let { Stats.format(it) } ?: "--"
                },
                dimmed = isRunning
            )
        }
    }

    // ---- 单条成绩操作弹窗（+2 / DNF / 复制打乱 / 删除）----
    detailRow?.let { row ->
        val target = vm.solves.firstOrNull { it.id == row.id }
        if (target == null) {
            detailRow = null
        } else {
            SolveRowDialog(
                row = row,
                scramble = target.scramble,
                onSetPenalty = { p ->
                    vm.setSolvePenalty(target.id, p)
                    detailRow = null
                },
                onDelete = {
                    vm.deleteSolveById(target.id)
                    detailRow = null
                },
                onCopyScramble = {
                    val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("scramble", target.scramble ?: ""))
                    vm.showHint("已复制打乱公式")
                    detailRow = null
                },
                onDismiss = { detailRow = null }
            )
        }
    }
}

/** 单条成绩操作：点列表里任意一条成绩弹出 */
@Composable
private fun SolveRowDialog(
    row: ResultRow,
    scramble: String?,
    onSetPenalty: (Int) -> Unit,
    onDelete: () -> Unit,
    onCopyScramble: () -> Unit,
    onDismiss: () -> Unit
) {
    val timeText = when (row.penalty) {
        Penalty.DNF -> "DNF"
        Penalty.PLUS2 -> Stats.format(row.timeMs) + " (+2)"
        else -> Stats.format(row.timeMs)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("第 ${row.index} 条 · $timeText", fontSize = 15.sp, color = DragonCatBlue.TextPrimary) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                if (!scramble.isNullOrBlank()) {
                    Text(
                        text = "打乱：$scramble",
                        fontSize = 11.sp,
                        color = DragonCatBlue.TextSecondary,
                        lineHeight = 15.sp,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }
                DialogAction("正常成绩", enabled = row.penalty != Penalty.NONE) { onSetPenalty(Penalty.NONE) }
                DialogAction("+2 罚时（成绩 +2 秒）", enabled = row.penalty != Penalty.PLUS2) { onSetPenalty(Penalty.PLUS2) }
                DialogAction("DNF（未完成）", enabled = row.penalty != Penalty.DNF) { onSetPenalty(Penalty.DNF) }
                if (!scramble.isNullOrBlank()) {
                    DialogAction("复制打乱公式") { onCopyScramble() }
                }
                DialogAction("删除这条成绩", danger = true) { onDelete() }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭", color = DragonCatBlue.TextSecondary) }
        }
    )
}

@Composable
private fun DialogAction(
    text: String,
    enabled: Boolean = true,
    danger: Boolean = false,
    onClick: () -> Unit
) {
    val color = when {
        !enabled -> DragonCatBlue.TextSecondary.copy(alpha = 0.45f)
        danger -> DragonCatBlue.ResultWorse
        else -> DragonCatBlue.TextPrimary
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 9.dp)
    ) {
        Text(text = text, fontSize = 13.sp, color = color)
    }
}

@Composable
private fun StatsRow(ao5: String, avg: String, last: String, dimmed: Boolean) {
    val valueColor = if (dimmed) DragonCatBlue.TextSecondary else DragonCatBlue.TimerText
    Row(
        modifier = Modifier.padding(horizontal = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(48.dp)
    ) {
        StatItem("ao5", ao5, valueColor)
        StatItem("avg", avg, valueColor)
        StatItem("last", last, valueColor)
    }
}

@Composable
private fun StatItem(label: String, value: String, valueColor: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = DragonCatBlue.TextSecondary)
        Spacer(Modifier.height(4.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium, color = valueColor)
    }
}
