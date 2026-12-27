package com.ctimer2.ui

import android.app.Application
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ctimer2.data.AppDatabase
import com.ctimer2.data.SessionDataStore
import com.ctimer2.data.SessionEntity
import com.ctimer2.data.SolveRecord
import androidx.room.withTransaction
import com.ctimer2.network.GitHubRepository
import com.ctimer2.network.ScorePayload
import com.ctimer2.ui.components.ResultRow
import com.ctimer2.ui.components.WheelSlot
import com.ctimer2.ui.theme.DragonCatBlue
import com.ctimer2.ui.theme.GlassMode
import com.ctimer2.ui.theme.GlassStyle
import com.ctimer2.ui.theme.PerfMode
import com.ctimer2.util.BackgroundStore
import com.ctimer2.util.Penalty
import com.ctimer2.util.Scramble
import com.ctimer2.util.ScoreBackup
import com.ctimer2.util.Stats
import com.ctimer2.util.TimeFormat
import com.ctimer2.util.Summary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

enum class TimerState { IDLE, HOLDING, READY, RUNNING }

/** 右侧内容区当前显示的功能页（切换式，同一时刻最多一个） */
enum class AppPageKey { SUMMARY, SETTINGS, LEADERBOARD, USER }

/** 卡片区展示的列表视图（总评已独立成页，见 summaryPageOpen） */
enum class ListViewMode { BY_TIME, BY_SCORE }

/** 可切换的字体 */
enum class AppFont(val label: String) {
    MONO("等宽"),
    SANS("黑体"),
    SERIF("宋体"),
    CURSIVE("手写");

    val fontFamily: androidx.compose.ui.text.font.FontFamily
        get() = when (this) {
            MONO -> androidx.compose.ui.text.font.FontFamily.Monospace
            SANS -> androidx.compose.ui.text.font.FontFamily.SansSerif
            SERIF -> androidx.compose.ui.text.font.FontFamily.Serif
            CURSIVE -> androidx.compose.ui.text.font.FontFamily.Cursive
        }
}

/** 可选的字体颜色 */
enum class FontPalette(val label: String, val argb: Long) {
    INK("深蓝灰", 0xFF23384D),
    BLACK("墨黑", 0xFF141414),
    GREEN("墨绿", 0xFF1F5A46),
    WINE("酒红", 0xFF7A2B33),
    BLUE("靛蓝", 0xFF2C4A82);

    val color: Color get() = Color(argb)
}

class TimerViewModel(app: Application) : AndroidViewModel(app) {

    private val sessionDao = AppDatabase.getInstance(app).sessionDao()
    private val solveDao = AppDatabase.getInstance(app).solveDao()
    private val dataStore = SessionDataStore(app)

    // ---- 计时状态 ----
    var timerState by mutableStateOf(TimerState.IDLE)
        private set
    var startNanos by mutableStateOf(0L)
        private set
    var lastFinishedMs by mutableStateOf<Long?>(null)
        private set
    var flashColor by mutableStateOf<Color?>(null)
        private set

    // ---- WCA 15 秒观察（可选开关）----
    /** 观察阶段开始时刻（elapsedRealtimeNanos）；非空表示正在观察倒计时 */
    var inspectionStartNanos by mutableStateOf<Long?>(null)
        private set
    /** 本次复原因观察超时锁定的罚时（开表时确定，停表写入成绩） */
    var pendingPenalty by mutableStateOf(Penalty.NONE)
        private set
    /** 最近一次停表的罚时（用于把大字结果正确显示成 +2 / DNF） */
    var lastFinishedPenalty by mutableStateOf(Penalty.NONE)
        private set
    private var inspectionJob: Job? = null

    val inspectionActive: Boolean
        get() = inspectionStartNanos != null

    fun inspectionElapsedMs(): Long =
        inspectionStartNanos?.let { (SystemClock.elapsedRealtimeNanos() - it) / 1_000_000L } ?: 0L

    /** 开始 15 秒观察：启动计时循环，在剩余 8 秒 / 12 秒处提示 */
    private fun beginInspection() {
        inspectionStartNanos = SystemClock.elapsedRealtimeNanos()
        pendingPenalty = Penalty.NONE
        lastFinishedPenalty = Penalty.NONE
        inspectionJob?.cancel()
        inspectionJob = viewModelScope.launch {
            var warned8 = false
            var warned12 = false
            while (inspectionStartNanos != null) {
                val e = inspectionElapsedMs()
                if (!warned8 && e >= 7000L) {
                    warned8 = true
                    playCue(short = true)
                }
                if (!warned12 && e >= 11000L) {
                    warned12 = true
                    playCue(short = false)
                }
                if (e > 22000L) break
                delay(40)
            }
        }
    }

    // ---- 多列表状态 ----
    var sessions by mutableStateOf<List<SessionEntity>>(emptyList())
        private set
    var currentSessionId by mutableStateOf<Long?>(null)
        private set
    var solves by mutableStateOf<List<SolveRecord>>(emptyList())
        private set

    /** 每个列表的成绩条数（抽屉左栏用）：一次 GROUP BY 拿全，而不是只统计当前列表 */
    var solveCounts by mutableStateOf<Map<Long, Int>>(emptyMap())
        private set

    // ---- 抽屉 ----
    var drawerOpen by mutableStateOf(false)
        private set

    // ---- 列表视图模式 ----
    var viewModeState by mutableStateOf(ListViewMode.BY_TIME)
        private set

    // ---- 用户系统页面 ----
    var userPageOpen by mutableStateOf(false)
        private set

    fun toggleUserPage() = switchPage(AppPageKey.USER)

    fun closeUserPage() {
        userPageOpen = false
    }

    // ---- 页面切换核心：同一时刻只有一个功能页开着 ----
    private fun switchPage(key: AppPageKey) {
        val wasOpen = when (key) {
            AppPageKey.SUMMARY -> summaryPageOpen
            AppPageKey.SETTINGS -> settingsPageOpen
            AppPageKey.LEADERBOARD -> leaderboardPageOpen
            AppPageKey.USER -> userPageOpen
        }
        // 先全关：保证任何时候都只有一个页面，而不是层层叠加
        summaryPageOpen = false
        settingsPageOpen = false
        leaderboardPageOpen = false
        userPageOpen = false
        actionMenuOpen = false
        browseIndex = null
        drawerOpen = false
        if (wasOpen) return  // 再次点击同一个图标 = 收起，回到主界面

        when (key) {
            AppPageKey.SUMMARY -> summaryPageOpen = true
            AppPageKey.SETTINGS -> settingsPageOpen = true
            AppPageKey.LEADERBOARD -> leaderboardPageOpen = true
            AppPageKey.USER -> userPageOpen = true
        }
    }

    // ---- 成绩总评独立页面 ----
    var summaryPageOpen by mutableStateOf(false)
        private set

    /** 点侧栏图标是切换语义：已经在总评页时再点一次就回主界面，不用再找返回按钮 */
    fun toggleSummaryPage() = switchPage(AppPageKey.SUMMARY)

    fun closeSummaryPage() {
        summaryPageOpen = false
    }

    // ---- 打乱公式（csTimer 风格 random-move） ----
    // 带历史，轮盘可以前后翻：下一个 = 更新的一条（翻到最新后再按就生成新的），上一个 = 更早的一条
    private val scrambleHistory = mutableStateListOf(Scramble.generate())

    /** 当前显示历史里的第几条，0 = 最新 */
    var scrambleIndex by mutableStateOf(0)
        private set

    /** 当前打乱公式（历史与索引都是 State，读取即参与重组） */
    val scramble: String
        get() = scrambleHistory.getOrNull(scrambleIndex) ?: scrambleHistory.firstOrNull() ?: ""

    /** 历史里可翻的条数 */
    val scrambleHistorySize: Int get() = scrambleHistory.size

    /** 当前位置，形如「3/12」，给提示条用 */
    val scramblePosition: String get() = "${scrambleIndex + 1}/$scrambleHistorySize"

    /** 生成一条新打乱并插到最前（停表后自动调用，也可由「下一个打乱」触发） */
    fun refreshScramble() {
        scrambleHistory.add(0, Scramble.generate())
        while (scrambleHistory.size > MAX_SCRAMBLE_HISTORY) {
            scrambleHistory.removeAt(scrambleHistory.lastIndex)
        }
        scrambleIndex = 0
    }

    /**
     * 轮盘「上一个打乱」：往回翻一条更早的公式。
     * 已经在最早一条时返回 false —— 让调用方给个提示，而不是按了毫无反应。
     */
    fun scramblePrev(): Boolean {
        if (scrambleIndex >= scrambleHistory.lastIndex) return false
        scrambleIndex += 1
        return true
    }

    /**
     * 轮盘「下一个打乱」：先回到更新的一条；已经是最新时直接生成一条全新的。
     *
     * 以前这里只有 `if (index > 0) index--`，默认状态（index = 0，也就是刚打开 App 或刚停表）
     * 按下去什么都不发生，看起来就是个假按钮。现在保证每次按都有新公式。
     */
    fun scrambleNext(): Boolean {
        if (scrambleIndex > 0) {
            scrambleIndex -= 1
        } else {
            refreshScramble()
        }
        return true
    }

    // ---- 云端排行榜独立页面 ----
    var leaderboardPageOpen by mutableStateOf(false)
        private set

