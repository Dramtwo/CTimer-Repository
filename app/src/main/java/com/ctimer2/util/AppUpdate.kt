package com.ctimer2.util

import com.ctimer2.network.ReleaseDto

/**
 * 应用内更新的纯逻辑部分：从 GitHub Release 列表里挑出「值得装的那个版本」。
 *
 * 这里的函数不碰 Android API，全部可以直接在 JVM 单测里跑
 * （tag 解析、versionCode 标记、多 Release 时的选择与过滤）。
 *
 * 版本号的唯一权威来源是 Release 正文里的一行 `versionCode=35`：
 * tag 名（`v2.13.0`）只当人看的版本名，真正的「谁更新」靠 versionCode 比大小，
 * 这样不会因为 tag 起名不规范（v2.13 / 2.13.0 / release-2.13）而出错。
 */
object AppUpdate {

    /** 更新源：公开的源码仓库。APK 作为 Release 附件挂在这里，匿名人也能读 */
    const val OWNER = "Dramtwo"
    const val REPO = "CTimer-Repository"

    /** Release 正文里的 versionCode 标记 */
    private const val MARK = "versionCode="
    private val markRegex = Regex("versionCode\\s*=\\s*(\\d+)", RegexOption.IGNORE_CASE)

    data class Candidate(
        val versionCode: Int,
        val versionName: String,
        val notes: String,
        val size: Long,
        val downloadUrl: String,
        /** "sha256:..." 或 null（旧 release 没这个字段） */
        val digest: String?,
        val publishedAt: String?
    )

    /** `v2.13.0` / `V2.13.0` / `2.13.0` → `2.13.0`；解析不出来就原样返回 */
    fun versionNameOfTag(tag: String): String =
        tag.trim().removePrefix("v").removePrefix("V").ifBlank { tag.trim() }

    /** 从 Release 正文里读 `versionCode=NN`，读不到返回 null（这种 release 会被跳过） */
    fun versionCodeOfBody(body: String?): Int? {
        if (body.isNullOrBlank()) return null
        return markRegex.find(body)?.groupValues?.getOrNull(1)?.toIntOrNull()?.takeIf { it > 0 }
    }

    /**
     * 展示用的更新说明：去掉 versionCode 标记行，避免用户看到一行技术标记；
     * 同时把常见 Markdown 记号（`## ` 标题、`**` 加粗、行内反引号）抹平 ——
     * 弹窗里是纯文本显示，不清理的话用户会看到满屏 `##` 与 `**`。
     */
    fun notesOfBody(body: String?): String {
        if (body.isNullOrBlank()) return ""
        return body.lineSequence()
            .filterNot { it.trim().let { l -> l.startsWith(MARK) || markRegex.matches(l) } }
            .map { raw ->
                raw.trimEnd()
                    .replace(Regex("^\\s{0,3}#{1,6}\\s*"), "")
                    .replace("**", "")
                    .replace("`", "")
            }
            .joinToString("\n")
            .trim()
    }

    /**
     * 从 Release 列表里挑出候选版本。
     *
     * 过滤规则（任一不满足就跳过，继续看下一个）：
     * - draft / prerelease 不要 —— 草稿不该被外人看到，预发布不该自动推给所有人；
     * - 必须有一个 `.apk` 附件；
     * - 正文必须写着 `versionCode=NN`，否则无法可靠比大小。
     *
     * 然后在剩下的里取 versionCode 最大的；若它不比 [currentVersionCode] 大，返回 null（已是最新）。
     */
    fun pick(releases: List<ReleaseDto>, currentVersionCode: Int): Candidate? {
        val candidates = releases.asSequence()
            .filterNot { it.draft || it.prerelease }
            .mapNotNull { rel ->
                val code = versionCodeOfBody(rel.body) ?: return@mapNotNull null
                val asset = rel.assets.firstOrNull {
                    it.name.endsWith(".apk", ignoreCase = true) && it.downloadUrl.isNotBlank()
                } ?: return@mapNotNull null
                Candidate(
                    versionCode = code,
                    versionName = versionNameOfTag(rel.tagName).ifBlank { rel.name.orEmpty() },
                    notes = notesOfBody(rel.body),
                    size = asset.size,
                    downloadUrl = asset.downloadUrl,
                    digest = asset.digest,
                    publishedAt = rel.publishedAt
                )
            }
            .toList()

        val best = candidates.maxByOrNull { it.versionCode } ?: return null
        return if (best.versionCode > currentVersionCode) best else null
    }

    /**
     * 比对两个 SHA-256 十六进制摘要，**忽略大小写与首尾空白**。
     *
     * 一边是 GitHub 返回的小写 `sha256:...`，另一边是本地 `toHex()` 产出的大写串 ——
     * 2.13.0/2.13.1 里直接拿大小写不同的两串比 `!=`，导致下载完的包永远被判「已被篡改」。
     * 任一侧为空时返回 true（没有摘要可比，交给后面签名 + 版本号两道关）。
     */
    fun digestMatches(expectedHex: String?, actualHex: String?): Boolean {
        if (expectedHex.isNullOrBlank() || actualHex.isNullOrBlank()) return true
        return expectedHex.trim().equals(actualHex.trim(), ignoreCase = true)
    }

    /** 字节数转成人看的大小：8.0 MB */
    fun formatSize(bytes: Long): String {
        if (bytes <= 0) return "未知大小"
        val mb = bytes / 1024.0 / 1024.0
        return if (mb >= 1) String.format(java.util.Locale.US, "%.1f MB", mb)
        else String.format(java.util.Locale.US, "%.0f KB", bytes / 1024.0)
    }
}
