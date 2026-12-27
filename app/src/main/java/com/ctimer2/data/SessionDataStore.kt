package com.ctimer2.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore("ctimer2_settings")

class SessionDataStore(private val context: Context) {
    private val KEY_SESSION_ID = longPreferencesKey("current_session_id")

    val currentSessionId: Flow<Long?> = context.dataStore.data.map { prefs ->
        prefs[KEY_SESSION_ID]
    }

    suspend fun setCurrentSession(id: Long) {
        context.dataStore.edit { prefs ->
            prefs[KEY_SESSION_ID] = id
        }
    }

    // ---- 各列表历史最佳纪录 ----

    fun bestSolveKey(sessionId: Long) = longPreferencesKey("best_solve_$sessionId")
    fun bestAo5Key(sessionId: Long) = doublePreferencesKey("best_ao5_$sessionId")

    fun bestSolve(sessionId: Long): Flow<Long?> = context.dataStore.data.map { it[bestSolveKey(sessionId)] }
    fun bestAo5(sessionId: Long): Flow<Double?> = context.dataStore.data.map { it[bestAo5Key(sessionId)] }

    suspend fun setBestSolve(sessionId: Long, ms: Long) {
        context.dataStore.edit { it[bestSolveKey(sessionId)] = ms }
    }

    suspend fun setBestAo5(sessionId: Long, seconds: Double) {
        context.dataStore.edit { it[bestAo5Key(sessionId)] = seconds }
    }

    /** 删除列表 / 成绩被删后清掉对应最佳纪录，避免 DataStore 里残留无主 key 或过期纪录 */
    suspend fun clearBest(sessionId: Long) {
        context.dataStore.edit {
            it.remove(bestSolveKey(sessionId))
            it.remove(bestAo5Key(sessionId))
        }
    }

    suspend fun clearBestAo5(sessionId: Long) {
        context.dataStore.edit { it.remove(bestAo5Key(sessionId)) }
    }

    // ---- 卡片拖拽位置（dp 偏移） ----

    private fun cardXKey(card: String) = floatPreferencesKey("card_x_$card")
    private fun cardYKey(card: String) = floatPreferencesKey("card_y_$card")

    fun cardOffset(card: String): Flow<Pair<Float, Float>> = context.dataStore.data.map { prefs ->
        (prefs[cardXKey(card)] ?: 0f) to (prefs[cardYKey(card)] ?: 0f)
    }

    suspend fun setCardOffset(card: String, x: Float, y: Float) {
        context.dataStore.edit { prefs ->
            prefs[cardXKey(card)] = x
            prefs[cardYKey(card)] = y
        }
    }

    // ---- 外观设置：背景图 / 字体 / 字体颜色 ----

    private val KEY_BG_URI = stringPreferencesKey("bg_uri")
    private val KEY_FONT = stringPreferencesKey("font_family")
    private val KEY_FONT_COLOR = longPreferencesKey("font_color")

    fun backgroundUri(): Flow<String?> = context.dataStore.data.map { it[KEY_BG_URI] }
    fun fontFamilyName(): Flow<String?> = context.dataStore.data.map { it[KEY_FONT] }
    fun fontColor(): Flow<Long?> = context.dataStore.data.map { it[KEY_FONT_COLOR] }

    suspend fun setBackgroundUri(uri: String?) {
        context.dataStore.edit { prefs ->
            if (uri == null) prefs.remove(KEY_BG_URI) else prefs[KEY_BG_URI] = uri
        }
    }

    suspend fun setFontFamilyName(name: String) {
        context.dataStore.edit { it[KEY_FONT] = name }
    }

    suspend fun setFontColor(argb: Long) {
        context.dataStore.edit { it[KEY_FONT_COLOR] = argb }
    }

    // ---- 材质：玻璃模式 / 面板模糊 / 背景模糊 ----

    private val KEY_GLASS_MODE = stringPreferencesKey("glass_mode")
    private val KEY_GLASS_BLUR = floatPreferencesKey("glass_blur")
    private val KEY_BG_BLUR = floatPreferencesKey("bg_blur")
    private val KEY_USER_NAME = stringPreferencesKey("user_name")
    private val KEY_PERF_MODE = stringPreferencesKey("perf_mode")

    // ---- 云端同步水位：避免每次启动都重复拉取同一批成绩 ----
    private val KEY_LAST_SYNC_USER = stringPreferencesKey("last_sync_user")
    private val KEY_LAST_SYNC_AT = longPreferencesKey("last_sync_at")

    /** 云端用户名（只要用户名，不需要密码） */
    fun userName(): Flow<String?> = context.dataStore.data.map { it[KEY_USER_NAME] }

    suspend fun setUserName(name: String) {
        context.dataStore.edit { it[KEY_USER_NAME] = name }
    }

