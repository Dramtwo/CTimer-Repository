package com.ctimer2.util

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import com.ctimer2.data.SessionEntity
import com.ctimer2.data.SolveRecord
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException

/**
 * 成绩备份 / 导入。
 * 自动备份写到公共下载目录 Download/CTimer2/ctimer2_scores.json（Android 10+ 走 MediaStore，无需权限），
 * 换包名重装后可在文件管理器里找到该文件，再用「导入成绩」把它读回来。
 *
 * Android 8/9（API 26–28）没有 Scoped Storage，写公共下载目录必须持有 WRITE_EXTERNAL_STORAGE；
 * 没授权时降级写到应用专属目录 Android/data/com.ctimer2/files/Download/CTimer2/（无需权限，但卸载即删），
 * 读写两处都走同一套「先公共、后专属」的回退顺序，保证至少有一条可用路径。
 */
object ScoreBackup {

    const val FILE_NAME = "ctimer2_scores.json"
    const val DIR_NAME = "CTimer2"

    data class Parsed(val sessions: List<SessionEntity>, val solves: List<SolveRecord>)

    fun buildJson(sessions: List<SessionEntity>, solves: List<SolveRecord>): String {
        val root = JSONObject()
        root.put("app", "CTimer2")
        root.put("version", 3)
        root.put("exportedAt", System.currentTimeMillis())

        val sArr = JSONArray()
        sessions.forEach { s ->
            sArr.put(JSONObject().apply {
                put("id", s.id)
                put("name", s.name)
                put("createdAt", s.createdAt)
                put("sortOrder", s.sortOrder)
            })
        }
        root.put("sessions", sArr)

        val rArr = JSONArray()
        solves.forEach { r ->
            rArr.put(JSONObject().apply {
                put("sessionId", r.sessionId)
                put("timeMs", r.timeMs)
                put("timestamp", r.timestamp)
                if (r.penalty != 0) put("penalty", r.penalty)
                if (!r.scramble.isNullOrBlank()) put("scramble", r.scramble)
            })
        }
        root.put("solves", rArr)
        return root.toString()
    }

    fun parse(json: String): Parsed? = try {
        val root = JSONObject(json)
        val sessions = mutableListOf<SessionEntity>()
        val solves = mutableListOf<SolveRecord>()

        val sArr = root.optJSONArray("sessions") ?: JSONArray()
        for (i in 0 until sArr.length()) {
            val o = sArr.getJSONObject(i)
            sessions.add(
                SessionEntity(
                    id = o.optLong("id", 0),
                    name = o.optString("name", "导入列表"),
                    createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                    sortOrder = o.optInt("sortOrder", i)
                )
            )
        }

        val rArr = root.optJSONArray("solves") ?: JSONArray()
        for (i in 0 until rArr.length()) {
            val o = rArr.getJSONObject(i)
            solves.add(
                SolveRecord(
                    sessionId = o.optLong("sessionId", 0),
                    timeMs = o.optLong("timeMs", 0),
                    timestamp = o.optLong("timestamp", 0),
                    penalty = o.optInt("penalty", 0).coerceIn(0, 2),
                    scramble = o.optString("scramble", "").takeIf { it.isNotBlank() }
                )
            )
        }
        if (sessions.isEmpty() && solves.isEmpty()) null else Parsed(sessions, solves)
    } catch (_: Throwable) {
        null
    }

    /** 旧版公共下载目录（仅 API < 29 且有存储权限时可用） */
    private fun legacyPublicDir(): File = File(
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
        DIR_NAME
    )

    /** 应用专属外部目录（API 19+ 无需权限；卸载时随之删除） */
    private fun appScopedDir(context: Context): File = File(
        context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir,
        DIR_NAME
    )

    private fun hasLegacyWritePermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
            PackageManager.PERMISSION_GRANTED

    /** 整份写临时文件再 rename 覆盖：写一半断电/被杀也不会把旧备份弄没 */
    private fun writeFileAtomically(target: File, json: String): Boolean {
        val parent = target.parentFile ?: return false
        if (!parent.exists() && !parent.mkdirs()) return false
        val tmp = File(parent, target.name + ".tmp")
        tmp.writeText(json)
        // POSIX 上 rename(2) 会原子替换已存在的目标文件
        if (tmp.renameTo(target)) return true
        tmp.delete()
        return false
    }

