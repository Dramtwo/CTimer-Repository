package com.ctimer2.network

import com.google.gson.annotations.SerializedName

/**
 * GitHub Release（应用内更新用）。
 * 只取更新检查需要的字段，避免把整份 release 解析进内存。
 */
data class ReleaseDto(
    val id: Long = 0,
    @SerializedName("tag_name") val tagName: String = "",
    val name: String? = null,
    val body: String? = null,
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    @SerializedName("published_at") val publishedAt: String? = null,
    val assets: List<ReleaseAssetDto> = emptyList()
)

data class ReleaseAssetDto(
    val name: String = "",
    val size: Long = 0,
    @SerializedName("browser_download_url") val downloadUrl: String = "",
    /** GitHub 从 2025 年起返回 "sha256:..."，可用于下载后完整性校验；旧数据可能没有 */
    val digest: String? = null
)