    suspend fun clearUserName() {
        context.dataStore.edit { it.remove(KEY_USER_NAME) }
    }

    fun glassMode(): Flow<String?> = context.dataStore.data.map { it[KEY_GLASS_MODE] }
    fun glassBlur(): Flow<Float?> = context.dataStore.data.map { it[KEY_GLASS_BLUR] }
    fun bgBlur(): Flow<Float?> = context.dataStore.data.map { it[KEY_BG_BLUR] }

    fun perfMode(): Flow<String?> = context.dataStore.data.map { it[KEY_PERF_MODE] }

    fun lastSyncUser(): Flow<String?> = context.dataStore.data.map { it[KEY_LAST_SYNC_USER] }

    fun lastSyncAt(): Flow<Long?> = context.dataStore.data.map { it[KEY_LAST_SYNC_AT] }

    suspend fun setSyncWatermark(user: String, at: Long) {
        context.dataStore.edit {
            it[KEY_LAST_SYNC_USER] = user
            it[KEY_LAST_SYNC_AT] = at
        }
    }

    suspend fun clearSyncWatermark() {
        context.dataStore.edit {
            it.remove(KEY_LAST_SYNC_USER)
            it.remove(KEY_LAST_SYNC_AT)
        }
    }

    // ---- 更新日志 / 应用内更新 ----
    private val KEY_UPDATED_CHECKED_AT = longPreferencesKey("update_checked_at")
    private val KEY_SKIPPED_UPDATE_CODE = longPreferencesKey("skipped_update_code")
    private val KEY_GITHUB_TOKEN = stringPreferencesKey("github_token")

    /** 上次检查更新的时间（毫秒），用于自动检查限频：一天最多一次，手动点不受限 */
    fun lastUpdateCheckAt(): Flow<Long?> = context.dataStore.data.map { it[KEY_UPDATED_CHECKED_AT] }

    suspend fun setLastUpdateCheckAt(at: Long) {
        context.dataStore.edit { it[KEY_UPDATED_CHECKED_AT] = at }
    }

    /** 用户点了「跳过这个版本」：这个 versionCode 不再提示，直到出现更高的版本 */
    fun skippedUpdateCode(): Flow<Long?> = context.dataStore.data.map { it[KEY_SKIPPED_UPDATE_CODE] }

    suspend fun setSkippedUpdateCode(code: Long) {
        context.dataStore.edit { it[KEY_SKIPPED_UPDATE_CODE] = code }
    }

    /**
     * 用户自填的 GitHub Token。
     * 公开分发的 APK 不带任何凭证，云端功能（上传 / 拉取 / 删除成绩）需要用户自己填一次。
     */
    fun githubToken(): Flow<String?> = context.dataStore.data.map { it[KEY_GITHUB_TOKEN] }

    suspend fun setGithubToken(token: String?) {
        context.dataStore.edit { prefs ->
            val t = token?.trim().orEmpty()
            if (t.isEmpty()) prefs.remove(KEY_GITHUB_TOKEN) else prefs[KEY_GITHUB_TOKEN] = t
        }
    }

    // ---- 新用户引导 / 更新日志 ----
    private val KEY_ONBOARDED = booleanPreferencesKey("onboarded")
    private val KEY_SEEN_VERSION_CODE = longPreferencesKey("seen_version_code")
    private val KEY_CHANGELOG_MUTED = booleanPreferencesKey("changelog_muted")

    /** 是否已经完成过引导（老用户升级上来时不会强弹引导） */
    fun onboarded(): Flow<Boolean> = context.dataStore.data.map { it[KEY_ONBOARDED] == true }

    suspend fun setOnboarded(value: Boolean = true) {
        context.dataStore.edit { it[KEY_ONBOARDED] = value }
    }

    /** 上次看过更新日志的 versionCode，0 表示从没记录过（首次安装） */
    fun seenVersionCode(): Flow<Long> = context.dataStore.data.map { it[KEY_SEEN_VERSION_CODE] ?: 0L }

    suspend fun setSeenVersionCode(code: Long) {
        context.dataStore.edit { it[KEY_SEEN_VERSION_CODE] = code }
    }

    /** 勾了「下次不再提醒」后，永久不再弹更新日志 */
    fun changelogMuted(): Flow<Boolean> = context.dataStore.data.map { it[KEY_CHANGELOG_MUTED] == true }

    suspend fun setChangelogMuted(value: Boolean) {
        context.dataStore.edit { it[KEY_CHANGELOG_MUTED] = value }
    }

    // ---- 打乱公式：是否显示中文口诀（"上勾回"这类） ----
    private val KEY_SCRAMBLE_HINT = booleanPreferencesKey("scramble_hint")

    /** null = 从没设置过（默认开启） */
    fun scrambleHint(): Flow<Boolean?> = context.dataStore.data.map { it[KEY_SCRAMBLE_HINT] }

