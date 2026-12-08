package com.pocketllm.app.downloads

/** Exponentially smoothed transfer-rate meter. Feed it cumulative byte counts. */
class SpeedMeter(private val smoothing: Double = 0.3) {
    private var lastBytes = -1L
    private var lastTimeMs = 0L
    var bytesPerSecond: Double = 0.0
        private set

    fun update(totalBytes: Long, nowMs: Long): Double {
        if (lastBytes < 0) {
            lastBytes = totalBytes; lastTimeMs = nowMs
            return bytesPerSecond
        }
        val dt = nowMs - lastTimeMs
        if (dt < 250) return bytesPerSecond
        val instant = (totalBytes - lastBytes) * 1000.0 / dt
        bytesPerSecond = if (bytesPerSecond == 0.0) instant else smoothing * instant + (1 - smoothing) * bytesPerSecond
        lastBytes = totalBytes; lastTimeMs = nowMs
        return bytesPerSecond
    }

    fun etaSeconds(remainingBytes: Long): Long =
        if (bytesPerSecond <= 1.0) -1 else (remainingBytes / bytesPerSecond).toLong()
}

object HfHeaders {
    private val sha256 = Regex("^[0-9a-fA-F]{64}$")

    /**
     * Hugging Face returns the LFS object's SHA-256 in X-Linked-Etag (quoted, sometimes
     * weak-prefixed). Returns the lowercase hex digest or null if it is not a SHA-256.
     */
    fun sha256FromEtag(value: String?): String? {
        val v = value?.trim()?.removePrefix("W/")?.trim('"')?.trim() ?: return null
        return if (sha256.matches(v)) v.lowercase() else null
    }

    /** Parses "bytes 100-199/1000" and returns the total (1000), or null. */
    fun totalFromContentRange(value: String?): Long? =
        value?.substringAfterLast('/')?.trim()?.toLongOrNull()
}

object StorageMath {
    /** Space kept free for the OS and the app after a download completes. */
    const val SAFETY_MARGIN_BYTES: Long = 500L * 1024 * 1024

    fun hasRoom(availableBytes: Long, remainingBytes: Long): Boolean =
        availableBytes - remainingBytes >= SAFETY_MARGIN_BYTES
}
