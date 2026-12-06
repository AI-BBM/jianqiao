package cn.aibbm.jianqiao

import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * Pure Kotlin helper for native in-app video playback calculations and formatting.
 * Zero android.* dependencies for fast, deterministic JUnit coverage.
 */
object VideoPlaybackHelper {

    const val DEFAULT_SEEK_MAX = 1000
    const val CONTROLS_AUTO_HIDE_MS = 3500L
    const val PROGRESS_POLL_INTERVAL_MS = 250L

    data class FittedSize(
        val width: Int,
        val height: Int
    )

    @JvmStatic
    fun formatDurationMs(ms: Long): String {
        val safeMs = max(0L, ms)
        val totalSeconds = safeMs / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    @JvmStatic
    fun clampPositionMs(positionMs: Long, durationMs: Long): Long {
        if (durationMs <= 0L) return max(0L, positionMs)
        return positionMs.coerceIn(0L, durationMs)
    }

    @JvmStatic
    fun formatProgressText(positionMs: Long, durationMs: Long): String {
        val safeDuration = max(0L, durationMs)
        val safePos = clampPositionMs(positionMs, safeDuration)
        return "${formatDurationMs(safePos)} / ${formatDurationMs(safeDuration)}"
    }

    @JvmStatic
    fun computeFittedVideoSize(
        videoW: Int,
        videoH: Int,
        containerW: Int,
        containerH: Int
    ): FittedSize {
        if (containerW <= 0 || containerH <= 0) {
            return FittedSize(0, 0)
        }
        if (videoW <= 0 || videoH <= 0) {
            return FittedSize(containerW, containerH)
        }
        val videoAspect = videoW.toDouble() / videoH.toDouble()
        val containerAspect = containerW.toDouble() / containerH.toDouble()
        return if (videoAspect >= containerAspect) {
            val fittedH = (containerW.toDouble() / videoAspect).roundToInt()
            FittedSize(containerW, min(containerH, max(1, fittedH)))
        } else {
            val fittedW = (containerH.toDouble() * videoAspect).roundToInt()
            FittedSize(min(containerW, max(1, fittedW)), containerH)
        }
    }

    @JvmStatic
    fun positionToSeekProgress(
        positionMs: Long,
        durationMs: Long,
        maxProgress: Int = DEFAULT_SEEK_MAX
    ): Int {
        if (durationMs <= 0L || maxProgress <= 0) return 0
        val clamped = clampPositionMs(positionMs, durationMs)
        val ratio = clamped.toDouble() / durationMs.toDouble()
        return (ratio * maxProgress.toDouble()).roundToInt().coerceIn(0, maxProgress)
    }

    @JvmStatic
    fun seekProgressToPositionMs(
        progress: Int,
        durationMs: Long,
        maxProgress: Int = DEFAULT_SEEK_MAX
    ): Long {
        if (durationMs <= 0L || maxProgress <= 0) return 0L
        val clamped = progress.coerceIn(0, maxProgress)
        val ratio = clamped.toDouble() / maxProgress.toDouble()
        return (ratio * durationMs.toDouble()).roundToLong().coerceIn(0L, durationMs)
    }

    @JvmStatic
    fun resolvePlayButtonLabel(isPlaying: Boolean, isCompleted: Boolean): String {
        return when {
            isPlaying -> "暂停"
            isCompleted -> "重播"
            else -> "播放"
        }
    }

    @JvmStatic
    fun formatPlaybackErrorMessage(what: Int, extra: Int): String {
        val detail = when {
            extra == -1010 -> "（编码格式不受当前设备支持）"
            extra == -1007 -> "（视频文件封装异常或已损坏）"
            extra == -1004 -> "（读取本地视频文件失败）"
            extra == -110 -> "（解码准备超时）"
            what == 100 -> "（系统媒体服务异常）"
            else -> ""
        }
        return "当前设备暂不支持直接解码该视频${detail}，请点击下方用其他应用打开"
    }
}
