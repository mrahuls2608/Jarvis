package com.jarvis.drive

import android.content.Context

/**
 * Lite build: no offline voice engine inside the app. Jarvis uses the phone's own
 * speech recogniser instead (DrivingService falls back to it when this "fails").
 */
class CommandListener(
    @Suppress("UNUSED_PARAMETER") context: Context,
    @Suppress("UNUSED_PARAMETER") onCommand: (String) -> Unit,
    @Suppress("UNUSED_PARAMETER") onLevel: (Boolean) -> Unit,
) {
    val isReady get() = false
    fun prepare(onReady: () -> Unit, onFailed: (String) -> Unit) = onFailed("lite build")
    fun start() {}
    fun pause() {}
    fun release() {}
    fun destroy() {}
}