    fun toggleLeaderboardPage() = switchPage(AppPageKey.LEADERBOARD)

    fun closeLeaderboardPage() {
        leaderboardPageOpen = false
    }

    // ---- 新用户引导 / 更新日志 ----
    /** 第一次进入 App（且还没有用户名）时为 true，显示引导卡片 */
    var onboardingVisible by mutableStateOf(false)
        private set

    /** 更新日志弹窗是否显示 */
    var changelogOpen by mutableStateOf(false)
        private set

    /** 本次要展示的更新日志条目（null 表示没有内容可展示） */
    var changelogEntry by mutableStateOf<com.ctimer2.util.Changelog.Entry?>(null)
        private set

    /** 当前安装包的 versionCode，用于「更新后弹一次」的判定 */
    private var currentVersionCode: Int = 0

    /** 引导页：创建用户 → 记下已引导 → 拉一次这个账号的云端成绩 */
    fun completeOnboarding(name: String) {
        val clean = ScorePayload.sanitizeName(name, ScorePayload.MAX_USER_LEN)
        if (clean.isEmpty()) {
            showHint("先取个名字吧")
            return
        }
        onboardingVisible = false
        viewModelScope.launch {
            dataStore.setOnboarded(true)
            // 首次创建也记一次水位版本，避免刚引导完又弹「更新日志」
            dataStore.setSeenVersionCode(currentVersionCode.toLong())
        }
        // 复用登录逻辑：写用户名 + 清水位 + 强制同步该用户云端成绩
        applyUserName(clean)
    }

    /** 关闭更新日志；[never] = 点了「下次不再提醒」 */
    fun dismissChangelog(never: Boolean) {
        changelogOpen = false
        viewModelScope.launch {
            dataStore.setSeenVersionCode(currentVersionCode.toLong())
            if (never) dataStore.setChangelogMuted(true)
        }
    }

    // ---- 用户系统（只有用户名，无密码） ----
    var userName by mutableStateOf<String?>(null)
        private set

    fun applyUserName(name: String) {
        val clean = ScorePayload.sanitizeName(name, ScorePayload.MAX_USER_LEN)
        if (clean.isEmpty()) return
        userName = clean
        viewModelScope.launch {
            dataStore.setUserName(clean)
            // 同一协程里按顺序执行：先把同步水位清掉，再起新账号的强制同步。
            // 以前 clearSyncWatermark 是单独 launch，和 syncFromCloud 并行，不保证谁先谁后，
            // 重新登录同一账号时可能走成增量拉取，漏掉旧成绩。
            dataStore.clearSyncWatermark()
            showHint("已登录：$clean")
            syncFromCloud(silent = false, force = true)
        }
    }

    fun logout() {
        userName = null
        syncJob?.cancel()
        syncJob = null
        syncGeneration++
        cloudSyncing = false
        viewModelScope.launch {
            dataStore.clearUserName()
            showHint("已退出登录")
        }
    }

    // ---- 云端同步状态 ----
    /** 上次云端同步的结果，null 表示尚未同步/无异常 */
    var cloudStatus by mutableStateOf<String?>(null)
        private set
    var cloudSyncing by mutableStateOf(false)
        private set
    /** 顶部上传提示条文案，null 表示不显示 */
    var cloudUploadHint by mutableStateOf<String?>(null)
        private set

    fun clearUploadHint() { cloudUploadHint = null }

    /** 当前列表名（上传时用于标注成绩归属） */
    val currentSessionName: String
        get() = sessions.firstOrNull { it.id == currentSessionId }?.name ?: "默认列表"

    /** 同一用户在这个时间窗内重复启动，不再请求云端（省流量，也避免「每次打开都在拉」的观感） */
    private val syncThrottleMs = 15 * 60 * 1000L

    /**
     * 从 GitHub 云端拉回成绩，补进本地。
     *
     * 三重判定（针对「游客成绩 + 登录已有用户后每次启动都重复拉取」的问题）：
     * 1. **游客判定**：没有登录名时完全不碰云端。游客数据是纯本地的，
     *    以前游客态会用 `fetchScores(null)` 把**所有人的成绩**拉进本机，既污染本地列表，
     *    又导致之后每次登录都重复比对、重复拉取。
     * 2. **水位判定**：记录「上次同步的账号 + 时间」，同一账号 15 分钟内再次启动直接跳过请求；
     *    换账号或超过窗口才真正访问网络。
     * 3. **增量判定**：真正请求时带 `since`（上次同步时间往前推 5 分钟），只拉这之后有更新的 Issue，
     *    而不是每次都把仓库里所有成绩翻一遍。
     *
     * @param force 登录/切换账号时用，绕过水位判定立刻同步一次
     */
    private var syncJob: Job? = null

    /** 每次发起同步自增；旧任务被取消后它的收尾代码不会再误改 cloudSyncing */
    private var syncGeneration = 0

