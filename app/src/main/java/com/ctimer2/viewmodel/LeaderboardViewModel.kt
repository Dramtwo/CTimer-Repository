package com.ctimer2.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ctimer2.network.GitHubRepository
import com.ctimer2.network.NetworkErrors
import com.ctimer2.network.RemoteScore
import com.ctimer2.network.ScorePayload
import com.ctimer2.network.TokenStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import retrofit2.HttpException
import java.io.IOException

/** 用户下拉框里的一项：用户名 + 该用户上传的条数 */
data class LeaderboardUserStat(
    val name: String,
    val count: Int
)

data class LeaderboardUiState(
    val scores: List<RemoteScore> = emptyList(),
    val loading: Boolean = false,
    val uploading: Boolean = false,
    /** 正在删除的 Issue 编号集合，UI 据此在对应行显示进度并禁用按钮 */
    val deleting: Set<Int> = emptySet(),
    /** null = 所有用户；否则只看这个用户名上传的成绩 */
    val selectedUser: String? = null,
    val message: String? = null,
    val error: String? = null
)

/**
 * 云端排行榜状态机：拉取 / 上传都走协程，结果用 StateFlow 推给 UI。
 *
 * 过滤与统计不再放在 Composable 里（那样每次重组都会重新 filter 一遍），
 * 而是由 [_state] 派生出两个 StateFlow，只在真正变化时才发射新值：
 * - [visibleScores]：当前选中用户下的成绩列表
 * - [userStats]：所有用户 + 各自条数（给下拉框用）
 * 这样 UI 侧只订阅结果，重组时不再做任何集合运算。
 */
class LeaderboardViewModel : ViewModel() {

    private val _state = MutableStateFlow(LeaderboardUiState())
    val state: StateFlow<LeaderboardUiState> = _state.asStateFlow()

    /** 按当前选择过滤后要显示的列表（缓存结果，selectedUser 变化才重算） */
    val visibleScores: StateFlow<List<RemoteScore>> = _state
        .map { st ->
            val u = st.selectedUser
            if (u == null) st.scores
            else st.scores.filter { it.user.equals(u, ignoreCase = true) }
        }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** 云端全量成绩里出现过的用户名与条数（按名字排序，缓存结果） */
    val userStats: StateFlow<List<LeaderboardUserStat>> = _state
        .map { st ->
            st.scores.asSequence()
                .mapNotNull { s -> s.user?.takeIf { it.isNotBlank() } }
                .groupingBy { it }
                .eachCount()
                .map { (name, count) -> LeaderboardUserStat(name, count) }
                .sortedBy { it.name.lowercase() }
        }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /**
     * 从 GitHub Issues 拉取**全部**成绩并按成绩升序排列。
     * 不再按登录用户名过滤：所有用户的数据都拿下来，由 UI 的用户下拉框筛选，
     * 避免换设备 / 换用户名后看不到先前上传的成绩（成绩"丢失"的错觉）。
     */
    private var refreshJob: Job? = null

    fun refresh() {
        // 连点 / 上传后自动刷新与手动刷新撞车时，不并发发两次请求
        if (refreshJob?.isActive == true) return
        // 没有访问令牌：一个请求都别发。
        // 以前会直接进网络层，拦截器抛异常、页面只剩一行看不懂的「拉取失败」；
        // 现在把状态显式摆出来，用户知道该去填令牌，而不是对着空页面反复点。
        if (!TokenStore.isConfigured) {
            _state.update {
                it.copy(
                    loading = false,
                    scores = emptyList(),
                    selectedUser = null,
                    message = null,
                    error = "未配置云端访问令牌：请到「用户中心 → 云端访问令牌」粘贴一次"
                )
            }
            return
        }
        _state.update { it.copy(loading = true, error = null) }
        refreshJob = viewModelScope.launch {
            try {
                val list = withContext(Dispatchers.IO) { GitHubRepository.fetchScores(null) }
                // Issue 编号是唯一的；再 distinct 一次，避免脏数据让 LazyGrid 的 key 重复而崩
                val clean = list.distinctBy { it.issueNumber }.sortedBy { s -> s.timeMs }
                _state.update {
                    it.copy(
                        scores = clean,
                        loading = false,
                        error = null,
                        message = if (clean.isEmpty()) "云端暂无成绩" else null
                    )
                }
            } catch (e: IOException) {
                // 断网 / 超时 / DNS / TLS：让用户先查网络
                _state.update {
                    it.copy(
                        loading = false,
                        error = "网络连接失败：${e.localizedMessage ?: "请检查网络后重试"}"
                    )
                }
            } catch (e: HttpException) {
                // 服务端明确拒绝：按状态码给精准提示
                _state.update {
                    it.copy(loading = false, error = describeHttp(e))
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(loading = false, error = "拉取失败：${NetworkErrors.message(e)}")
                }
            }
        }
    }

