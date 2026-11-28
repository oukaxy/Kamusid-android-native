package com.example.util

import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

object TimeLockManager {

    /**
     * Attempts to fetch trusted network time via HTTP Date header from Google's lightweight 204 server.
     * Returns server epoch millis if online, or null if offline.
     */
    suspend fun fetchTrustedNetworkTime(): Long? = withContext(Dispatchers.IO) {
        try {
            val url = URL("https://clients3.google.com/generate_204")
            val connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "HEAD"
                connectTimeout = 2500
                readTimeout = 2500
                useCaches = false
                instanceFollowRedirects = false
            }
            connection.connect()
            val serverDateStr = connection.getHeaderField("Date")
            connection.disconnect()

            if (!serverDateStr.isNullOrBlank()) {
                val format = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss z", Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("GMT")
                }
                format.parse(serverDateStr)?.time
            } else {
                null
            }
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Computes elapsed real time safely without trusting user-manipulated system date/time.
     * 
     * @param lastBootTime elapsedRealtime() from last check
     * @param lastWallTime currentTimeMillis() from last check
     * @param networkTime Optional verified network time
     * @return Pair of (elapsedMillisToDeduct, isDeviceRebooted)
     */
    fun computeSecureElapsed(
        lastBootTime: Long,
        lastWallTime: Long,
        networkTime: Long? = null
    ): Pair<Long, Boolean> {
        val currentBoot = SystemClock.elapsedRealtime()
        val currentWall = System.currentTimeMillis()

        // Case 1: Same boot session (Device has NOT been restarted)
        if (currentBoot >= lastBootTime && lastBootTime > 0) {
            val monotonicElapsed = (currentBoot - lastBootTime).coerceAtLeast(0L)
            // Even if user moved system date forward 10 years, monotonicElapsed only reflects actual device uptime!
            return Pair(monotonicElapsed, false)
        }

        // Case 2: Device was rebooted (currentBoot < lastBootTime or initial boot)
        val isRebooted = true

        // If we have verified network time, compute exact elapsed wall time
        if (networkTime != null && networkTime >= lastWallTime) {
            val verifiedDelta = (networkTime - lastWallTime).coerceAtLeast(0L)
            return Pair(verifiedDelta, isRebooted)
        }

        // If offline and rebooted:
        // Only credit verified device uptime since the reboot (currentBoot).
        // Do NOT trust offline forward date jumps in system settings!
        val safeElapsed = currentBoot.coerceAtLeast(0L)
        return Pair(safeElapsed, isRebooted)
    }
}
