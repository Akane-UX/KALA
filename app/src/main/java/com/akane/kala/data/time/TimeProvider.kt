package com.akane.kala.data.time

import android.os.SystemClock

interface TimeProvider {
    fun currentWallMs(): Long
    fun elapsedRealtimeMs(): Long
}

class SystemTimeProvider : TimeProvider {
    override fun currentWallMs(): Long = System.currentTimeMillis()
    override fun elapsedRealtimeMs(): Long = SystemClock.elapsedRealtime()
}