    fun syncFromCloud(silent: Boolean = false, force: Boolean = false) {
        val me = userName
        if (me.isNullOrBlank()) {
            // 游客：只玩本地，绝不自动拉取云端
            syncJob?.cancel()
            syncJob = null
            syncGeneration++
            cloudSyncing = false
            if (!silent) cloudStatus = "未登录，仅使用本地成绩"
            return
        }
        // 没有访问令牌：不要把「没配令牌」报成「云端连接失败」，也不要去碰网络
        if (!com.ctimer2.network.TokenStore.isConfigured) {
            syncJob?.cancel()
            syncJob = null
            syncGeneration++
            cloudSyncing = false
            if (!silent) cloudStatus = "未填写云端访问令牌，同步已暂停"
            return
        }
        // 正在同步时切了账号 / 手动重试：取消旧任务，按最新的账号重新拉。
        // 以前这里直接 `if (cloudSyncing) return`，新账号的这次同步会被丢掉，界面显示已登录却没有成绩。
        syncJob?.cancel()
        val gen = ++syncGeneration
        cloudSyncing = true
        val job = viewModelScope.launch {
            try {
                val lastUser = dataStore.lastSyncUser().first()
                val lastAt = dataStore.lastSyncAt().first() ?: 0L
                val now = System.currentTimeMillis()
                if (!force && lastUser.equals(me, ignoreCase = true) &&
                    now - lastAt in 0 until syncThrottleMs
                ) {
                    // 刚同步过，直接收工
                    if (!silent) cloudStatus = "云端已是最新"
                    return@launch
                }
                // 增量窗口：上次同步时间再往前 5 分钟，容忍时钟偏差与并发提交
                val sinceIso = if (lastUser.equals(me, ignoreCase = true) && lastAt > 0) {
                    java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
                        .apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }
                        .format(java.util.Date(lastAt - 5 * 60 * 1000L))
                } else null

                val remote = withContext(Dispatchers.IO) {
                    runCatching { GitHubRepository.fetchScores(me, sinceIso) }.getOrNull()
                }
                ensureActive()
                if (remote == null) {
                    if (!silent) cloudStatus = "云端连接失败"
                    return@launch
                }
                // 成功即记水位（即使这次没拉到新数据，也算「已检查过」）
                dataStore.setSyncWatermark(me, now)
                if (remote.isEmpty()) {
                    if (!silent) cloudStatus = "云端暂无新成绩"
                    return@launch
                }

            // 现有成绩的指纹集合。注意：远端 key 里带用户名前缀，本地没有，
            // 所以这里统一用「列表名|时间戳|毫秒」比较 —— 以前直接拿 rs.key 去比导致永远对不上，
            // 每次启动都会把同一批云端成绩重新插一遍，这才是「重复拉取」的真凶。
            val existingKeys = mutableSetOf<String>()
            val nameOf = sessions.associate { it.id to it.name }
            solveDao.getAll().forEach { r ->
                val sname = nameOf[r.sessionId] ?: return@forEach
                existingKeys += "$sname|${r.timestamp}|${r.timeMs}"
            }

            var added = 0
            remote.forEach { rs ->
                if ("${rs.session}|${rs.timestamp}|${rs.timeMs}" in existingKeys) return@forEach
                val sessionName = rs.session.ifBlank { "云端成绩" }
                var target = sessionDao.getAll().firstOrNull { it.name == sessionName }
                if (target == null) {
                    val order = sessionDao.getAll().size
                    val newId = sessionDao.insert(
                        SessionEntity(
                            name = sessionName,
                            createdAt = if (rs.timestamp > 0) rs.timestamp else System.currentTimeMillis(),
                            sortOrder = order
                        )
                    )
                    target = SessionEntity(newId, sessionName, rs.timestamp, order)
                }
                val sid = target.id
                solveDao.insert(
                    SolveRecord(
                        sessionId = sid,
                        timeMs = rs.timeMs,
                        timestamp = if (rs.timestamp > 0) rs.timestamp else System.currentTimeMillis()
                    )
                )
                existingKeys += "${rs.session}|${rs.timestamp}|${rs.timeMs}"
                added++
            }

                ensureActive()
                sessions = sessionDao.getAll()
                reloadSolves()
                if (added > 0) {
                    currentSessionId?.let { recomputeBestRecords(it, solves) }
                    scheduleBackup()
                }
                cloudStatus = if (added > 0) "从云端补入 $added 条成绩" else "云端已是最新"
            } finally {
                if (gen == syncGeneration) cloudSyncing = false
            }
        }
        syncJob = job
    }

    // ---- 成绩浏览（悬浮菜单上一条/下一条） ----
    /** null 表示未进入浏览态；否则为 solves 下标 */
    var browseIndex by mutableStateOf<Int?>(null)
        private set

    // ---- 卡片拖拽位置（dp） ----
    var logoOffset by mutableStateOf(0f to 0f)
        private set
    var listOffset by mutableStateOf(0f to 0f)
        private set

    // ---- 悬浮菜单 / 轮盘 ----
    /** 有浮层打开的语义标记（侧栏隐藏、返回键拦截、整屏手势屏蔽都用它） */
    var actionMenuOpen by mutableStateOf(false)
        private set

    /** 轮盘是否展开 */
    var wheelOpen by mutableStateOf(false)
        private set

    /** 轮盘圆心 = 手指按下点（窗口像素） */
    var wheelCenterX by mutableStateOf(0f)
        private set
    var wheelCenterY by mutableStateOf(0f)
        private set

    /** 当前高亮槽位，WheelSlot.CANCEL(-1) 表示在中心死区 */
    var wheelSelected by mutableStateOf(WheelSlot.CANCEL)
        private set

    /** 在手指按下点展开轮盘 */
    fun openWheel(x: Float, y: Float) {
        if (timerState == TimerState.RUNNING) return
        if (drawerOpen) return
        wheelCenterX = x
        wheelCenterY = y
        wheelSelected = WheelSlot.CANCEL
        wheelOpen = true
        actionMenuOpen = true
        if (browseIndex == null && solves.isNotEmpty()) browseIndex = 0
    }

    /** 手指移动时更新高亮槽位 */
    fun updateWheelSlot(slot: Int) {
        if (wheelOpen && wheelSelected != slot) wheelSelected = slot
    }

    /** 松手：执行当前高亮项；停在中心死区则什么都不做（也不会误删） */
    fun releaseWheel() {
        if (!wheelOpen) return
        val slot = wheelSelected
        wheelOpen = false
        wheelSelected = WheelSlot.CANCEL
        actionMenuOpen = false
        when (slot) {
            WheelSlot.DELETE -> if (solves.isNotEmpty()) deleteCurrentSolve()
            WheelSlot.PREV_SCORE -> if (solves.isNotEmpty()) browsePrev()
            WheelSlot.NEXT_SCORE -> if (solves.isNotEmpty()) browseNext()
            WheelSlot.NEXT_SCRAMBLE -> {
                scrambleNext()
                showHint("打乱 ${scramblePosition}")
            }
            WheelSlot.PREV_SCRAMBLE -> {
                if (scramblePrev()) showHint("打乱 ${scramblePosition}")
                else showHint("已经是最早的一条打乱")
            }
            else -> Unit
        }
        browseIndex = null
    }

    /** 取消轮盘（返回键 / 手指抬起前被打断） */
    fun cancelWheel() {
        wheelOpen = false
        wheelSelected = WheelSlot.CANCEL
        actionMenuOpen = false
        browseIndex = null
    }

    /** 兼容旧的打开入口：没有坐标时按屏幕中间展开（正常手势不会走这里） */
    fun openActionMenu() {
        if (timerState == TimerState.RUNNING) return
        if (drawerOpen) return
        openWheel(wheelCenterX.takeIf { it > 0f } ?: 0f, wheelCenterY.takeIf { it > 0f } ?: 0f)
    }

    fun closeActionMenu() = cancelWheel()

    // ---- 成就字幕 ----
    /** 非空时 Logo 卡片切换为滚动横幅；7 秒后自动清除 */
    var achievement by mutableStateOf<String?>(null)
        private set
    /** 横幅副标题，如「刷新了本列表最快」 */
    var achievementLabel by mutableStateOf<String?>(null)
        private set
    private var achievementToken = 0

    private fun showAchievement(title: String, label: String) {
        achievement = title
        achievementLabel = label
        val token = ++achievementToken
        viewModelScope.launch {
            delay(7000)
            if (achievementToken == token) {
                achievement = null
                achievementLabel = null
            }
        }
    }

    private var holdJob: Job? = null

    // ---- 设置页 / 外观 ----
    var settingsPageOpen by mutableStateOf(false)
        private set
    /** 是否使用自定义背景图（图片本身存在应用私有目录，见 BackgroundStore） */
    var hasCustomBg by mutableStateOf(false)
        private set
    /** 版本号：每次更换/清除背景自增，用来触发背景重新解码 */
    var bgVersion by mutableStateOf(0)
        private set

    // ---- 性能档位（默认中等：动效保留、玻璃呼吸关闭） ----
    var perfMode by mutableStateOf(PerfMode.BALANCED)
        private set

    /**
     * 低端机判定（ActivityManager.isLowRamDevice）。
     * 天玑 6300 + 4GB 这类设备跑全屏 blur 会明显掉帧，自动降级：
     * 模糊半径减半、默认档位降到「中等」、关掉切页的空间位移动画（只留淡入）。
     * 用户之后手动改性能档位仍然有效，这里只在启动时兜底。
     */
    var lowRamDevice by mutableStateOf(false)
        private set

    /** 实际参与渲染的面板模糊：低端机限到 6dp 以内 */
    val effectiveGlassBlur: Float
        get() = if (lowRamDevice) glassBlur.coerceAtMost(6f) else glassBlur

    /** 实际参与渲染的背景模糊：低端机直接关掉（0dp） */
    val effectiveBgBlur: Float
        get() = if (lowRamDevice) 0f else bgBlur

    /** 低端机不再做整页位移/缩放，只做淡入淡出 */
    val animationsEnabled: Boolean
        get() = !lowRamDevice

    fun applyPerfMode(mode: PerfMode) {
        perfMode = mode
        viewModelScope.launch { dataStore.setPerfMode(mode.name) }
    }

    // ---- 打乱公式：中文口诀开关 ----
    /** true = 公式上方显示「上 勾 回 …」的中文口诀；false = 只显示标准字母 */
    var scrambleHintOn by mutableStateOf(true)
        private set

    fun setScrambleHint(on: Boolean) {
        if (scrambleHintOn == on) return
        scrambleHintOn = on
        viewModelScope.launch { dataStore.setScrambleHint(on) }
    }

    // ---- 界面风格：毛玻璃（原有） / 原生安卓 Material ----
    var uiStyle by mutableStateOf(UiStyle.GLASS)
        private set

    fun applyUiStyle(style: UiStyle) {
        if (uiStyle == style) return
        uiStyle = style
        // 切到原生风格时顺手收起可能开着的抽屉/轮盘，避免残影
        drawerOpen = false
        cancelWheel()
        viewModelScope.launch { dataStore.setUiStyle(style.name) }
    }

    // ---- 左侧栏自定义（顺序 + 显隐） ----
    var sidebarEntries by mutableStateOf(SidebarConfig.DEFAULT)
        private set

    fun moveSidebarItem(from: Int, delta: Int) {
        val next = SidebarConfig.move(sidebarEntries, from, delta)
        if (next === sidebarEntries) return
        sidebarEntries = next
        persistSidebar()
    }

    fun setSidebarVisible(item: SidebarItem, visible: Boolean) {
        val next = SidebarConfig.setVisible(sidebarEntries, item, visible)
        if (next == sidebarEntries) return
        sidebarEntries = next
        persistSidebar()
    }

    /** 恢复默认侧栏：全部显示、默认顺序 */
    fun resetSidebarConfig() {
        sidebarEntries = SidebarConfig.DEFAULT
        persistSidebar()
    }

    private fun persistSidebar() {
        val encoded = SidebarConfig.encode(sidebarEntries)
        viewModelScope.launch { dataStore.setSidebarConfig(encoded) }
    }

    // ---- 新增计时设置 ----
    /** 显示到毫秒（12.345） / 百分之一秒（12.34） */
    var showMillis by mutableStateOf(false)
        private set
    /** 停表后自动生成新打乱；关掉则保留当前打乱，方便重做同一个公式 */
    var autoNextScramble by mutableStateOf(true)
        private set
    /** 计时过程中隐藏数字（专注模式） */
    var hideRunningTime by mutableStateOf(false)
        private set
    /** 计时中保持屏幕常亮 */
    var keepScreenOn by mutableStateOf(true)
        private set
    /** 停表时播放提示音 */
    var soundCue by mutableStateOf(false)
        private set
    /** 停表时震动 */
    var vibrateCue by mutableStateOf(false)
        private set
    /** 按住多久变绿可松开开始（毫秒） */
    var holdDelayMs by mutableStateOf(400L)
        private set
    /** 原生安卓风格下的深色模式 */
    var nativeDark by mutableStateOf(false)
        private set
    /** WCA 15 秒观察时间：开表前先倒计时 15 秒，超时自动 +2 / DNF */
    var inspectionOn by mutableStateOf(false)
        private set

    fun updateShowMillis(on: Boolean) {
        if (showMillis == on) return
        showMillis = on
        TimeFormat.showMillis = on
        viewModelScope.launch { dataStore.setShowMillis(on) }
    }

    fun updateAutoNextScramble(on: Boolean) {
        if (autoNextScramble == on) return
        autoNextScramble = on
        viewModelScope.launch { dataStore.setAutoNextScramble(on) }
    }

    fun updateHideRunningTime(on: Boolean) {
        if (hideRunningTime == on) return
        hideRunningTime = on
        viewModelScope.launch { dataStore.setHideRunningTime(on) }
    }

    fun updateKeepScreenOn(on: Boolean) {
        if (keepScreenOn == on) return
        keepScreenOn = on
        viewModelScope.launch { dataStore.setKeepScreenOn(on) }
    }

    fun updateSoundCue(on: Boolean) {
        if (soundCue == on) return
        soundCue = on
        viewModelScope.launch { dataStore.setSoundCue(on) }
    }

    fun updateVibrateCue(on: Boolean) {
        if (vibrateCue == on) return
        vibrateCue = on
        viewModelScope.launch { dataStore.setVibrateCue(on) }
    }

    fun updateHoldDelayMs(ms: Long) {
        val v = ms.coerceIn(100L, 1500L)
        if (holdDelayMs == v) return
        holdDelayMs = v
        viewModelScope.launch { dataStore.setHoldDelayMs(v) }
    }

    fun updateNativeDark(on: Boolean) {
        if (nativeDark == on) return
        nativeDark = on
        viewModelScope.launch { dataStore.setNativeDark(on) }
    }

    fun updateInspectionOn(on: Boolean) {
        if (inspectionOn == on) return
        inspectionOn = on
        if (!on) cancelInspection()
        viewModelScope.launch { dataStore.setInspectionOn(on) }
    }

    /** 关闭观察模式 / 切换页面时清掉观察状态 */
    private fun cancelInspection() {
        inspectionJob?.cancel()
        inspectionJob = null
        inspectionStartNanos = null
        pendingPenalty = Penalty.NONE
    }

    /** 停表提示音 / 震动（按设置开关执行，任何异常都吞掉，绝不能因为提示失败影响计时） */
    private fun playStopCues() = playCue(short = true)

    /** 提示音 + 震动；[short] = true 为停表短嘀（120ms），false 为观察 12 秒的长提醒（260ms） */
    private fun playCue(short: Boolean) {
        if (soundCue) runCatching {
            val tone = android.media.ToneGenerator(android.media.AudioManager.STREAM_MUSIC, 70)
            tone.startTone(
                if (short) android.media.ToneGenerator.TONE_PROP_BEEP else android.media.ToneGenerator.TONE_PROP_BEEP2,
                if (short) 120 else 260
            )
            viewModelScope.launch {
                delay(if (short) 260 else 420)
                runCatching { tone.release() }
            }
        }
        if (vibrateCue) runCatching {
            val app = getApplication<Application>()
            val vib = if (android.os.Build.VERSION.SDK_INT >= 31) {
                (app.getSystemService(android.content.Context.VIBRATOR_MANAGER_SERVICE)
                    as android.os.VibratorManager).defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                app.getSystemService(android.content.Context.VIBRATOR_SERVICE) as android.os.Vibrator
            }
            val len = if (short) 60L else 120L
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                vib.vibrate(android.os.VibrationEffect.createOneShot(len, android.os.VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vib.vibrate(len)
            }
        }
    }

    // ---- 材质 ----
    var glassMode by mutableStateOf(GlassMode.SOLID)
        private set
    /** 面板模糊强度（dp），0 表示不模糊、纯半透明 */
    var glassBlur by mutableStateOf(18f)
        private set
    /** 背景整体模糊强度（dp），默认 0 = 背景清晰通亮 */
    var bgBlur by mutableStateOf(0f)
        private set

    fun applyGlassMode(mode: GlassMode) {
        glassMode = mode
        viewModelScope.launch { dataStore.setGlassMode(mode.name) }
    }

    /** 模糊滑块的落盘任务：拖动时每帧都会改全局状态，写盘做 300ms 防抖，松手后才真正落盘 */
    private var blurPersistJob: Job? = null

    private fun scheduleBlurPersist() {
        blurPersistJob?.cancel()
        blurPersistJob = viewModelScope.launch {
            delay(300)
            dataStore.setGlassBlur(glassBlur)
            dataStore.setBgBlur(bgBlur)
        }
    }

    /** 面板模糊：拖动即全局生效（两个主题共用同一状态），落盘防抖 */
    fun applyGlassBlur(value: Float) {
        glassBlur = value
        scheduleBlurPersist()
    }

    /** 背景模糊：拖动即全局生效，落盘防抖 */
    fun applyBgBlur(value: Float) {
        bgBlur = value
        scheduleBlurPersist()
    }

    /** 供 CompositionLocal 用的材质样式 */
    val glassStyle: GlassStyle
        get() {
            // 低性能档位直接用实色，彻底免掉取景与模糊
            if (perfMode == PerfMode.LOW) return GlassStyle(GlassMode.SOLID, 0f, 1f)
            val scale = if (perfMode == PerfMode.BALANCED || lowRamDevice) 0.7f else 1f
            return when (glassMode) {
                GlassMode.FRIT -> GlassStyle(GlassMode.FRIT, effectiveGlassBlur * scale, 0.34f)
                GlassMode.MICA -> GlassStyle(GlassMode.MICA, effectiveGlassBlur * 0.35f * scale, 0.50f)
                GlassMode.SOLID -> GlassStyle(GlassMode.SOLID, 0f, 1f)
            }
        }
    var fontMode by mutableStateOf(AppFont.MONO)
        private set
    var fontPalette by mutableStateOf(FontPalette.INK)
        private set
    /** 操作结果提示（设置页顶部显示，几秒后自动消失） */
    var hintMessage by mutableStateOf<String?>(null)
        private set

    fun toggleSettingsPage() = switchPage(AppPageKey.SETTINGS)

    fun closeSettingsPage() {
        settingsPageOpen = false
    }

    /** 把相册选中的图片复制进私有目录并立即生效 */
    fun saveCustomBackground(uri: android.net.Uri) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                BackgroundStore.saveFromUri(getApplication(), uri)
            }
            if (ok) {
                hasCustomBg = true
                bgVersion++
                showHint("背景已更新")
            } else {
                showHint("背景保存失败，换一张图试试")
            }
        }
    }

    /** 清除自定义背景，回到内置默认背景 */
    fun clearCustomBackground() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { BackgroundStore.delete(getApplication()) }
            hasCustomBg = false
            bgVersion++
            showHint("已恢复默认背景")
        }
    }

    fun setFont(mode: AppFont) {
        fontMode = mode
        viewModelScope.launch { dataStore.setFontFamilyName(mode.name) }
    }

    fun applyFontPalette(palette: FontPalette) {
        fontPalette = palette
        viewModelScope.launch { dataStore.setFontColor(palette.argb) }
    }

    fun showHint(text: String) {
        hintMessage = text
        viewModelScope.launch {
            delay(3200)
            if (hintMessage == text) hintMessage = null
        }
    }

    // ---- 成绩导入 / 导出 ----

    /** 生成全量成绩 JSON（耗时短，主线程可调用） */
    suspend fun buildBackupJson(): String {
        val allSessions = sessionDao.getAll()
        val allSolves = solveDao.getAll()
        return ScoreBackup.buildJson(allSessions, allSolves)
    }

    private data class RestoreOutcome(val sessionsAdded: Int, val solvesAdded: Int, val solvesSkipped: Int)

    /**
     * 把解析好的备份合并进本地库（单事务，出错整体回滚）。
     * - 库里一条成绩都没有且最多只有一个列表（刚装好、只有默认空列表）→ 直接清空重建；
     * - 否则按「列表名」合并列表、按「列表名|时间戳|毫秒」去重合并成绩：同一份备份导入两次不会翻倍；
     * - 文件里有成绩但 sessions 为空（或成绩指向不存在的列表）→ 归入合成的「导入列表」，不再丢成绩。
     */
    private suspend fun restoreFrom(parsed: ScoreBackup.Parsed): RestoreOutcome {
        val db = AppDatabase.getInstance(getApplication())
        return db.withTransaction {
            val existingSessions = sessionDao.getAll()
            val totalSolves = solveDao.totalCount()
            val pristine = existingSessions.size <= 1 && totalSolves == 0
            if (pristine) {
                existingSessions.forEach { sessionDao.delete(it.id) }
            }

            val byName = if (pristine) mutableMapOf() else
                existingSessions.associateBy { it.name }.toMutableMap()
            val nameById = mutableMapOf<Long, String>()
            var nextOrder = (existingSessions.maxOfOrNull { it.sortOrder } ?: -1) + 1
            var addedSessions = 0

            parsed.sessions.forEachIndexed { idx, s ->
                val name = ScorePayload.sanitizeName(s.name, ScorePayload.MAX_SESSION_LEN).ifBlank { "导入列表" }
                nameById[s.id] = name
                if (name !in byName) {
                    val order = if (pristine) (if (s.sortOrder > 0) s.sortOrder else idx) else nextOrder++
                    val newId = sessionDao.insert(
                        SessionEntity(
                            name = name,
                            createdAt = if (s.createdAt > 0) s.createdAt else System.currentTimeMillis(),
                            sortOrder = order
                        )
                    )
                    byName[name] = SessionEntity(newId, name, s.createdAt, order)
                    addedSessions++
                }
            }

            // 现有成绩的去重指纹（列表名|时间戳|毫秒），与云端同步同一套口径
            val existingKeys = mutableSetOf<String>()
            if (!pristine) {
                val sidToName = existingSessions.associate { it.id to it.name }
                solveDao.getAll().forEach { r ->
                    sidToName[r.sessionId]?.let { existingKeys += "$it|${r.timestamp}|${r.timeMs}" }
                }
            }

            var addedSolves = 0
            var skipped = 0
            parsed.solves.forEach { r ->
                if (r.timeMs <= 0) {
                    skipped++
                    return@forEach
                }
                val name = nameById[r.sessionId] ?: "导入列表"
                val target = byName[name] ?: run {
                    val newId = sessionDao.insert(
                        SessionEntity(name = name, createdAt = System.currentTimeMillis(), sortOrder = nextOrder++)
                    )
                    SessionEntity(newId, name, System.currentTimeMillis(), 0).also { byName[name] = it }
                }
                val ts = if (r.timestamp > 0) r.timestamp else System.currentTimeMillis()
                val key = "$name|$ts|${r.timeMs}"
                if (key in existingKeys) {
                    skipped++
                    return@forEach
                }
                solveDao.insert(
                    SolveRecord(
                        sessionId = target.id,
                        timeMs = r.timeMs,
                        timestamp = ts,
                        penalty = r.penalty,
                        scramble = r.scramble
                    )
                )
                existingKeys += key
                addedSolves++
            }
            RestoreOutcome(addedSessions, addedSolves, skipped)
        }
    }

    /** 导入 JSON：按列表名 / 成绩指纹合并去重，重复导入不会翻倍 */
    fun importFromJson(json: String) {
        viewModelScope.launch {
            val parsed = withContext(Dispatchers.IO) { ScoreBackup.parse(json) }
            if (parsed == null) {
                showHint("导入失败：文件格式不对")
                return@launch
            }
            try {
                val out = restoreFrom(parsed)
                sessions = sessionDao.getAll()
                val target = sessions.firstOrNull { it.id == currentSessionId } ?: sessions.firstOrNull()
                currentSessionId = target?.id
                currentSessionId?.let { dataStore.setCurrentSession(it) }
                reloadSolves()
                currentSessionId?.let { recomputeBestRecords(it, solves) }
                scheduleBackup()
                showHint(
                    if (out.solvesSkipped > 0) "导入完成：新增 ${out.solvesAdded} 条，跳过重复 ${out.solvesSkipped} 条"
                    else "导入完成：${out.sessionsAdded} 个新列表 / ${out.solvesAdded} 条成绩"
                )
            } catch (_: Throwable) {
                showHint("导入失败：写入数据库出错，已回滚")
            }
        }
    }

    private var backupJob: Job? = null
    private var backupFailedWarned = false

    /** 「没填访问令牌」只提示一次，不要每次停表都刷 */
    private var tokenMissingWarned = false

    /**
     * 自动备份统一入口：任何会改动成绩 / 列表的操作都调它。
     * 450ms 防抖合并连续操作；构建 JSON 与写文件放到 IO 线程；写入失败提示一次。
     * 以前只有 stopTimer 调 autoBackup，删除 / 重命名 / 导入后不备份，
     * 新设备恢复时会把已经删掉的成绩「复活」。
     */
    fun scheduleBackup() {
        backupJob?.cancel()
        backupJob = viewModelScope.launch {
            delay(450)
            try {
                val json = withContext(Dispatchers.IO) { buildBackupJson() }
                val ok = withContext(Dispatchers.IO) { ScoreBackup.autoBackup(getApplication(), json) }
                if (ok) {
                    backupFailedWarned = false
                } else if (!backupFailedWarned) {
                    backupFailedWarned = true
                    showHint("自动备份失败：请检查存储空间或存储权限")
                }
            } catch (_: Throwable) {
            }
        }
    }

    /** 兼容旧调用名 */
    fun autoBackup() = scheduleBackup()

    // =====================================================================
    // 应用内更新：查 GitHub Release → 下载 APK → 校验 → 拉起系统安装器
    // =====================================================================

    /** 当前版本名，关于页展示用 */
    var versionName by mutableStateOf("")
        private set

    /** 更新界面状态，见 [UpdateState] */
    var updateState by mutableStateOf<UpdateState>(UpdateState.Idle)
        private set

    /** 更新弹窗是否显示（手动检查的「已是最新」也走这里，给用户一个明确反馈） */
    var updateDialogOpen by mutableStateOf(false)
        private set

    /** 上次自动检查的时间，24 小时内不重复查（手动点不受限） */
    private var lastUpdateCheckAt = 0L

    /** 用户跳过过的版本号，比它更高才再提示 */
    private var skippedUpdateCode = 0L

    private var updateJob: Job? = null

    /** 下载进度回调可能来自 IO 线程，统一切回主线程写 Compose 状态 */
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())

    private companion object {
        const val AUTO_UPDATE_INTERVAL_MS = 24 * 60 * 60 * 1000L

        /** 打乱历史最多留多少条，够翻就行，别无限占内存 */
        const val MAX_SCRAMBLE_HISTORY = 60
    }

    /**
     * 检查更新。
     *
     * @param manual true = 用户点了「检查更新」：即使已是最新 / 刚查过 / 跳过了这个版本也要给出明确反馈；
     *               false = 启动时自动查：受 24 小时限频、被跳过的版本、以及「已经弹着更新窗」约束，尽量不打扰。
     */
    fun checkForUpdate(manual: Boolean = false) {
        if (updateJob?.isActive == true) return
        if (!manual) {
            if (updateDialogOpen) return
            if (onboardingVisible || changelogOpen) return
            if (System.currentTimeMillis() - lastUpdateCheckAt < AUTO_UPDATE_INTERVAL_MS) return
        }
        updateJob = viewModelScope.launch {
            if (manual) {
                updateState = UpdateState.Checking
                updateDialogOpen = true
            }
            val list = withContext(Dispatchers.IO) {
                runCatching {
                    com.ctimer2.network.UpdateClient.api.releases(
                        com.ctimer2.util.AppUpdate.OWNER,
                        com.ctimer2.util.AppUpdate.REPO
                    )
                }.getOrNull()
            }
            val now = System.currentTimeMillis()
            lastUpdateCheckAt = now
            dataStore.setLastUpdateCheckAt(now)

            if (list == null) {
                updateState = if (manual) {
                    UpdateState.Failed(null, "检查更新失败：无法连接 GitHub，请检查网络后重试")
                } else {
                    UpdateState.Idle
                }
                return@launch
            }

            val candidate = com.ctimer2.util.AppUpdate.pick(list, currentVersionCode)
            when {
                candidate == null ->
                    updateState = if (manual) UpdateState.UpToDate else UpdateState.Idle

                candidate.versionCode.toLong() <= skippedUpdateCode && !manual ->
                    updateState = UpdateState.Idle

                else -> {
                    updateState = UpdateState.Available(candidate)
                    updateDialogOpen = true
                }
            }
        }
    }

    /** 关掉更新弹窗（下载中不允许关，避免下了一半状态丢） */
    fun dismissUpdateDialog() {
        if (updateState is UpdateState.Downloading) return
        updateDialogOpen = false
        if (updateState !is UpdateState.Ready) updateState = UpdateState.Idle
    }

    /** 「跳过这个版本」：记下来，等有更高的版本再说 */
    fun skipThisUpdate() {
        val info = (updateState as? UpdateState.Available)?.info ?: return
        updateDialogOpen = false
        updateState = UpdateState.Idle
        skippedUpdateCode = info.versionCode.toLong()
        viewModelScope.launch {
            dataStore.setSkippedUpdateCode(skippedUpdateCode)
        }
        showHint("已跳过 v${info.versionName}，有更新版本时再提示")
    }

    /** 开始下载：进度实时回写，下载完立刻做摘要 + 签名 + 版本校验 */
    fun downloadUpdate() {
        val info = when (val s = updateState) {
            is UpdateState.Available -> s.info
            is UpdateState.Failed -> s.info
            is UpdateState.Ready -> return
            else -> null
        } ?: return
        if (updateJob?.isActive == true) return

        updateDialogOpen = true
        updateJob = viewModelScope.launch {
            updateState = UpdateState.Downloading(info, 0f)
            val app = getApplication<Application>()
            val file = try {
                withContext(Dispatchers.IO) {
                    com.ctimer2.util.ApkInstaller.download(app, info) { p ->
                        mainHandler.post {
                            val cur = updateState
                            if (cur is UpdateState.Downloading && cur.info.versionCode == info.versionCode) {
                                updateState = UpdateState.Downloading(info, p)
                            }
                        }
                    }
                }
            } catch (t: Throwable) {
                updateState = UpdateState.Failed(info, com.ctimer2.network.NetworkErrors.message(t))
                return@launch
            }

            // 校验在 IO 线程做（要读整包算 sha256、解包读签名）
            val verified = withContext(Dispatchers.IO) {
                runCatching { com.ctimer2.util.ApkInstaller.verify(app, file, info) }
            }
            verified.fold(
                onSuccess = { updateState = UpdateState.Ready(info, file) },
                onFailure = { updateState = UpdateState.Failed(info, it.message ?: "校验失败") }
            )
        }
    }

    /** 拉起系统安装器；没有「安装未知应用」权限时先引导去授权 */
    fun installUpdate() {
        val ready = updateState as? UpdateState.Ready ?: return
        val app = getApplication<Application>()
        if (!com.ctimer2.util.ApkInstaller.canInstall(app)) {
            val opened = com.ctimer2.util.ApkInstaller.openInstallPermissionSettings(app)
            showHint(
                if (opened) "请先允许 CTimer2 安装应用，然后回来点「安装」"
                else "无法打开授权页，请到系统设置里允许 CTimer2 安装应用"
            )
            return
        }
        if (com.ctimer2.util.ApkInstaller.install(app, ready.file)) {
            updateDialogOpen = false
            updateState = UpdateState.Idle
        } else {
            updateState = UpdateState.Failed(ready.info, "拉起安装器失败，请重试")
        }
    }

    /** 取消下载 */
    fun cancelUpdateDownload() {
        updateJob?.cancel()
        updateJob = null
        updateState = UpdateState.Idle
    }

    // =====================================================================
    // 云端访问令牌：公开分发的 APK 不内置任何凭证，由用户填一次
    // =====================================================================

    var hasGithubToken by mutableStateOf(false)
        private set

    /** 构建时是否编进了 Token（自用构建 -PwithToken=true 才有） */
    val hasBuiltInToken: Boolean get() = com.ctimer2.network.TokenStore.hasBuiltIn

    /**
     * 保存用户填的 GitHub Token。
     * 只做粗格式校验（github_pat_ / ghp_ 前缀），真正的有效性在下次请求时由 401 反馈。
     */
    fun saveGithubToken(raw: String) {
        val token = raw.trim()
        if (!com.ctimer2.network.TokenStore.looksValid(token)) {
            showHint("Token 格式不对：应以 github_pat_ 或 ghp_ 开头")
            return
        }
        com.ctimer2.network.TokenStore.update(token)
        hasGithubToken = true
        tokenMissingWarned = false
        viewModelScope.launch {
            dataStore.setGithubToken(token)
            showHint("已保存访问令牌")
            // 令牌变了意味着账号上下文变了：清掉同步水位，重新拉一次
            dataStore.clearSyncWatermark()
            if (userName != null) syncFromCloud(silent = false, force = true)
        }
    }

    fun clearGithubToken() {
        com.ctimer2.network.TokenStore.update(null)
        hasGithubToken = false
        viewModelScope.launch {
            dataStore.setGithubToken(null)
            showHint("已清除访问令牌，云端功能暂停")
        }
    }

    init {
        viewModelScope.launch {
            // 首次启动（库里没有任何列表）：先看下载目录有没有历史备份（文件读取与解析放 IO 线程）
            if (sessionDao.count() == 0) {
                val parsed = withContext(Dispatchers.IO) {
                    ScoreBackup.readAutoBackup(getApplication())?.let { ScoreBackup.parse(it) }
                }
                if (parsed != null) {
                    try {
                        restoreFrom(parsed)
                    } catch (_: Throwable) {
                    }
                }
            }

            ensureDefaultSession()
            sessions = sessionDao.getAll()
            // 恢复上次选中的列表
            val saved = dataStore.currentSessionId.first()
            val target = sessions.firstOrNull { it.id == saved } ?: sessions.firstOrNull()
            currentSessionId = target?.id
            currentSessionId?.let { dataStore.setCurrentSession(it) }
            reloadSolves()

            // 恢复卡片拖拽位置
            logoOffset = dataStore.cardOffset("logo").first()
            listOffset = dataStore.cardOffset("list").first()

            // 恢复外观设置
            hasCustomBg = withContext(Dispatchers.IO) {
                BackgroundStore.hasCustom(getApplication())
            }
            val savedFont = dataStore.fontFamilyName().first()
            fontMode = AppFont.entries.firstOrNull { it.name == savedFont } ?: AppFont.MONO
            val savedColor = dataStore.fontColor().first()
            fontPalette = FontPalette.entries.firstOrNull { it.argb == savedColor } ?: FontPalette.INK

            // 恢复材质设置
            val gm = dataStore.glassMode().first()
            glassMode = GlassMode.entries.firstOrNull { it.name == gm } ?: GlassMode.SOLID
            glassBlur = dataStore.glassBlur().first() ?: 18f
            val pm = dataStore.perfMode().first()
            perfMode = PerfMode.entries.firstOrNull { it.name == pm } ?: PerfMode.BALANCED
            // 打乱口诀默认开（从没设置过 = true）
            scrambleHintOn = dataStore.scrambleHint().first() ?: true
            bgBlur = dataStore.bgBlur().first() ?: 0f

            // 界面风格 / 侧栏自定义
            val us = dataStore.uiStyle().first()
            uiStyle = UiStyle.entries.firstOrNull { it.name == us } ?: UiStyle.GLASS
            sidebarEntries = SidebarConfig.decode(dataStore.sidebarConfig().first())

            // 计时相关设置
            showMillis = dataStore.showMillis().first() ?: false
            TimeFormat.showMillis = showMillis
            autoNextScramble = dataStore.autoNextScramble().first() ?: true
            hideRunningTime = dataStore.hideRunningTime().first() ?: false
            keepScreenOn = dataStore.keepScreenOn().first() ?: true
            soundCue = dataStore.soundCue().first() ?: false
            vibrateCue = dataStore.vibrateCue().first() ?: false
            holdDelayMs = (dataStore.holdDelayMs().first() ?: 400L).coerceIn(100L, 1500L)
            nativeDark = dataStore.nativeDark().first() ?: false
            inspectionOn = dataStore.inspectionOn().first() ?: false

            // 低端机自动降级：自动把「华丽」降成「中等」，模糊半径由 effective* 属性兜底限制
            lowRamDevice = runCatching {
                val am = getApplication<Application>()
                    .getSystemService(android.content.Context.ACTIVITY_SERVICE) as android.app.ActivityManager
                am.isLowRamDevice
            }.getOrDefault(false)
            if (lowRamDevice && perfMode == PerfMode.LUXE) perfMode = PerfMode.BALANCED

            // 恢复用户名（登录态）
            userName = dataStore.userName().first()?.takeIf { it.isNotBlank() }

            // 云端凭证：优先用用户自己填的，其次才是编译进包的（公开构建为空）
            com.ctimer2.network.TokenStore.update(dataStore.githubToken().first())
            hasGithubToken = com.ctimer2.network.TokenStore.isConfigured
            versionName = com.ctimer2.util.ApkInstaller.currentVersionName(app)

            // 更新检查的水位：24 小时限频 + 用户跳过的版本
            lastUpdateCheckAt = dataStore.lastUpdateCheckAt().first() ?: 0L
            skippedUpdateCode = dataStore.skippedUpdateCode().first() ?: 0L

            // ---- 首次引导 / 更新日志 ----
            val app = getApplication<Application>()
            currentVersionCode = runCatching {
                val info = app.packageManager.getPackageInfo(app.packageName, 0)
                if (android.os.Build.VERSION.SDK_INT >= 28) info.longVersionCode.toInt()
                else @Suppress("DEPRECATION") info.versionCode
            }.getOrDefault(0)

            val onboarded = dataStore.onboarded().first()
            val seenVersion = dataStore.seenVersionCode().first()
            val muted = dataStore.changelogMuted().first()

            when {
                // 第一次用：还没有用户名也还没引导过 → 弹引导
                !onboarded && userName == null -> onboardingVisible = true
                // 老用户升级上来（有用户名但没标记过引导）→ 静默补标记，不打扰
                !onboarded && userName != null -> dataStore.setOnboarded(true)
                // 版本变过（且没被「下次不再提醒」关掉）→ 弹一次本版本更新内容
                !muted && seenVersion != 0L && seenVersion != currentVersionCode.toLong() -> {
                    val entry = com.ctimer2.util.Changelog.forVersion(currentVersionCode)
                    if (entry != null) {
                        changelogEntry = entry
                        changelogOpen = true
                    } else {
                        dataStore.setSeenVersionCode(currentVersionCode.toLong())
                    }
                }
            }

            // 每次启动都从云端拉一次，补齐本机没有的成绩
            syncFromCloud(silent = true)

            // 启动后静默查一次更新：延后几秒避开首帧，引导 / 更新日志弹窗期间自动让位；
            // 24 小时内只查一次，被跳过的版本不弹。
            launch {
                delay(2500)
                checkForUpdate(manual = false)
            }
        }
    }

    /** 保存卡片拖拽位置（拖动结束时调用） */
    fun saveCardOffset(card: String, x: Float, y: Float) {
        if (card == "logo") logoOffset = x to y else listOffset = x to y
        viewModelScope.launch { dataStore.setCardOffset(card, x, y) }
    }

    /** 卡片位置复位 */
    fun resetCardOffsets() {
        viewModelScope.launch {
            dataStore.setCardOffset("logo", 0f, 0f)
            dataStore.setCardOffset("list", 0f, 0f)
            logoOffset = 0f to 0f
            listOffset = 0f to 0f
        }
    }

    private suspend fun ensureDefaultSession() {
        if (sessionDao.count() == 0) {
            sessionDao.insert(
                SessionEntity(
                    name = "默认列表",
                    createdAt = System.currentTimeMillis(),
                    sortOrder = 0
                )
            )
        }
    }

    private suspend fun reloadSolves() {
        solveCounts = solveDao.countsBySession().associate { it.sessionId to it.count }
        val sid = currentSessionId ?: return
        solves = solveDao.getBySession(sid)
    }

    /**
     * 删除成绩 / 导入 / 云端补入后，按当前列表的真实成绩重算 DataStore 里的最佳纪录。
     * 以前 best_solve / best_ao5 只增不减：删掉最快那条后纪录还在，下次打破它也不算「新纪录」。
     */
    private suspend fun recomputeBestRecords(sid: Long, list: List<SolveRecord>) {
        val eff = list.map { Penalty.effectiveMs(it.timeMs, it.penalty) }
        val bestSolve = eff.filterNotNull().minOrNull()
        if (bestSolve == null) {
            dataStore.clearBest(sid)
            return
        }
        var bestAo5: Double? = null
        if (list.size >= 5) {
            for (i in 0..list.size - 5) {
                val r = Stats.aoWca(eff.subList(i, i + 5), 5)
                if (!r.enough || r.dnf || r.seconds == null) continue
                val v = r.seconds
                if (bestAo5 == null || v < bestAo5) bestAo5 = v
            }
        }
        dataStore.setBestSolve(sid, bestSolve)
        if (bestAo5 != null) dataStore.setBestAo5(sid, bestAo5) else dataStore.clearBestAo5(sid)
    }

    // ---- 抽屉控制 ----

    fun openDrawer() {
        if (timerState == TimerState.RUNNING) return
        drawerOpen = true
    }

    fun closeDrawer() {
        drawerOpen = false
    }

    // ---- 统一输入：触摸 / 鼠标 / 空格 全部走这两个入口 ----

    /** 当前是否停在计时主界面：任何功能页 / 抽屉 / 轮盘 / 引导 / 更新日志打开时都不响应开表停表 */
    val isTimerPageActive: Boolean
        get() = !onboardingVisible && !changelogOpen && !drawerOpen && !summaryPageOpen &&
            !settingsPageOpen && !leaderboardPageOpen && !userPageOpen && !actionMenuOpen &&
            !updateDialogOpen

    /** 按下（触摸 down、鼠标左键 down、空格 ACTION_DOWN） */
    fun onPressStart() {
        if (!isTimerPageActive) return
        if (timerState == TimerState.RUNNING) {
            stopTimer()
            return
        }
        timerState = TimerState.HOLDING
        holdJob?.cancel()
        holdJob = viewModelScope.launch {
            delay(holdDelayMs)
            if (timerState == TimerState.HOLDING) timerState = TimerState.READY
        }
    }

    /** 松开（触摸 up、鼠标 up、空格 ACTION_UP） */
    fun onPressEnd() {
        if (!isTimerPageActive) {
            // 按住期间被切走了页面 / 弹出浮层：作废这次按压，不要松手时突然开表
            onCancel()
            return
        }
        holdJob?.cancel()
        holdJob = null
        when (timerState) {
            TimerState.RUNNING -> stopTimer()
            TimerState.READY -> {
                // 开启 WCA 观察时：第一次「变绿松手」进入 15 秒观察，第二次「变绿松手」才真正开表
                if (inspectionOn && inspectionStartNanos == null) beginInspection()
                else startTimer()
            }
            TimerState.HOLDING -> timerState = TimerState.IDLE
            else -> {}
        }
    }

    /** 手势被系统打断 */
    fun onCancel() {
        holdJob?.cancel()
        holdJob = null
        if (timerState == TimerState.HOLDING || timerState == TimerState.READY) {
            timerState = TimerState.IDLE
        }
    }

    private fun startTimer() {
        // 若正在观察，按观察用时锁定本次罚时：>15 秒 +2，>17 秒 DNF
        if (inspectionStartNanos != null) {
            val elapsed = inspectionElapsedMs()
            pendingPenalty = when {
                elapsed > 17000L -> Penalty.DNF
                elapsed > 15000L -> Penalty.PLUS2
                else -> Penalty.NONE
            }
        } else if (pendingPenalty != Penalty.NONE) {
            pendingPenalty = Penalty.NONE
        }
        inspectionJob?.cancel()
        inspectionJob = null
        inspectionStartNanos = null

        startNanos = SystemClock.elapsedRealtimeNanos()
        lastFinishedMs = null
        lastFinishedPenalty = Penalty.NONE
        flashColor = null
        timerState = TimerState.RUNNING
        // RUNNING 时自动关闭抽屉
        drawerOpen = false
        actionMenuOpen = false
        browseIndex = null
    }

    fun stopTimer() {
        if (timerState != TimerState.RUNNING) return
        val endNanos = SystemClock.elapsedRealtimeNanos()
        val ms = (endNanos - startNanos) / 1_000_000
        val penaltyNow = pendingPenalty
        val effective = Penalty.effectiveMs(ms, penaltyNow)
        val usedScramble = scramble
        pendingPenalty = Penalty.NONE
        lastFinishedPenalty = penaltyNow
        timerState = TimerState.IDLE
        // +2 时大字直接显示加上 2 秒后的成绩；DNF 由界面按 lastFinishedPenalty 显示 "DNF"
        lastFinishedMs = effective ?: ms
        // 本次复原结束：默认换一条新打乱；关掉「自动换新打乱」时保留当前公式方便重做
        if (autoNextScramble) refreshScramble()
        playStopCues()

        // 统一口径：变色与成就判定都跟「历史最佳」比，且按有效成绩（+2 已加、DNF 不算）
        val bestBefore = solves.mapNotNull { Penalty.effectiveMs(it.timeMs, it.penalty) }.minOrNull()
        val isFirstSolve = solves.isEmpty()
        flashColor = when {
            penaltyNow == Penalty.DNF -> DragonCatBlue.ResultWorse
            effective == null -> DragonCatBlue.ResultWorse
            bestBefore == null -> DragonCatBlue.ResultFirst
            effective < bestBefore -> DragonCatBlue.ResultBetter
            effective > bestBefore -> DragonCatBlue.ResultWorse
            else -> DragonCatBlue.ResultFirst
        }

        viewModelScope.launch {
            val sid = currentSessionId ?: return@launch
            val now = System.currentTimeMillis()
            solveDao.insert(
                SolveRecord(
                    sessionId = sid,
                    timeMs = ms,
                    timestamp = now,
                    penalty = penaltyNow,
                    scramble = usedScramble.takeIf { it.isNotBlank() }
                )
            )
            reloadSolves()
            scheduleBackup()

            // 本地每记录一条成绩，立即推到云端，并把进度显示在顶部提示条上
            // DNF 不上传云端；+2 按加上罚时后的有效成绩上传
            val sessionName = sessions.firstOrNull { it.id == sid }?.name ?: "默认列表"
            val uploadMs = effective
            if (uploadMs != null) {
                val pretty = Stats.format(ms)
                launch(Dispatchers.IO) {
                    // 没填令牌就别发请求了：本地照常记录，只提示一次去哪填
                    if (!com.ctimer2.network.TokenStore.isConfigured) {
                        withContext(Dispatchers.Main) {
                            if (!tokenMissingWarned) {
                                tokenMissingWarned = true
                                cloudUploadHint = "未填写云端访问令牌，成绩只保存在本地"
                                delay(4000)
                                cloudUploadHint = null
                            }
                        }
                        return@launch
                    }
                    withContext(Dispatchers.Main) {
                        cloudUploadHint = "成绩 $pretty 正在上传至 GitHub 仓库…"
                    }
                    val err = GitHubRepository.uploadScoreWithRetry(sessionName, uploadMs, now, userName)
                    withContext(Dispatchers.Main) {
                        cloudUploadHint = if (err == null) {
                            "成绩 $pretty 已上传至 GitHub 仓库"
                        } else {
                            "成绩 $pretty 上传失败：$err"
                        }
                        delay(if (err == null) 2000 else 4500)
                        cloudUploadHint = null
                    }
                }
            }

            if (penaltyNow == Penalty.DNF || effective == null) return@launch
            var title: String? = null
            var label: String? = null

            if (isFirstSolve) {
                title = "首个成绩"
                label = "本列表第一条记录"
                dataStore.setBestSolve(sid, effective)
            } else if (bestBefore != null && effective < bestBefore) {
                title = "列表最快"
                label = "比之前最好快 ${Stats.format(bestBefore - effective)}"
                dataStore.setBestSolve(sid, effective)
            }

            // ao5 最佳需与历史比对，读持久化值（按 WCA 规则，含 +2 / DNF）
            val oldBestAo5 = dataStore.bestAo5(sid).first()
            val newTimes = listOf<Long?>(effective) + solves.map { Penalty.effectiveMs(it.timeMs, it.penalty) }
            val newAo5 = Stats.aoWca(newTimes, 5).let { if (it.enough && !it.dnf) it.seconds else null }
            if (newAo5 != null) {
                if (oldBestAo5 == null || newAo5 < oldBestAo5) {
                    dataStore.setBestAo5(sid, newAo5)
                    if (title == null) {
                        title = "ao5 最快"
                        label = "本列表 ao5 新纪录 ${String.format(Locale.US, "%.2f", newAo5)}s"
                    }
                }
            }

            if (title != null) showAchievement(title, label ?: "")
        }

        viewModelScope.launch {
            delay(1500)
            flashColor = null
        }
    }

    // ---- 列表管理 ----

    fun selectSession(id: Long) {
        viewModeState = ListViewMode.BY_TIME
        browseIndex = null
        if (id == currentSessionId) {
            closeDrawer()
            return
        }
        viewModelScope.launch {
            currentSessionId = id
            achievement = null
            achievementLabel = null
            dataStore.setCurrentSession(id)
            reloadSolves()
            closeDrawer()
        }
    }

    fun createSession(name: String) {
        val trimmed = ScorePayload.sanitizeName(name, ScorePayload.MAX_SESSION_LEN)
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val order = sessions.size
            val newId = sessionDao.insert(
                SessionEntity(
                    name = trimmed,
                    createdAt = System.currentTimeMillis(),
                    sortOrder = order
                )
            )
            sessions = sessionDao.getAll()
            currentSessionId = newId
            dataStore.setCurrentSession(newId)
            reloadSolves()
            scheduleBackup()
        }
    }

    fun renameSession(id: Long, name: String) {
        val trimmed = ScorePayload.sanitizeName(name, ScorePayload.MAX_SESSION_LEN)
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            sessionDao.rename(id, trimmed)
            sessions = sessionDao.getAll()
            scheduleBackup()
        }
    }

    /** 删除列表；至少保留一个。返回是否成功。 */
    fun deleteSession(id: Long) {
        viewModelScope.launch {
            if (sessionDao.count() <= 1) return@launch
            sessionDao.delete(id) // 外键级联删除成绩
            dataStore.clearBest(id) // 清掉这个列表在 DataStore 里的最佳纪录，避免无主 key 残留
            sessions = sessionDao.getAll()
            if (currentSessionId == id) {
                val fallback = sessions.firstOrNull()
                currentSessionId = fallback?.id
                fallback?.let { dataStore.setCurrentSession(it.id) }
            }
            reloadSolves()
            scheduleBackup()
        }
    }

    // ---- 视图切换 ----

    fun setViewMode(mode: ListViewMode) {
        viewModeState = mode
        browseIndex = null
        closeDrawer()
    }

    // ---- 成绩浏览 / 删除 ----

    /** 进入浏览态，指向当前 solves 下标 */
    fun beginBrowse(index: Int = 0) {
        if (solves.isEmpty()) return
        browseIndex = index.coerceIn(0, solves.size - 1)
    }

    fun exitBrowse() {
        browseIndex = null
    }

    /** 上一条（更早的成绩） */
    fun browsePrev() {
        val cur = browseIndex ?: return
        if (cur < solves.size - 1) browseIndex = cur + 1
    }

    /** 下一条（更新的成绩） */
    fun browseNext() {
        val cur = browseIndex ?: return
        if (cur > 0) browseIndex = cur - 1
    }

    /** 当前浏览的成绩（未浏览时为最新一条） */
    fun browsedSolve(): SolveRecord? {
        val idx = browseIndex ?: return solves.firstOrNull()
        return solves.getOrNull(idx)
    }

    /** 删除当前成绩：浏览态删浏览那条，否则删最新一条 */
    fun deleteCurrentSolve() {
        val target = browsedSolve() ?: return
        val wasBrowsing = browseIndex != null
        viewModelScope.launch {
            solveDao.deleteById(target.id)
            reloadSolves()
            currentSessionId?.let { recomputeBestRecords(it, solves) }
            scheduleBackup()
            // 删除后调整浏览位置，避免越界
            if (wasBrowsing) {
                browseIndex = when {
                    solves.isEmpty() -> null
                    (browseIndex ?: 0) >= solves.size -> solves.size - 1
                    else -> browseIndex
                }
            }
            lastFinishedPenalty = solves.firstOrNull()?.penalty ?: Penalty.NONE
            lastFinishedMs = solves.firstOrNull()?.let { Penalty.effectiveMs(it.timeMs, it.penalty) }
            flashColor = null
            if (solves.isEmpty()) actionMenuOpen = false
        }
    }

    /** 按 id 删除某条成绩（成绩行操作弹窗用） */
    fun deleteSolveById(id: Long) {
        viewModelScope.launch {
            solveDao.deleteById(id)
            reloadSolves()
            currentSessionId?.let { recomputeBestRecords(it, solves) }
            scheduleBackup()
            lastFinishedPenalty = solves.firstOrNull()?.penalty ?: Penalty.NONE
            lastFinishedMs = solves.firstOrNull()?.let { Penalty.effectiveMs(it.timeMs, it.penalty) }
            flashColor = null
        }
    }

    // ---- 派生数据 ----

    fun currentElapsedMs(): Long =
        if (timerState == TimerState.RUNNING)
            (SystemClock.elapsedRealtimeNanos() - startNanos) / 1_000_000
        else lastFinishedMs ?: 0L

    /** 当前列表各条成绩的有效毫秒（+2 已加 2 秒；DNF 为 null） */
    val effectiveTimes: List<Long?>
        get() = solves.map { Penalty.effectiveMs(it.timeMs, it.penalty) }

    val ao5: Double? get() = Stats.aoWca(effectiveTimes, 5).let { if (it.enough && !it.dnf) it.seconds else null }
    val avg: Double? get() = Stats.avgValid(effectiveTimes)
    val lastMs: Long? get() = solves.firstOrNull()?.let { Penalty.effectiveMs(it.timeMs, it.penalty) }

    fun solveCount(sessionId: Long): Int = solveCounts[sessionId] ?: 0

    /**
     * 按当前视图模式生成成绩行。
     * BY_TIME  ：全部按时间倒序（最新的在最上面，第一次在最下面），序号从 1 开始
     * BY_SCORE ：全部按成绩快→慢排列
     * 差值均以「显示顺序上的上一条」为基准，负=更快。
     */
    fun resultRows(): List<ResultRow> {
        val eff = effectiveTimes
        return when (viewModeState) {
            ListViewMode.BY_TIME -> {
                // solves 本身即 timestamp DESC：最新在上、第一次在底
                solves.mapIndexed { i, r ->
                    val cur = eff.getOrNull(i)
                    val prev = eff.getOrNull(i + 1) // 更早一条
                    ResultRow(
                        id = r.id,
                        index = solves.size - i,
                        timeMs = cur ?: r.timeMs,
                        penalty = r.penalty,
                        color = when {
                            cur == null -> DragonCatBlue.ResultWorse
                            prev == null -> DragonCatBlue.ResultFirst
                            else -> colorAgainst(cur, prev)
                        },
                        deltaMs = if (cur != null && prev != null) cur - prev else null
                    )
                }
            }

            ListViewMode.BY_SCORE -> {
                // 按有效成绩快→慢；DNF 永远排最后
                val order = solves.indices.sortedWith(
                    compareBy<Int> { eff[it] ?: Long.MAX_VALUE }.thenBy { it }
                )
                order.mapIndexed { i, idx ->
                    val r = solves[idx]
                    val cur = eff.getOrNull(idx)
                    val prev = order.getOrNull(i - 1)?.let { eff.getOrNull(it) } // 更快一条
                    ResultRow(
                        id = r.id,
                        index = i + 1,
                        timeMs = cur ?: r.timeMs,
                        penalty = r.penalty,
                        color = when {
                            cur == null -> DragonCatBlue.ResultWorse
                            prev == null -> DragonCatBlue.ResultFirst
                            else -> colorAgainst(cur, prev)
                        },
                        deltaMs = if (cur != null && prev != null) cur - prev else null
                    )
                }
            }
        }
    }

    private fun colorAgainst(current: Long, baseline: Long?): Color = when {
        baseline == null -> DragonCatBlue.ResultFirst
        current < baseline -> DragonCatBlue.ResultBetter
        current > baseline -> DragonCatBlue.ResultWorse
        else -> DragonCatBlue.ResultFirst
    }

    /** 改某条成绩的罚时（0 正常 / 1 +2 / 2 DNF） */
    fun setSolvePenalty(solveId: Long, penalty: Int) {
        val p = penalty.coerceIn(0, 2)
        viewModelScope.launch {
            solveDao.updatePenalty(solveId, p)
            reloadSolves()
            currentSessionId?.let { recomputeBestRecords(it, solves) }
            lastFinishedPenalty = solves.firstOrNull()?.penalty ?: Penalty.NONE
            lastFinishedMs = solves.firstOrNull()?.let { Penalty.effectiveMs(it.timeMs, it.penalty) }
            flashColor = null
            scheduleBackup()
        }
    }

    /** 手动录入一条成绩（秒，如 "12.34"）；成功返回 true */
    fun addManualSolve(secondsText: String): Boolean {
        val text = secondsText.trim().replace(',', '.').replace('：', ':')
        if (text.isEmpty()) return false
        val sec: Double = if (text.contains(':')) {
            val parts = text.split(':')
            if (parts.size != 2) return false
            val m = parts[0].toDoubleOrNull() ?: return false
            val s = parts[1].toDoubleOrNull() ?: return false
            if (m < 0 || s < 0 || s >= 60) return false
            m * 60 + s
        } else {
            text.toDoubleOrNull() ?: return false
        }
        if (sec <= 0.0 || sec > 3600.0) return false
        val ms = (sec * 1000).toLong()
        viewModelScope.launch {
            val sid = currentSessionId ?: return@launch
            solveDao.insert(SolveRecord(sessionId = sid, timeMs = ms, timestamp = System.currentTimeMillis()))
            reloadSolves()
            scheduleBackup()
            showHint("已手动添加成绩 ${Stats.format(ms)}")
        }
        return true
    }

    // ---- 成绩总评 ----

    fun summary(): Summary = Stats.summary(effectiveTimes.filterNotNull())

    fun wcaStats(): Stats.WcaStats =
        Stats.wcaStats(effectiveTimes, solves.map { it.timestamp }, System.currentTimeMillis())
            .copy(plus2Count = solves.count { it.penalty == Penalty.PLUS2 })
}