    /** 手动上传一条成绩（秒数由输入框给出，例如 12.34） */
    fun upload(secondsText: String, session: String, userName: String? = null) {
        if (!TokenStore.isConfigured) {
            _state.update { it.copy(error = "未配置云端访问令牌：请到「用户中心 → 云端访问令牌」粘贴一次") }
            return
        }
        val parsed = secondsText.trim().toDoubleOrNull()
        if (parsed == null || parsed <= 0) {
            _state.update { it.copy(error = "成绩格式不对，请输入例如 12.34") }
            return
        }
        val ms = Math.round(parsed * 1000.0)
        if (!ScorePayload.isValidTime(ms)) {
            _state.update { it.copy(error = "成绩需在 0.10 秒到 1 小时之间") }
            return
        }
        val name = session.ifBlank { "云端成绩" }
        _state.update { it.copy(uploading = true, error = null, message = null) }
        viewModelScope.launch {
            val err = withContext(Dispatchers.IO) {
                GitHubRepository.uploadScoreError(name, ms, System.currentTimeMillis(), userName)
            }
            if (err == null) {
                _state.update { it.copy(uploading = false, message = "已上传") }
                refresh()
            } else {
                _state.update { it.copy(uploading = false, error = "上传失败：${describeUpload(err)}") }
            }
        }
    }

    /**
     * 删除云端一条成绩：DELETE 掉对应的 GitHub Issue，成功后从列表里移除。
     * 失败不做本地移除（保持和云端一致），并把原因显示在提示条上。
     */
    fun deleteScore(score: RemoteScore, userName: String? = null) {
        // Token 在设备里，任何人都能删任何人的 Issue；UI 这层只允许删当前登录用户名下的记录
        if (userName.isNullOrBlank()) {
            _state.update { it.copy(error = "请先登录后再删除自己上传的成绩") }
            return
        }
        if (!score.user.equals(userName, ignoreCase = true)) {
            _state.update { it.copy(error = "只能删除自己上传的成绩（这条属于 ${score.user ?: "未知用户"}）") }
            return
        }
        val number = score.issueNumber
        if (number <= 0) {
            _state.update { it.copy(error = "这条记录缺少 Issue 编号，无法删除") }
            return
        }
        _state.update { it.copy(deleting = it.deleting + number, error = null, message = null) }
        viewModelScope.launch {
            val err = withContext(Dispatchers.IO) {
                GitHubRepository.deleteScoreWithRetry(number, score.nodeId)
            }
            if (err == null) {
                _state.update { st ->
                    st.copy(
                        deleting = st.deleting - number,
                        scores = st.scores.filterNot { it.issueNumber == number },
                        message = "已从 GitHub 删除云端成绩 ${score.displayTime}（本地成绩不受影响）",
                        error = null
                    )
                }
            } else {
                _state.update { st ->
                    st.copy(
                        deleting = st.deleting - number,
                        error = "删除失败：$err"
                    )
                }
            }
        }
    }

    /** 右上角下拉框选择用户；null = 所有用户 */
    fun selectUser(user: String?) {
        _state.update { it.copy(selectedUser = user, message = null, error = null) }
    }

    fun clearMessage() {
        _state.update { it.copy(message = null, error = null) }
    }

    /** HTTP 状态码 → 精准文案 */
    private fun describeHttp(e: HttpException): String {
        val remaining = e.response()?.headers()?.get("X-RateLimit-Remaining")?.toIntOrNull()
        return when (e.code()) {
            401 -> "Token 已过期或无效（401），请更新凭证后重试"
            403 -> if (remaining != null && remaining <= 0) {
                "请求过于频繁，已触发 GitHub 限流（403），请稍后再试"
            } else {
                "权限不足（403）：Token 缺少 Issues 读写权限"
            }
            404 -> "仓库不存在（404）"
            429 -> "请求过于频繁（429），请稍后再试"
            in 500..599 -> "GitHub 服务异常（${e.code()}），稍后再试"
            else -> "请求失败（HTTP ${e.code()}）"
        }
    }

    /** 上传失败：IOException 归为网络问题，HttpException 按状态码细分 */
    private fun describeUpload(t: Throwable): String = when (t) {
        is IOException -> "网络连接失败，请检查网络后重试"
        is HttpException -> describeHttp(t)
        else -> NetworkErrors.message(t)
    }
}
