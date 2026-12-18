package com.ctimer2.network

/**
 * 排行榜仓库：把「上传一条成绩 / 拉取全部云端成绩」收口在这里，
 * TimerViewModel（自动同步）和 LeaderboardViewModel（排行榜页面）共用。
 */
object GitHubRepository {

    private const val PAGE_SIZE = 100
    private const val MAX_PAGES = 100

    private val api get() = RetrofitClient.api

    /**
     * 拉取云端成绩：按 page 逐页循环，per_page=100，直到某一页不足 100 条（= 最后一页）。
     * 只拉 open 状态的 Issue：被关闭（兜底删除）的成绩就不会再出现在榜单里。
     * @param filterUser 非空时只返回这个用户名上传的成绩；为空则返回全部
     */
    suspend fun fetchScores(filterUser: String? = null, sinceIso: String? = null): List<RemoteScore> {
        val all = mutableListOf<RemoteScore>()
        var page = 1
        // 防御性上限：100 页 = 10000 条，正常仓库远达不到，避免接口异常返回满页时死循环
        while (page <= MAX_PAGES) {
            val issues = api.listIssues(
                owner = GITHUB_OWNER,
                repo = GITHUB_REPO,
                state = "open",
                perPage = PAGE_SIZE,
                page = page,
                since = sinceIso
            )
            if (issues.isEmpty()) break
            issues.forEach { issue ->
                if (issue.pullRequest != null) return@forEach
                val parsed = ScorePayload.parse(
                    body = issue.body,
                    issueNumber = issue.number,
                    author = issue.user?.login,
                    url = issue.html_url,
                    createdAt = issue.created_at,
                    nodeId = issue.nodeId
                )
                if (parsed != null) all += parsed
            }
            // 不足一页说明已经到底；满页则继续拉下一页
            if (issues.size < PAGE_SIZE) break
            page++
        }
        val distinct = all.distinctBy { it.key }
        if (filterUser.isNullOrBlank()) return distinct
        return distinct.filter { it.user.equals(filterUser, ignoreCase = true) }
    }

    /** 上传一条成绩；失败直接抛异常，方便调用方拿到真实原因 */
    suspend fun uploadScore(session: String, timeMs: Long, timestamp: Long, user: String? = null) {
        // 最后一道闸：明显不合理（<0.10s 或 >1 小时）的成绩不往仓库里写
        require(ScorePayload.isValidTime(timeMs)) { "成绩超出合理区间（0.10s–1 小时），已拒绝上传" }
        api.createIssue(
            owner = GITHUB_OWNER,
            repo = GITHUB_REPO,
            body = CreateIssueRequest(
                title = ScorePayload.buildTitle(user, session, timeMs),
                body = ScorePayload.buildBody(user, session, timeMs, timestamp),
                labels = listOf("score")
            )
        )
    }

    /**
     * 带重试的上传，返回最后一次失败的异常（null = 成功）。
     * 返回 Throwable 而不是字符串，让 ViewModel 能区分 IOException / HttpException 再给提示。
     */
    suspend fun uploadScoreError(
        session: String,
        timeMs: Long,
        timestamp: Long,
        user: String? = null
    ): Throwable? {
        var last: Throwable? = null
        repeat(3) { attempt ->
            val result = runCatching { uploadScore(session, timeMs, timestamp, user) }
            if (result.isSuccess) return null
            last = result.exceptionOrNull()
            if (attempt < 2) kotlinx.coroutines.delay(1000L * (attempt + 1))
        }
        return last
    }

    /** 带重试的上传：最多 3 次，间隔 1s / 2s；返回最后一次的异常信息（null 表示成功） */
    suspend fun uploadScoreWithRetry(
        session: String,
        timeMs: Long,
        timestamp: Long,
        user: String? = null
    ): String? = uploadScoreError(session, timeMs, timestamp, user)?.let { describe(it) }

    /** 把异常翻译成人能看懂的一句话（统一走 [NetworkErrors] 的分类） */
    fun describe(t: Throwable?): String = NetworkErrors.message(t)

    /**
     * 彻底删除云端一条成绩。
     *
     * REST 的 DELETE /issues/{number} 对个人账号仓库不生效，所以分两级：
     * 1. GraphQL `deleteIssue` mutation —— 真正把 Issue 删掉（需要 nodeId）；
     * 2. 兜底：PATCH 把 state 改成 closed。榜单只拉 open 状态的 Issue，
     *    因此关闭后这条成绩同样不会再出现在排行榜里。
     *
     * @return null 表示已删除（或已关闭）；非 null 是失败原因
     */
    suspend fun deleteScore(issueNumber: Int, nodeId: String?): String? {
        var lastError: String? = null

        // 第一级：GraphQL 真删除
        if (!nodeId.isNullOrBlank()) {
            val gql = runCatching {
                api.graphql(
                    GraphQLRequest(
                        query = "mutation(\$id:ID!){ deleteIssue(input:{issueId:\$id}) { clientMutationId } }",
                        variables = mapOf("id" to nodeId)
                    )
                )
            }
            val body = gql.getOrNull()
            when {
                gql.isSuccess && body?.data?.deleteIssue != null -> return null
                gql.isSuccess && body?.errors?.isNotEmpty() == true ->
                    lastError = body.errors.firstOrNull()?.message ?: "GraphQL 删除被拒绝"
                gql.isFailure -> lastError = describe(gql.exceptionOrNull())
            }
        } else {
            lastError = "缺少 Issue 节点 ID"
        }

        // 第二级：PATCH 关闭（榜单只显示 open，关闭等价于移出榜单）
        val patch = runCatching {
            api.updateIssue(
                owner = GITHUB_OWNER,
                repo = GITHUB_REPO,
                number = issueNumber,
                body = UpdateIssueRequest(state = "closed")
            )
        }
        if (patch.isSuccess) return null
        val patchError = describe(patch.exceptionOrNull())
        return "$patchError（GraphQL 也失败：$lastError）"
    }

    /**
     * 带重试的删除：最多 3 次，间隔 1s / 2s。
     * 返回 null 表示成功，非 null 是最后一次失败原因。
     * 404 / 410（Issue 已不存在）视为删除成功 —— 目标状态已达成，不必报错。
     */
    suspend fun deleteScoreWithRetry(issueNumber: Int, nodeId: String?): String? {
        var lastMessage: String? = null
        repeat(3) { attempt ->
            var httpMissing = false
            val result = runCatching { deleteScore(issueNumber, nodeId) }
            val err = result.getOrNull()
            if (result.isSuccess && err == null) return null
            if (result.isSuccess && err != null) {
                lastMessage = err
                // 已经不存在了就别重试
                if (err.contains("404") || err.contains("410")) return null
            } else {
                val t = result.exceptionOrNull()
                val http = t as? retrofit2.HttpException
                if (http != null && (http.code() == 404 || http.code() == 410)) httpMissing = true
                lastMessage = describe(t)
                if (httpMissing) return null
            }
            if (attempt < 2) kotlinx.coroutines.delay(1000L * (attempt + 1))
        }
        return lastMessage
    }
}
