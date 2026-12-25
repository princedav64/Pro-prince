package com.proprince.proxy

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

object TrafficStats {
    private val totalRx = AtomicLong(0L)
    private val totalTx = AtomicLong(0L)
    private var prevRx = 0L
    private var prevTx = 0L

    private val activeConns = AtomicInteger(0)

    @Volatile
    var rxBytesPerSec: Long = 0L
        private set

    @Volatile
    var txBytesPerSec: Long = 0L
        private set

    @Volatile
    var sessionStartMs: Long = 0L
        private set

    private val logLock = Any()
    private val logs = ArrayDeque<String>(30)
    private const val MAX_LOGS = 25

    fun onSessionStart() {
        sessionStartMs = System.currentTimeMillis()
        prevRx = totalRx.get()
        prevTx = totalTx.get()
        rxBytesPerSec = 0L
        txBytesPerSec = 0L
    }

    fun onSessionStop() {
        rxBytesPerSec = 0L
        txBytesPerSec = 0L
        activeConns.set(0)
        sessionStartMs = 0L
    }

    fun resetCounters() {
        totalRx.set(0L)
        totalTx.set(0L)
        prevRx = 0L
        prevTx = 0L
        rxBytesPerSec = 0L
        txBytesPerSec = 0L
        if (sessionStartMs > 0L) {
            sessionStartMs = System.currentTimeMillis()
        }
    }

    fun addRx(bytes: Long) {
        if (bytes > 0) totalRx.addAndGet(bytes)
    }

    fun addTx(bytes: Long) {
        if (bytes > 0) totalTx.addAndGet(bytes)
    }

    fun incConnections() {
        activeConns.incrementAndGet()
    }

    fun decConnections() {
        val current = activeConns.decrementAndGet()
        if (current < 0) activeConns.set(0)
    }

    fun getTotalRx(): Long = totalRx.get()
    fun getTotalTx(): Long = totalTx.get()
    fun getActiveConnections(): Int = activeConns.get().coerceAtLeast(0)

    fun sampleOneSecond() {
        val curRx = totalRx.get()
        val curTx = totalTx.get()
        rxBytesPerSec = (curRx - prevRx).coerceAtLeast(0L)
        txBytesPerSec = (curTx - prevTx).coerceAtLeast(0L)
        prevRx = curRx
        prevTx = curTx
    }

    fun getUptimeMs(): Long {
        val start = sessionStartMs
        return if (start > 0L) (System.currentTimeMillis() - start).coerceAtLeast(0L) else 0L
    }

    fun addLog(entry: String) {
        val time = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        synchronized(logLock) {
            if (logs.size >= MAX_LOGS) {
                logs.removeLast()
            }
            logs.addFirst("[$time] $entry")
        }
    }

    fun getLogsText(): String {
        synchronized(logLock) {
            if (logs.isEmpty()) return "Waiting for traffic..."
            return logs.joinToString("\n")
        }
    }

    fun clearLogs() {
        synchronized(logLock) {
            logs.clear()
        }
    }

    fun formatBytes(bytes: Long): String {
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        return when {
            bytes >= gb -> String.format(Locale.US, "%.2f GB", bytes / gb)
            bytes >= mb -> String.format(Locale.US, "%.2f MB", bytes / mb)
            bytes >= kb -> String.format(Locale.US, "%.1f KB", bytes / kb)
            else -> "$bytes B"
        }
    }

    fun formatSpeed(bytesPerSec: Long): String = "${formatBytes(bytesPerSec)}/s"

    fun formatDuration(ms: Long): String {
        val totalSec = ms / 1000
        val hours = totalSec / 3600
        val minutes = (totalSec % 3600) / 60
        val seconds = totalSec % 60
        return String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
    }
}
