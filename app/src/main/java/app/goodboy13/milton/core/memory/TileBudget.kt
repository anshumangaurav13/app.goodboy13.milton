package app.goodboy13.milton.core.memory

import android.app.ActivityManager
import android.content.Context
import app.goodboy13.milton.core.constants.CanvasConstants

/** One RGBA8 slice costs 1 MiB. Reserve space for the viewport, history and other apps. */
internal object TileBudget {
    fun forDevice(context: Context): Int {
        val service = context.getSystemService(ActivityManager::class.java) ?: return 128
        val info = ActivityManager.MemoryInfo()
        service.getMemoryInfo(info)
        return slices(info.totalMem, service.isLowRamDevice || info.lowMemory)
    }

    fun slices(physicalBytes: Long, lowMemory: Boolean): Int {
        if (lowMemory) return 96
        val share = physicalBytes / 32 / CanvasConstants.TILE_BYTE_SIZE
        return (share / 32 * 32).coerceIn(128, 384).toInt()
    }
}
