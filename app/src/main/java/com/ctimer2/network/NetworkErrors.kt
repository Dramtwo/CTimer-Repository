package com.ctimer2.network

import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import retrofit2.HttpException

/**
 * 网络错误分类：把 OkHttp / Retrofit 抛出的异常翻译成能直接展示给用户的短句。
 * 关键是区分「物理网络问题」（IOException）和「服务端拒绝」（HttpException），
 * 前者让用户查网络，后者要提示 Token / 频率 / 权限，不能都糊成一句"网络异常"。
 */
object NetworkErrors {

    fun message(t: Throwable?): String {
        if (t == null) return "未知错误"

        // 1) HTTP 层：服务端明确回了状态码
        if (t is HttpException) {
            val code = t.code()
            val remaining = t.response()?.headers()?.get("X-RateLimit-Remaining")?.toIntOrNull()
            return when (code) {
                401 -> "Token 无效或已过期（401），请更新 local.properties 里的 github.token"
                403 -> if (remaining != null && remaining <= 0) {
                    "请求过于频繁，已触发 GitHub 限流（403），请稍后再试"
                } else {
                    "权限不足（403）：Token 需要 Issues 读写权限"
                }
                404 -> "仓库或成绩不存在（404）"
                410 -> "该成绩已被删除（410）"
                422 -> "数据被拒绝（422）：标签或字段不合法"
                429 -> "请求过于频繁（429），稍后再试"
                in 500..599 -> "GitHub 服务异常（$code），稍后再试"
                else -> "请求失败（HTTP $code）"
            }
        }

        // 2) 连接层：断网、DNS、超时、TLS
        if (t is IOException) {
            return when (t) {
                is UnknownHostException -> "网络连接失败：无法解析域名，请检查网络"
                is SocketTimeoutException -> "网络连接失败：连接超时，请重试"
                is SSLException -> "安全连接失败：证书校验未通过，请检查系统时间或代理"
                else -> "网络连接失败，请检查网络后重试"
            }
        }

        // 3) 本地配置问题（例如没配 Token 时拦截器直接抛出）
        val msg = t.message
        if (!msg.isNullOrBlank() && (t is IllegalStateException || t is IllegalArgumentException)) {
            return msg
        }
        return msg ?: t::class.java.simpleName
    }
}
