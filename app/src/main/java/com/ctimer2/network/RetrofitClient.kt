package com.ctimer2.network

import com.ctimer2.BuildConfig
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

/** GitHub 细粒度 Token：构建时由 local.properties 的 github.token 注入，源码里不保存明文 */
val GITHUB_TOKEN: String get() = BuildConfig.GITHUB_TOKEN

const val GITHUB_OWNER = "Dramtwo"
const val GITHUB_REPO = "CTimer-List"

private const val BASE_URL = "https://api.github.com/"

object RetrofitClient {

    /** 统一带上鉴权头；Token 为空时直接抛出可读错误，避免带着空 Bearer 发请求 */
    private val authInterceptor = Interceptor { chain ->
        val token = GITHUB_TOKEN
        if (token.isBlank()) {
            throw IllegalStateException("未配置 github.token（请在 local.properties 里填写后重新构建）")
        }
        val request = chain.request().newBuilder()
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .build()
        chain.proceed(request)
    }

    /**
     * 使用系统默认的 TLS 校验与主机名校验。
     * 之前为绕过受限网络的证书链问题做过 trust-all，但那会让整个 HTTPS 通道失去防护
     * （中间人可以伪造 GitHub 响应，包括成绩数据）。这里恢复 Android/OkHttp 默认安全策略，
     * 证书异常时由 [NetworkErrors] 给出可读提示。
     */
    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(25, TimeUnit.SECONDS)
            .readTimeout(35, TimeUnit.SECONDS)
            .writeTimeout(35, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .addInterceptor(authInterceptor)
            .build()
    }

    val api: GitHubApi by lazy {
        Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(GitHubApi::class.java)
    }
}
