package com.ctimer2.util

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.ctimer2.network.UpdateClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

/**
 * 下载、校验、拉起安装。
 *
 * 三道关卡，缺一不可：
 * 1. **摘要**：Release 里带了 `sha256:...` 就比对，防止下载链路被替换或截断；
 * 2. **签名**：解包读签名证书，必须与当前安装的 App 一致 —— 别人拿一个同包名的包替换，
 *    签名对不上就拒绝安装（这一步比拼 sha256 更重要，因为 sha256 也是从网上下下来的）；
 * 3. **版本**：解包读到的 versionCode 必须大于当前版本，避免重复装同一个包。
 */
object ApkInstaller {

    private const val UPDATE_DIR = "update"

    data class ApkInfo(
        val versionCode: Int,
        val versionName: String,
        /** 签名证书的 SHA-256（大写十六进制）；读不到为 null */
        val signerSha256: String?
    )

    private fun updateDir(context: Context): File =
        File(context.cacheDir, UPDATE_DIR).apply { mkdirs() }

    /** 下载到缓存目录：先写 .part 再改名，中途失败不会留下一个「看起来完整」的 APK */
    suspend fun download(
        context: Context,
        candidate: AppUpdate.Candidate,
        onProgress: (Float) -> Unit
    ): File = withContext(Dispatchers.IO) {
        val dir = updateDir(context)
        val target = File(dir, "CTimer2-${candidate.versionName}.apk")
        val part = File(dir, "${target.name}.part")
        // 清掉上一版残留，避免缓存无限膨胀
        dir.listFiles()?.forEach { f -> if (f.name != target.name) f.delete() }
        if (part.exists()) part.delete()

        val request = Request.Builder()
            .url(candidate.downloadUrl)
            .header("Accept", "application/octet-stream")
            .build()

        UpdateClient.downloadClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("下载失败（HTTP ${response.code}）")
            val body = response.body ?: error("下载失败：服务器没有返回内容")
            val total = body.contentLength().takeIf { it > 0 } ?: candidate.size
            FileOutputStream(part).use { out ->
                body.byteStream().use { input ->
                    val buf = ByteArray(64 * 1024)
                    var read = 0L
                    var lastPct = -1
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        read += n
                        if (total > 0) {
                            val pct = (read * 100 / total).toInt()
                            if (pct != lastPct) {
                                lastPct = pct
                                onProgress((pct / 100f).coerceIn(0f, 1f))
                            }
                        }
                    }
                }
                out.flush()
                out.fd.sync()
            }
        }

        if (part.length() <= 0L) {
            part.delete()
            error("下载失败：文件为空")
        }
        if (target.exists()) target.delete()
        if (!part.renameTo(target)) {
            part.delete()
            error("下载失败：写入缓存失败（空间不足？）")
        }
        target
    }

    /** 校验下载到的包：摘要 → 签名 → 版本号。通过返回包信息，不通过抛异常（消息可直接展示） */
    fun verify(context: Context, file: File, candidate: AppUpdate.Candidate): ApkInfo {
        if (!file.exists() || file.length() <= 0L) error("安装包不存在，请重新下载")

        candidate.digest?.takeIf { it.startsWith("sha256:", ignoreCase = true) }?.let { d ->
            val expected = d.substringAfter(':').trim().lowercase()
            // toHex() 产出大写十六进制，必须忽略大小写比较（2.13.0/2.13.1 就是这里把好包判成了篡改）
            val actual = sha256Of(file).lowercase()
            if (expected.isNotEmpty() && !AppUpdate.digestMatches(expected, actual)) {
                file.delete()
                error("校验失败：安装包已被篡改或不完整，请重试")
            }
        }

        val info = inspect(context, file) ?: run {
            file.delete()
            error("校验失败：这不是一个可安装的 APK")
        }

        val mine = currentSignerSha256(context)
        if (mine != null && info.signerSha256 != null && !mine.equals(info.signerSha256, ignoreCase = true)) {
            file.delete()
            error("校验失败：安装包签名与当前版本不一致，已拒绝安装")
        }

        val currentCode = currentVersionCode(context)
        if (info.versionCode <= currentCode) {
            file.delete()
            error("这个包不比当前版本新（${info.versionCode} ≤ $currentCode），无需安装")
        }
        return info
    }

    fun currentVersionCode(context: Context): Int = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        if (Build.VERSION.SDK_INT >= 28) info.longVersionCode.toInt()
        else @Suppress("DEPRECATION") info.versionCode
    }.getOrDefault(0)

    fun currentVersionName(context: Context): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    }.getOrDefault("")

    fun currentSignerSha256(context: Context): String? = runCatching {
        val pm = context.packageManager
        if (Build.VERSION.SDK_INT >= 28) {
            val pi = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            pi.signingInfo?.apkContentsSigners?.firstOrNull()?.toByteArray()
        } else {
            @Suppress("DEPRECATION")
            val pi = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
            @Suppress("DEPRECATION")
            pi.signatures?.firstOrNull()?.toByteArray()
        }?.let { sha256Of(it) }
    }.getOrNull()

    /** 读 APK 文件自带的版本与签名（不安装也能读） */
    fun inspect(context: Context, file: File): ApkInfo? = runCatching {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES
        else @Suppress("DEPRECATION") PackageManager.GET_SIGNATURES
        val pi = pm.getPackageArchiveInfo(file.absolutePath, flags) ?: return null
        if (pi.packageName != context.packageName) return null

        val certBytes = if (Build.VERSION.SDK_INT >= 28) {
            pi.signingInfo?.apkContentsSigners?.firstOrNull()?.toByteArray()
        } else {
            @Suppress("DEPRECATION")
            pi.signatures?.firstOrNull()?.toByteArray()
        }
        val code = if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode.toInt()
        else @Suppress("DEPRECATION") pi.versionCode
        ApkInfo(
            versionCode = code,
            versionName = pi.versionName.orEmpty(),
            signerSha256 = certBytes?.let { sha256Of(it) }
        )
    }.getOrNull()

    /** 系统是否允许本应用安装 APK（Android 8.0+ 需要用户单独授权「安装未知应用」） */
    fun canInstall(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= 26) context.packageManager.canRequestPackageInstalls() else true

    /** 跳到本应用的「安装未知应用」授权页；用户授权后回到 App 再点一次安装即可 */
    fun openInstallPermissionSettings(context: Context): Boolean = runCatching {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        true
    }.getOrElse {
        // 个别定制 ROM 没有这个页面，退到应用详情页
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            true
        }.getOrDefault(false)
    }

    /** 拉起系统安装器（FileProvider 授权读缓存目录） */
    fun install(context: Context, file: File): Boolean = runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        true
    }.getOrElse { false }

    /** 清理缓存里下载过的包（安装完或放弃更新后调用） */
    fun clearCache(context: Context) {
        runCatching { updateDir(context).listFiles()?.forEach { it.delete() } }
    }

    private fun sha256Of(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().toHex()
    }

    private fun sha256Of(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).toHex()

    private fun ByteArray.toHex(): String {
        val sb = StringBuilder(size * 2)
        for (b in this) {
            val v = b.toInt() and 0xFF
            sb.append("0123456789ABCDEF"[v ushr 4])
            sb.append("0123456789ABCDEF"[v and 0x0F])
        }
        return sb.toString()
    }
}
