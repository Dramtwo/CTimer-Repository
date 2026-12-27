package com.ctimer2.util

import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.sqrt

/** 成绩总评结果 */
data class Summary(
    val count: Int = 0,
    val bestMs: Long? = null,
    val worstMs: Long? = null,
    val avgMs: Long? = null,
    val medianMs: Long? = null,
    val stdDevMs: Long? = null,
    val recent5AvgMs: Long? = null,
    val recent12AvgMs: Long? = null,
    val first10AvgMs: Long? = null,
    val improvementPct: Double? = null,  // 最近10条相对最早10条的提升百分比
    val consistencyScore: Int = 0       // 0-100，越稳越高
)

/**
 * 罚时类型（与 SolveRecord.penalty 的取值一一对应）。
 * - [NONE] 正常成绩
 * - [PLUS2] +2 秒罚时（成绩按 timeMs + 2000 计算）
 * - [DNF] 未完成（Did Not Finish），不参与有效平均，平均规则按 WCA 处理
 */
object Penalty {
    const val NONE = 0
    const val PLUS2 = 1
    const val DNF = 2

    /** 换算成计入统计的有效毫秒；DNF 返回 null */
    fun effectiveMs(timeMs: Long, penalty: Int): Long? = when (penalty) {
        PLUS2 -> timeMs + 2000L
        DNF -> null
        else -> timeMs
    }

    fun label(penalty: Int): String = when (penalty) {
        PLUS2 -> "+2"
        DNF -> "DNF"
        else -> ""
    }
}

/**
 * 全局时间显示精度。
 * - [showMillis] = false（默认）：12.34（两位小数，0.01 秒）
 * - [showMillis] = true：12.345（三位小数，精确到毫秒）
 *
 * 用 @Volatile 全局开关而不是给每个调用点加参数：全工程几十处 `Stats.format(...)` 不用改签名，
 * 切换设置后所有显示（主计时、成绩列表、总评、排行榜）一起变。
 */
object TimeFormat {
    @Volatile
    var showMillis: Boolean = false
}

/**
 * 统计工具：输入毫秒列表（按最新在前排序），返回秒。
 */
object Stats {

    /** ao5：最近5条去掉一个最好一个最差，剩余3条平均。不足5条返回 null。 */
    fun ao5(timesMs: List<Long>): Double? {
        if (timesMs.size < 5) return null
        val recent = timesMs.take(5)
        val sorted = recent.sorted()
        val middle = sorted.subList(1, sorted.size - 1)
        return middle.average() / 1000.0
    }

    /** 全部成绩平均。空列表返回 null。 */
    fun avg(timesMs: List<Long>): Double? {
        if (timesMs.isEmpty()) return null
        return timesMs.average() / 1000.0
    }

    /**
     * 格式化毫秒为显示字符串：M:SS.ss 或 SS.ss。
     * 固定 Locale.US：默认 Locale 在阿拉伯语等区域会输出非拉丁数字（١٢.٣٤），成绩显示会乱套。
     */
    fun format(ms: Long): String {
        val sec = ms / 1000
        if (TimeFormat.showMillis) {
            val millis = (ms % 1000).toInt()
            return if (sec >= 60) {
                String.format(Locale.US, "%d:%02d.%03d", sec / 60, sec % 60, millis)
            } else {
                String.format(Locale.US, "%d.%03d", sec, millis)
            }
        }
        val centis = ((ms % 1000) / 10).toInt()
        return if (sec >= 60) {
            val m = sec / 60
            val s = sec % 60
            String.format(Locale.US, "%d:%02d.%02d", m, s, centis)
        } else {
            String.format(Locale.US, "%d.%02d", sec, centis)
        }
    }

    /** 格式化统计平均值（秒，2位小数） */
    fun formatStat(seconds: Double?): String {
        if (seconds == null) return "--"
        return String.format(Locale.US, "%.2f", seconds)
    }

    /** 差值（毫秒）→ 带符号秒，如 +0.42s / -0.31s */
    fun formatDelta(deltaMs: Long): String {
        val sec = deltaMs / 1000.0
        val sign = if (sec >= 0) "+" else "-"
        return "$sign${String.format(Locale.US, "%.2f", abs(sec))}s"
    }

    /** 成绩总评 */
    fun summary(timesMs: List<Long>): Summary {
        if (timesMs.isEmpty()) return Summary()

        val mean = timesMs.average()
        val sorted = timesMs.sorted()
        val median = if (sorted.size % 2 == 1) {
            sorted[sorted.size / 2].toDouble()
        } else {
            (sorted[sorted.size / 2 - 1] + sorted[sorted.size / 2]) / 2.0
        }
        val variance = timesMs.sumOf { (it - mean) * (it - mean) } / timesMs.size
        val stdDev = sqrt(variance)

        // 稳定性：变异系数越低越稳，映射到 0-100
        val cv = if (mean > 0) stdDev / mean else 1.0
        val consistency = (100 - (cv * 400)).coerceIn(0.0, 100.0).toInt()

        val recent5 = timesMs.take(5).takeIf { it.size >= 3 }?.average()
        val recent12 = timesMs.take(12).takeIf { it.size >= 6 }?.average()
        val first10 = timesMs.takeLast(10).takeIf { it.size >= 5 }?.average()

        val improvement = if (recent12 != null && first10 != null && first10 > 0) {
            ((first10 - recent12) / first10) * 100.0
        } else null

        return Summary(
            count = timesMs.size,
            bestMs = timesMs.minOrNull(),
            worstMs = timesMs.maxOrNull(),
            avgMs = mean.toLong(),
            medianMs = median.toLong(),
            stdDevMs = stdDev.toLong(),
            recent5AvgMs = recent5?.toLong(),
            recent12AvgMs = recent12?.toLong(),
            first10AvgMs = first10?.toLong(),
            improvementPct = improvement,
            consistencyScore = consistency
        )
    }
    /** WCA 滚动平均结果：不够条数返回 enough=false；按规则平均为 DNF 时 dnf=true */
    data class AvgResult(
        val enough: Boolean = false,
        val dnf: Boolean = false,
        val seconds: Double? = null
    ) {
        /** 面板直接显示的文本：-- / DNF / 12.34 */
        val text: String
            get() = when {
                !enough -> "--"
                dnf || seconds == null -> "DNF"
                else -> String.format(Locale.US, "%.2f", seconds)
            }
    }

