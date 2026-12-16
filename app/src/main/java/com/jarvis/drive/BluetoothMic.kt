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

    /** The Bluetooth device we already asked for, so we ask only once. */
    private var requestedId: Int? = null

    /** Bluetooth mic connected right now? */
    fun available(): Boolean = scoDevice() != null

    private fun scoDevice(): AudioDeviceInfo? = if (Build.VERSION.SDK_INT >= 31) {
        audio.availableCommunicationDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO }
    } else {
        audio.getDevices(AudioManager.GET_DEVICES_INPUTS).firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO }
    }

    /**
     * Switches listening to the Bluetooth mic if one is connected, or back to the phone mic
     * if it went away. Returns true only when the mic actually changed (so listening restarts once).
     */
    fun connect(): Boolean {
        val bt = scoDevice()
        if (bt == null) {
            val was = active
            disconnect()
            return was
        }
        if (requestedId == bt.id) return false
        requestedId = bt.id
        active = try {
            // Hands-free mode: many phones only open the Bluetooth mic in this mode.
            audio.mode = AudioManager.MODE_IN_COMMUNICATION
            if (Build.VERSION.SDK_INT >= 31) {
                audio.setCommunicationDevice(bt)
            } else {
                @Suppress("DEPRECATION") audio.startBluetoothSco()
                @Suppress("DEPRECATION") audio.isBluetoothScoOn = true
                true
            }
        } catch (e: Exception) {
            false
        }
        if (!active) audio.mode = AudioManager.MODE_NORMAL
        return active
    }

    /** Back to normal (phone mic, music in full quality). */
    fun disconnect() {
        requestedId = null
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
            audio.mode = AudioManager.MODE_NORMAL
        } catch (e: Exception) {
        }
    }
}
