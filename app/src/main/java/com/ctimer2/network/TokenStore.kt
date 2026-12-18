package com.ctimer2.network

import com.ctimer2.BuildConfig

/**
 * GitHub Token 的运行时持有者。
 *
 * 为什么要有这一层：v2.11.0 起 Token 虽然不再写进源码，但仍然经 local.properties 注入 BuildConfig，
 * 也就是**编译进 APK**——任何人反编译就能拿到仓库写权限。APK 一旦公开挂在 GitHub Release 上，
 * 这等于把凭证一起发出去。
 *
 * 所以从 2.13.0 开始：
 * - 公开分发的构建**不注入** Token（BuildConfig.GITHUB_TOKEN 为空）；
 * - Token 改由用户在「用户中心 → 云端访问令牌」里填一次，存进 DataStore，本机复用；
 * - 仍然保留 BuildConfig 通道，自用构建可以用 `-PwithToken=true` 把 Token 编进去（默认不带）。
 *
 * 拦截器读 [token]：优先用户填的，其次编译进去的；两者都没有时抛可读异常而不是带着空 Bearer 发请求。
 */
object TokenStore {

    /** 编译期注入的 Token（公开构建为空串） */
    val builtIn: String get() = BuildConfig.GITHUB_TOKEN

    val hasBuiltIn: Boolean get() = builtIn.isNotBlank()

    @Volatile
    private var runtime: String? = null

    /** 当前生效的 Token，空串表示还没配置 */
    val token: String
        get() = runtime?.takeIf { it.isNotBlank() } ?: builtIn

    val isConfigured: Boolean get() = token.isNotBlank()

    /** 启动时从 DataStore 灌入；传 null 表示用户清掉了自填 Token */
    fun update(value: String?) {
        runtime = value?.trim()?.takeIf { it.isNotEmpty() }
    }

    /** 粗校验：细粒度 Token 以 github_pat_ 开头，经典 Token 以 ghp_ 开头 */
    fun looksValid(raw: String): Boolean {
        val t = raw.trim()
        if (t.length < 20) return false
        return t.startsWith("github_pat_") || t.startsWith("ghp_")
    }
}
