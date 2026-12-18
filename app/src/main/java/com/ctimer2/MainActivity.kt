package com.ctimer2

import android.Manifest
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ctimer2.ui.TimerScreen
import com.ctimer2.ui.TimerViewModel
import com.ctimer2.ui.theme.CTimer2Theme

class MainActivity : ComponentActivity() {

    private lateinit var vm: TimerViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        // Android 8/9 没有 Scoped Storage：自动备份写公共下载目录需要存储权限；
        // 用户拒绝也不影响使用，ScoreBackup 会降级写到应用专属目录。
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            val missing = listOf(
                Manifest.permission.WRITE_EXTERNAL_STORAGE,
                Manifest.permission.READ_EXTERNAL_STORAGE
            ).filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
            if (missing.isNotEmpty()) {
                requestPermissions(missing.toTypedArray(), REQ_LEGACY_STORAGE)
            }
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.decorView.systemUiVisibility = (
            android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                or android.view.View.SYSTEM_UI_FLAG_FULLSCREEN
                or android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                or android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or android.view.View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            )
        setContent {
            vm = viewModel()
            CTimer2Theme {
                TimerScreen(vm)
            }
        }
    }

    /**
     * 空格键统一计时：不依赖 Compose 焦点，避免焦点丢失导致失效。
     * 但输入框优先：先交给视图树，正在编辑用户名 / 列表名时空格作为普通字符输入；
     * 视图树没人消费（没有输入框在编辑）才当作开表 / 停表。
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_SPACE) {
            if (super.dispatchKeyEvent(event)) return true
            when (event.action) {
                KeyEvent.ACTION_DOWN -> {
                    if (event.repeatCount == 0) vm.onPressStart()
                }
                KeyEvent.ACTION_UP -> vm.onPressEnd()
            }
            return true // 消费事件，防止触发按钮点击等副作用
        }
        return super.dispatchKeyEvent(event)
    }

    companion object {
        private const val REQ_LEGACY_STORAGE = 1001
    }
}
