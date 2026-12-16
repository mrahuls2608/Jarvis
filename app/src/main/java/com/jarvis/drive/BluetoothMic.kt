package com.jarvis.drive

import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build

/**
 * Listens through a Bluetooth mic (car kit, earphones) instead of the phone's own mic.
 *
 * Android only takes sound from a Bluetooth mic over the "hands-free" (call) link, so
 * while this is on, the car or earphones switch to that link. On many cars music then
 * sounds like a phone call (lower quality). Turn "Use Bluetooth mic" off to avoid that.
 */
class BluetoothMic(private val audio: AudioManager) {

    /** True while sound is being taken from a Bluetooth mic. */
    var active = false
        private set

    /** Bluetooth mic connected right now? */
    fun available(): Boolean = if (Build.VERSION.SDK_INT >= 31) {
        audio.availableCommunicationDevices.any { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO }
    } else {
        audio.getDevices(AudioManager.GET_DEVICES_INPUTS).any { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO }
    }

    /** Switches listening to the Bluetooth mic. Returns true if it changed something. */
    fun connect(): Boolean {
        if (Build.VERSION.SDK_INT >= 31) {
            val bt = audio.availableCommunicationDevices
                .firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO } ?: return false.also { active = false }
            if (audio.communicationDevice?.id == bt.id) { active = true; return false }
            active = try { audio.setCommunicationDevice(bt) } catch (e: Exception) { false }
            return active
        }
        if (!available()) { active = false; return false }
        if (active && audio.isBluetoothScoOn) return false
        @Suppress("DEPRECATION")
        try {
            audio.startBluetoothSco()
            audio.isBluetoothScoOn = true
            active = true
        } catch (e: Exception) {
            active = false
        }
        return active
    }

    /** Back to normal (phone mic, music in full quality). */
    fun disconnect() {
        if (!active) return
        active = false
        try {
            if (Build.VERSION.SDK_INT >= 31) {
                audio.clearCommunicationDevice()
            } else {
                @Suppress("DEPRECATION")
                audio.isBluetoothScoOn = false
                @Suppress("DEPRECATION")
                audio.stopBluetoothSco()
            }
        } catch (e: Exception) {
        }
    }
}
