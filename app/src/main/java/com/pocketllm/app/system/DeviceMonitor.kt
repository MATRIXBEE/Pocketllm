package com.pocketllm.app.system

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.os.StatFs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

data class MemorySnapshot(
    val availableBytes: Long,
    val totalBytes: Long,
    val lowMemory: Boolean,
    val processRssBytes: Long?,
)

data class StorageSnapshot(val availableBytes: Long, val totalBytes: Long)

/** Real device measurements only. Values that the OS does not expose are reported as null. */
class DeviceMonitor(private val context: Context) {

    private val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager

    private val _thermal = MutableStateFlow(currentThermalStatus())
    val thermalStatus: StateFlow<Int> = _thermal.asStateFlow()

    init {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            powerManager.addThermalStatusListener(context.mainExecutor) { status -> _thermal.value = status }
        }
    }

    fun memory(): MemorySnapshot {
        val info = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(info)
        return MemorySnapshot(info.availMem, info.totalMem, info.lowMemory, processRssBytes())
    }

    fun storage(dir: File = context.filesDir): StorageSnapshot {
        val fs = StatFs(dir.absolutePath)
        return StorageSnapshot(fs.availableBytes, fs.totalBytes)
    }

    fun currentThermalStatus(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) powerManager.currentThermalStatus else THERMAL_UNKNOWN

    val cpuCores: Int get() = Runtime.getRuntime().availableProcessors()

    val deviceName: String get() = "${Build.MANUFACTURER} ${Build.MODEL}".trim()

    companion object {
        const val THERMAL_UNKNOWN = -1

        /** PowerManager.THERMAL_STATUS_SEVERE: the OS has started throttling heavily. */
        const val THERMAL_SEVERE = 3

        fun thermalLabel(status: Int): String = when (status) {
            0 -> "Normal"
            1 -> "Light"
            2 -> "Moderate"
            3 -> "Severe"
            4 -> "Critical"
            5 -> "Emergency"
            6 -> "Shutdown"
            else -> "Unknown"
        }

        /** Resident set size of this process, from /proc/self/status (VmRSS, in kB). */
        fun processRssBytes(): Long? = try {
            parseVmRss(File("/proc/self/status").readText())
        } catch (_: Exception) {
            null
        }

        fun parseVmRss(status: String): Long? = status.lineSequence()
            .firstOrNull { it.startsWith("VmRSS:") }
            ?.removePrefix("VmRSS:")?.trim()?.split(Regex("\\s+"))?.firstOrNull()
            ?.toLongOrNull()?.times(1024)
    }
}