    /**
     * 自动备份到 Download/CTimer2，返回是否成功。
     * Android 10+：MediaStore 提供 insert（IS_PENDING）或对已有条目原地覆盖，不再「先删旧再 insert」。
     * Android 8/9：有权限写公共下载目录（临时文件 + rename），否则写应用专属目录。
     */
    fun autoBackup(context: Context, json: String): Boolean = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            mediaStoreWrite(context, json)
        } else {
            val written = if (hasLegacyWritePermission(context)) {
                runCatching { writeFileAtomically(File(legacyPublicDir(), FILE_NAME), json) }
                    .getOrDefault(false)
            } else false
            written || writeFileAtomically(File(appScopedDir(context), FILE_NAME), json)
        }
    } catch (_: Throwable) {
        false
    }

    private fun mediaStoreWrite(context: Context, json: String): Boolean {
        val resolver = context.contentResolver
        val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val bytes = json.toByteArray(Charsets.UTF_8)

        val ids = mutableListOf<Long>()
        resolver.query(
            collection,
            arrayOf(MediaStore.Downloads._ID),
            "${MediaStore.Downloads.DISPLAY_NAME}=? AND ${MediaStore.Downloads.RELATIVE_PATH} LIKE ?",
            arrayOf(FILE_NAME, "${Environment.DIRECTORY_DOWNLOADS}/$DIR_NAME%"),
            null
        )?.use { c -> while (c.moveToNext()) ids += c.getLong(0) }

        if (ids.isEmpty()) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, FILE_NAME)
                put(MediaStore.Downloads.MIME_TYPE, "application/json")
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$DIR_NAME")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(collection, values) ?: return false
            try {
                val out = resolver.openOutputStream(uri) ?: throw IOException("openOutputStream returned null")
                out.use { it.write(bytes) }
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            } catch (_: Throwable) {
                // 写失败：把半截的 pending 条目清掉，旧备份不受影响
                runCatching { resolver.delete(uri, null, null) }
                return false
            }
            return true
        }

        // 已有记录：原地覆盖第一条，不再先删后写；历史遗留的重复条目顺手清掉
        val firstUri = ContentUris.withAppendedId(collection, ids.first())
        val out = resolver.openOutputStream(firstUri, "wt")
            ?: resolver.openOutputStream(firstUri, "w")
            ?: return false
        out.use { it.write(bytes) }
        ids.drop(1).forEach { id ->
            runCatching { resolver.delete(ContentUris.withAppendedId(collection, id), null, null) }
        }
        return true
    }

    /** 读取自动备份：Android 10+ 走 MediaStore；否则先公共目录（有权限时）、再应用专属目录 */
    fun readAutoBackup(context: Context): String? = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val cursor = resolver.query(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.Downloads._ID),
                "${MediaStore.Downloads.DISPLAY_NAME}=? AND ${MediaStore.Downloads.RELATIVE_PATH} LIKE ?",
                arrayOf(FILE_NAME, "${Environment.DIRECTORY_DOWNLOADS}/$DIR_NAME%"),
                null
            )
            var json: String? = null
            cursor?.use { c ->
                if (c.moveToFirst()) {
                    val id = c.getLong(0)
                    val uri = ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, id)
                    json = resolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                }
            }
            json
        } else {
            val publicFile = File(legacyPublicDir(), FILE_NAME)
            val publicJson = if (publicFile.exists() && publicFile.canRead()) {
                runCatching { publicFile.readText() }.getOrNull()
            } else null
            publicJson ?: File(appScopedDir(context), FILE_NAME)
                .takeIf { it.exists() }
                ?.let { runCatching { it.readText() }.getOrNull() }
        }
    } catch (_: Throwable) {
        null
    }

    fun readFromUri(context: Context, uri: Uri): String? = try {
        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
    } catch (_: Throwable) {
        null
    }

    fun writeToUri(context: Context, uri: Uri, json: String): Boolean = try {
        context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray()) }
        true
    } catch (_: Throwable) {
        false
    }

    /** 加载设置页预览用的背景图（按目标尺寸采样，避免 OOM） */
    fun loadBitmap(context: Context, uriString: String, reqW: Int = 1600, reqH: Int = 1000): Bitmap? =
        try {
            val uri = Uri.parse(uriString)
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            }
            var sample = 1
            while (opts.outWidth / sample > reqW || opts.outHeight / sample > reqH) sample *= 2

            val opts2 = BitmapFactory.Options().apply { inSampleSize = sample }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opts2)
            }
        } catch (_: Throwable) {
            null
        }
}