    suspend fun setScrambleHint(on: Boolean) {
        context.dataStore.edit { it[KEY_SCRAMBLE_HINT] = on }
    }

    // ---- 界面风格 / 侧栏自定义 ----
    private val KEY_UI_STYLE = stringPreferencesKey("ui_style")
    private val KEY_SIDEBAR_CONFIG = stringPreferencesKey("sidebar_config")

    fun uiStyle(): Flow<String?> = context.dataStore.data.map { it[KEY_UI_STYLE] }
    fun sidebarConfig(): Flow<String?> = context.dataStore.data.map { it[KEY_SIDEBAR_CONFIG] }

    suspend fun setUiStyle(name: String) {
        context.dataStore.edit { it[KEY_UI_STYLE] = name }
    }

    suspend fun setSidebarConfig(value: String) {
        context.dataStore.edit { it[KEY_SIDEBAR_CONFIG] = value }
    }

    // ---- 计时相关设置 ----
    private val KEY_SHOW_MILLIS = booleanPreferencesKey("show_millis")
    private val KEY_AUTO_NEXT_SCRAMBLE = booleanPreferencesKey("auto_next_scramble")
    private val KEY_HIDE_RUNNING_TIME = booleanPreferencesKey("hide_running_time")
    private val KEY_KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
    private val KEY_SOUND_CUE = booleanPreferencesKey("sound_cue")
    private val KEY_VIBRATE_CUE = booleanPreferencesKey("vibrate_cue")
    private val KEY_HOLD_DELAY_MS = longPreferencesKey("hold_delay_ms")
    private val KEY_NATIVE_DARK = booleanPreferencesKey("native_dark")
    private val KEY_INSPECTION_ON = booleanPreferencesKey("inspection_on")

    fun showMillis(): Flow<Boolean?> = context.dataStore.data.map { it[KEY_SHOW_MILLIS] }
    fun autoNextScramble(): Flow<Boolean?> = context.dataStore.data.map { it[KEY_AUTO_NEXT_SCRAMBLE] }
    fun hideRunningTime(): Flow<Boolean?> = context.dataStore.data.map { it[KEY_HIDE_RUNNING_TIME] }
    fun keepScreenOn(): Flow<Boolean?> = context.dataStore.data.map { it[KEY_KEEP_SCREEN_ON] }
    fun soundCue(): Flow<Boolean?> = context.dataStore.data.map { it[KEY_SOUND_CUE] }
    fun vibrateCue(): Flow<Boolean?> = context.dataStore.data.map { it[KEY_VIBRATE_CUE] }
    fun holdDelayMs(): Flow<Long?> = context.dataStore.data.map { it[KEY_HOLD_DELAY_MS] }
    fun nativeDark(): Flow<Boolean?> = context.dataStore.data.map { it[KEY_NATIVE_DARK] }
    fun inspectionOn(): Flow<Boolean?> = context.dataStore.data.map { it[KEY_INSPECTION_ON] }

    suspend fun setShowMillis(on: Boolean) { context.dataStore.edit { it[KEY_SHOW_MILLIS] = on } }
    suspend fun setAutoNextScramble(on: Boolean) { context.dataStore.edit { it[KEY_AUTO_NEXT_SCRAMBLE] = on } }
    suspend fun setHideRunningTime(on: Boolean) { context.dataStore.edit { it[KEY_HIDE_RUNNING_TIME] = on } }
    suspend fun setKeepScreenOn(on: Boolean) { context.dataStore.edit { it[KEY_KEEP_SCREEN_ON] = on } }
    suspend fun setSoundCue(on: Boolean) { context.dataStore.edit { it[KEY_SOUND_CUE] = on } }
    suspend fun setVibrateCue(on: Boolean) { context.dataStore.edit { it[KEY_VIBRATE_CUE] = on } }
    suspend fun setHoldDelayMs(ms: Long) { context.dataStore.edit { it[KEY_HOLD_DELAY_MS] = ms } }
    suspend fun setNativeDark(on: Boolean) { context.dataStore.edit { it[KEY_NATIVE_DARK] = on } }
    suspend fun setInspectionOn(on: Boolean) { context.dataStore.edit { it[KEY_INSPECTION_ON] = on } }

    suspend fun setPerfMode(name: String) {
        context.dataStore.edit { it[KEY_PERF_MODE] = name }
    }

    suspend fun setGlassMode(name: String) {
        context.dataStore.edit { it[KEY_GLASS_MODE] = name }
    }

    suspend fun setGlassBlur(value: Float) {
        context.dataStore.edit { it[KEY_GLASS_BLUR] = value }
    }

    suspend fun setBgBlur(value: Float) {
        context.dataStore.edit { it[KEY_BG_BLUR] = value }
    }
}
