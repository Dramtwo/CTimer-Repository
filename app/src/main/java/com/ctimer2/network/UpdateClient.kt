package com.ctimer2.network

import okhttp3.Interceptor
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

interface UpdateApi {

    /**
     * 列出仓库的 Release（新的在前）。
     * 匿名可读公开仓库；带上 Token 只是把限流从 60 次/小时提到 5000 次/小时。
     */
    @retrofit2.http.GET("repos/{owner}/{repo}/releases")
    suspend fun releases(
        @retrofit2.http.Path("owner") owner: String,
        @retrofit2.http.Path("repo") repo: String,
        @retrofit2.http.Query("per_page") perPage: Int = 20
    ): List<ReleaseDto>
}

/**
 * 更新检查专用的网络层：和成绩同步用的 [RetrofitClient] 分开。
 *
 * 分开的理由：成绩接口**必须**带 Token（写 Issues），而更新检查必须能在没有 Token 时工作
 * ——公开仓的 Release 是匿名可读的。如果共用同一个拦截器，没配 Token 的新装用户会连更新都查不了。
 */
object UpdateClient {

    private const val BASE_URL = "https://api.github.com/"

    /** 有 Token 就带上（提升限流额度），没有就不带，绝不在没 Token 时抛错 */
    private val headerInterceptor = Interceptor { chain ->
        val builder = chain.request().newBuilder()
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
        TokenStore.token.takeIf { it.isNotBlank() }?.let {
            builder.header("Authorization", "Bearer $it")
        }
        chain.proceed(builder.build())
    }

    /** 下载 APK 复用同一个 OkHttpClient 的连接池与 TLS 配置（系统默认校验，不做 trust-all） */
    val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(25, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .followRedirects(true)
            .followSslRedirects(true)
            .addInterceptor(headerInterceptor)
            .build()
    }

    val api: UpdateApi by lazy {
        Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(http)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(UpdateApi::class.java)
    }

    /**
     * 下载 APK 用的客户端：**不带任何凭证**。
     *
     * 下载地址会 302 到 `release-assets.githubusercontent.com`，那是另一套签名 URL（SAS）。
     * 把 Bearer Token 发给非 API 域名既没必要也不安全，所以这里刻意用一个干净的 client：
     * 公开仓的附件本来就能匿名下载。
     */
    val downloadClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(25, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }
}
