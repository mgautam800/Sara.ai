package com.example.diagnostics

import kotlin.math.roundToInt

data class MemoryUsageSnapshot(
    val usedMb: Int,
    val totalMb: Int,
    val maxMb: Int,
    val usagePercent: Int,
)

class SaraPerformanceMonitor {
    fun readMemorySnapshot(): MemoryUsageSnapshot {
        val runtime = Runtime.getRuntime()
        val usedBytes = (runtime.totalMemory() - runtime.freeMemory()).coerceAtLeast(0L)
        val totalBytes = runtime.totalMemory().coerceAtLeast(1L)
        val maxBytes = runtime.maxMemory().coerceAtLeast(totalBytes)
        val usedMb = (usedBytes / (1024.0 * 1024.0)).roundToInt()
        val totalMb = (totalBytes / (1024.0 * 1024.0)).roundToInt()
        val maxMb = (maxBytes / (1024.0 * 1024.0)).roundToInt()
        val percent = ((usedBytes.toDouble() / maxBytes.toDouble()) * 100.0).roundToInt().coerceIn(0, 100)
        return MemoryUsageSnapshot(
            usedMb = usedMb,
            totalMb = totalMb,
            maxMb = maxMb,
            usagePercent = percent,
        )
    }
}
