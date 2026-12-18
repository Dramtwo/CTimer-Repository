package com.ctimer2.ui

import com.ctimer2.util.AppUpdate
import java.io.File

/**
 * 应用内更新的界面状态。
 *
 * 只用一个状态机而不是几个散落的布尔值（checking / downloading / hasUpdate），
 * 否则很容易出现「正在下载但按钮还写着下载」这类矛盾状态。
 */
sealed interface UpdateState {

    /** 什么都没发生 */
    data object Idle : UpdateState

    /** 手动点了「检查更新」，正在请求 */
    data object Checking : UpdateState

    /** 手动检查的结果：已经是最新 */
    data object UpToDate : UpdateState

    /** 发现了更新，等用户决定 */
    data class Available(val info: AppUpdate.Candidate) : UpdateState

    /** 正在下载，progress 0f..1f */
    data class Downloading(val info: AppUpdate.Candidate, val progress: Float) : UpdateState

    /** 下载并校验通过，等用户点「安装」 */
    data class Ready(val info: AppUpdate.Candidate, val file: File) : UpdateState

    /** 失败（下载 / 校验 / 拉起安装器） */
    data class Failed(val info: AppUpdate.Candidate?, val message: String) : UpdateState
}
