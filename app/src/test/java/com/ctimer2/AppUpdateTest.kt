package com.ctimer2.util

import com.ctimer2.network.ReleaseAssetDto
import com.ctimer2.network.ReleaseDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 应用内更新的纯逻辑测试。
 *
 * 重点不是「能挑出最新版」，而是**不该挑的千万别挑**：
 * 草稿 / 预发布 / 没有 APK 附件 / 没写 versionCode 的 release 都必须跳过，
 * 否则会给用户推一个下不下来的版本，或者把预发布当正式版推给所有人。
 */
class AppUpdateTest {

    private fun asset(name: String = "CTimer2-2.13.0.apk", url: String = "https://example.com/a.apk") =
        ReleaseAssetDto(name = name, size = 8_000_000, downloadUrl = url)

    private fun release(
        tag: String,
        body: String?,
        assets: List<ReleaseAssetDto> = listOf(asset()),
        draft: Boolean = false,
        prerelease: Boolean = false,
        publishedAt: String? = "2026-12-18T00:00:00Z"
    ) = ReleaseDto(
        tagName = tag,
        name = tag,
        body = body,
        draft = draft,
        prerelease = prerelease,
        publishedAt = publishedAt,
        assets = assets
    )

    @Test
    fun tagToVersionName() {
        assertEquals("2.13.0", AppUpdate.versionNameOfTag("v2.13.0"))
        assertEquals("2.13.0", AppUpdate.versionNameOfTag("V2.13.0"))
        assertEquals("2.13.0", AppUpdate.versionNameOfTag("2.13.0"))
        assertEquals("backup-v2.13.0", AppUpdate.versionNameOfTag("backup-v2.13.0"))
    }

    @Test
    fun versionCodeFromBody() {
        assertEquals(35, AppUpdate.versionCodeOfBody("更新内容\nversionCode=35"))
        assertEquals(36, AppUpdate.versionCodeOfBody("versionCode = 36"))
        assertEquals(37, AppUpdate.versionCodeOfBody("VersionCode=37"))
        assertNull(AppUpdate.versionCodeOfBody(null))
        assertNull(AppUpdate.versionCodeOfBody("没有标记"))
        assertNull(AppUpdate.versionCodeOfBody("versionCode=0"))
        assertNull(AppUpdate.versionCodeOfBody("versionCode=abc"))
    }

    @Test
    fun notesStripVersionMark() {
        val body = "· 修了 A\n· 修了 B\nversionCode=35"
        val notes = AppUpdate.notesOfBody(body)
        assertTrue(notes.contains("修了 A"))
        assertTrue(notes.contains("修了 B"))
        assertTrue(!notes.contains("versionCode"))
    }

    @Test
    fun pickNewer() {
        val list = listOf(
            release("v2.13.0", "新版本\nversionCode=35"),
            release("v2.12.0", "旧版本\nversionCode=34")
        )
        val c = AppUpdate.pick(list, currentVersionCode = 34)
        assertEquals(35, c?.versionCode)
        assertEquals("2.13.0", c?.versionName)
        assertEquals(8_000_000L, c?.size)
    }

    @Test
    fun pickReturnsNullWhenNotNewer() {
        val list = listOf(release("v2.13.0", "versionCode=35"))
        assertNull(AppUpdate.pick(list, currentVersionCode = 35))
        assertNull(AppUpdate.pick(list, currentVersionCode = 40))
    }

    @Test
    fun pickSkipsDraftAndPrerelease() {
        val list = listOf(
            release("v2.14.0", "versionCode=36", draft = true),
            release("v2.14.1", "versionCode=37", prerelease = true),
            release("v2.13.0", "versionCode=35")
        )
        assertEquals(35, AppUpdate.pick(list, 34)?.versionCode)
    }

    @Test
    fun pickSkipsReleaseWithoutApkAsset() {
        val noApk = listOf(
            release("v2.14.0", "versionCode=36", assets = emptyList()),
            // 只有源码包，没有 .apk
            release("v2.14.1", "versionCode=37", assets = listOf(asset("source.zip")))
        )
        assertEquals(null, AppUpdate.pick(noApk, 34))
    }

    @Test
    fun pickSkipsReleaseWithoutVersionCodeMark() {
        // v2.12.0 那类「只放源码、正文没写 versionCode」的 Release 必须被跳过
        val list = listOf(release("v2.12.0", "只有更新说明，没有版本标记"))
        assertNull(AppUpdate.pick(list, 30))
    }

    @Test
    fun pickUsesHighestVersionCodeNotOrder() {
        // 列表顺序不保证（API 按发布时间），比大小只看 versionCode
        val list = listOf(
            release("v2.13.0", "versionCode=35"),
            release("v2.13.1", "versionCode=36"),
            release("v2.12.9", "versionCode=34")
        )
        assertEquals(36, AppUpdate.pick(list, 34)?.versionCode)
    }

    @Test
    fun pickKeepsDigest() {
        val rel = release("v2.13.0", "versionCode=35").copy(
            assets = listOf(
                ReleaseAssetDto(
                    name = "CTimer2-2.13.0.apk",
                    size = 100,
                    downloadUrl = "https://example.com/a.apk",
                    digest = "sha256:abc"
                )
            )
        )
        assertEquals("sha256:abc", AppUpdate.pick(listOf(rel), 34)?.digest)
    }

    @Test
    fun digestMatchesIgnoresCaseAndWhitespace() {
        // GitHub 给的是小写，本地 toHex() 产出大写 —— 实际回归：这两串曾被判为不相等
        val lower = "0681124c930115274b84f3a4e3a8c9e85390dc79913e29b67a61916b6f1fcf94"
        val upper = lower.uppercase()
        assertTrue(AppUpdate.digestMatches(lower, upper))
        assertTrue(AppUpdate.digestMatches("  $lower ", upper))
        assertTrue(AppUpdate.digestMatches(null, upper))
        assertTrue(AppUpdate.digestMatches(lower, ""))
        assertTrue(!AppUpdate.digestMatches(lower, "deadbeef"))
    }

    @Test
    fun formatSize() {
        assertEquals("8.0 MB", AppUpdate.formatSize(8_388_608))
        assertEquals("512 KB", AppUpdate.formatSize(524_288))
        assertEquals("未知大小", AppUpdate.formatSize(0))
    }

    @Test
    fun notesStripMarkdown() {
        val body = "## CTimer2 v2.13.2\n\n**修复校验**\n- 用 `x` 代替\n\nversionCode=37"
        val notes = AppUpdate.notesOfBody(body)
        assertTrue(notes.startsWith("CTimer2 v2.13.2"))
        assertTrue(notes.contains("修复校验"))
        assertTrue(!notes.contains("**"))
        assertTrue(!notes.contains("`"))
        assertTrue(!notes.contains("##"))
        assertTrue(!notes.contains("versionCode"))
    }
}