    /**
     * WCA 去尾平均：输入按「最新在前」，null 表示 DNF。
     * 规则：窗口里超过 1 个 DNF → 平均记为 DNF；恰好 1 个 DNF 时它算最差被去掉；其余去掉最好最差后取平均。
     */
    fun aoWca(times: List<Long?>, n: Int): AvgResult {
        if (n < 3 || times.size < n) return AvgResult()
        val window = times.take(n)
        if (window.count { it == null } > 1) return AvgResult(enough = true, dnf = true)
        val sorted = window.map { it ?: Long.MAX_VALUE }.sorted()
        val middle = sorted.subList(1, sorted.size - 1)
        return AvgResult(enough = true, seconds = middle.average() / 1000.0)
    }

    /** 三次平均（mo3）：任意一次 DNF 即为 DNF */
    fun mo3(times: List<Long?>): AvgResult {
        if (times.size < 3) return AvgResult()
        val window = times.take(3)
        if (window.any { it == null }) return AvgResult(enough = true, dnf = true)
        return AvgResult(enough = true, seconds = window.filterNotNull().average() / 1000.0)
    }

    /** 平均（只算有效成绩，忽略 DNF） */
    fun avgValid(times: List<Long?>): Double? {
        val valid = times.filterNotNull()
        if (valid.isEmpty()) return null
        return valid.average() / 1000.0
    }

    /** 观察期倒计时显示：15..1、0、+2（超过 15 秒）、DNF（超过 17 秒） */
    fun formatInspection(elapsedMs: Long): String = when {
        elapsedMs > 17000L -> "DNF"
        elapsedMs > 15000L -> "+2"
        else -> {
            val remaining = (15000L - elapsedMs).coerceAtLeast(0L)
            ((remaining + 999L) / 1000L).toString()
        }
    }

    /** 观察期警示等级：0 正常（剩余 ≥ 3 秒内仍算正常）；1 最后 3 秒 / +2 区；2 DNF 区 */
    fun inspectionLevel(elapsedMs: Long): Int = when {
        elapsedMs > 17000L -> 2
        elapsedMs > 12000L -> 1
        else -> 0
    }

    /** 总评页「WCA 统计」面板的全部数据（纯函数，方便单测） */
    data class WcaStats(
        val total: Int = 0,
        val dnfCount: Int = 0,
        val plus2Count: Int = 0,
        val bestMs: Long? = null,
        val mo3: AvgResult = AvgResult(),
        val ao5: AvgResult = AvgResult(),
        val ao12: AvgResult = AvgResult(),
        val ao50: AvgResult = AvgResult(),
        val ao100: AvgResult = AvgResult(),
        /** 最近 50 次有效成绩（旧→新，null = DNF），给趋势折线图用 */
        val trend: List<Long?> = emptyList(),
        /** 今日（本地时区）成绩条数 */
        val todayCount: Int = 0,
        /** 连续打卡天数（今天没测则从昨天往前算，不算断） */
        val streakDays: Int = 0
    )

    private fun localDay(ms: Long, tzOffsetMs: Long): Long =
        Math.floorDiv(ms + tzOffsetMs, 86_400_000L)

    /**
     * 汇总 WCA 统计面板。
     * [times] 与 [timestamps] 一一对应（最新在前）；[nowMs] 用于算今日 / 连续打卡。
     */
    fun wcaStats(
        times: List<Long?>,
        timestamps: List<Long>,
        nowMs: Long,
        tzOffsetMs: Long = TimeZone.getDefault().getOffset(nowMs).toLong(),
        trendLimit: Int = 50
    ): WcaStats {
        val best = times.filterNotNull().minOrNull()
        val days = timestamps.map { localDay(it, tzOffsetMs) }.toHashSet()
        val today = localDay(nowMs, tzOffsetMs)
        val todayCount = timestamps.count { localDay(it, tzOffsetMs) == today }
        var cursor = if (today in days) today else today - 1
        var streak = 0
        while (cursor in days) {
            streak++
            cursor--
        }
        return WcaStats(
            total = times.size,
            dnfCount = times.count { it == null },
            plus2Count = 0,
            bestMs = best,
            mo3 = mo3(times),
            ao5 = aoWca(times, 5),
            ao12 = aoWca(times, 12),
            ao50 = aoWca(times, 50),
            ao100 = aoWca(times, 100),
            trend = times.take(trendLimit).reversed(),
            todayCount = todayCount,
            streakDays = streak
        )
    }
}
