package com.whatsgo.app.data.media

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioManager
import android.media.AudioDeviceInfo
import android.os.Build
import android.os.PowerManager

/**
 * Whether a proximity reading means "the phone is held to the ear". Phones report either only two
 * values (0 and the sensor's range) or a distance in centimetres, so both must read as near.
 */
internal fun isProximityNear(value: Float, maxRange: Float): Boolean =
    value < maxRange && value < NEAR_LIMIT_CM

private const val NEAR_LIMIT_CM = 5f

/**
 * Stand-in for phones that expose no proximity sensor but only an ambient-light one (some
 * "virtual proximity" designs). Covering the top of the screen makes the light fall away at once,
 * so a sharp drop from a lit room counts as near. A dark room never reads as near, which means a
 * phone that has nothing better simply keeps playing on the speaker.
 */
internal class LightProximity {
    private var baseline = 0f
    private var near = false

    fun reset() {
        baseline = 0f
        near = false
    }

    /** Feeds one lux reading and says whether the phone now looks covered. */
    fun update(lux: Float): Boolean {
        if (!near) {
            baseline = if (baseline == 0f) lux else baseline * 0.8f + lux * 0.2f
            if (baseline >= LIT_ROOM_LUX && lux <= maxOf(1f, baseline * 0.05f)) near = true
        } else if (lux >= baseline * 0.5f) {
            near = false
        }
        return near
    }

    private companion object {
        const val LIT_ROOM_LUX = 10f
    }
}

/**
 * Watches the proximity sensor while a voice note plays, keeps the screen off when the phone is at
 * the ear, and moves the sound to the earpiece. [onNearChanged] is told each time the phone is
 * raised to or lowered from the ear.
 */
internal class VoiceEarpiece(context: Context, private val onNearChanged: (near: Boolean) -> Unit) :
    SensorEventListener {
    private val app = context.applicationContext
    private val sensors = app.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val am = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val pm = app.getSystemService(Context.POWER_SERVICE) as PowerManager

    private var wakeLock: PowerManager.WakeLock? = null
    private val light = LightProximity()
    private var active = false
    private var usingLight = false
    private var near = false
    private var maxRange = 5f
    private var routed = false
    private var previousMode = AudioManager.MODE_NORMAL

    fun start() {
        if (active) return
        val proximity = sensors.getDefaultSensor(Sensor.TYPE_PROXIMITY)
        val sensor = proximity ?: sensors.getDefaultSensor(Sensor.TYPE_LIGHT) ?: return
        usingLight = proximity == null
        maxRange = sensor.maximumRange
        near = false
        light.reset()
        active = true
        acquireWakeLock()
        val registered = runCatching {
            sensors.registerListener(this, sensor, SensorManager.SENSOR_DELAY_NORMAL)
        }.getOrDefault(false)
        if (!registered) stop()
    }

    fun stop() {
        if (!active) return
        active = false
        runCatching { sensors.unregisterListener(this) }
        releaseWakeLock()
        near = false
        releaseRoute()
    }

    /**
     * Sends the sound to the earpiece. Refuses (false) when a headset already keeps it private or
     * a call owns the audio, so a voice note never takes the audio away from a call.
     */
    fun routeToEarpiece(): Boolean {
        if (routed) return true
        if (privateOutputPresent()) return false
        if (am.mode == AudioManager.MODE_IN_CALL || am.mode == AudioManager.MODE_IN_COMMUNICATION) return false
        return runCatching {
            previousMode = am.mode
            am.mode = AudioManager.MODE_IN_COMMUNICATION
            if (Build.VERSION.SDK_INT >= 31) {
                am.availableCommunicationDevices
                    .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }
                    ?.let { am.setCommunicationDevice(it) }
            } else {
                @Suppress("DEPRECATION")
                am.isSpeakerphoneOn = false
            }
            routed = true
            true
        }.getOrDefault(false)
    }

    fun releaseRoute() {
        if (!routed) return
        routed = false
        runCatching {
            if (Build.VERSION.SDK_INT >= 31) am.clearCommunicationDevice()
            am.mode = previousMode
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (!active || event.values.isEmpty()) return
        val value = event.values[0]
        val nowNear = if (usingLight) light.update(value) else isProximityNear(value, maxRange)
        if (nowNear == near) return
        near = nowNear
        onNearChanged(nowNear)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun privateOutputPresent(): Boolean =
        am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.type in PRIVATE_OUTPUTS }

    private fun acquireWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) return
            if (!pm.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) return
            wakeLock = pm.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "WhatsGo:VoiceProximity")
                .apply {
                    setReferenceCounted(false)
                    acquire(10 * 60 * 1000L)
                }
        }
    }

    private fun releaseWakeLock() {
        runCatching { wakeLock?.let { if (it.isHeld) it.release() } }
        wakeLock = null
    }

    private companion object {
        /** Outputs that already keep a voice note private, so that the earpiece is not needed. */
        val PRIVATE_OUTPUTS = setOf(
            AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
            26, // TYPE_BLE_HEADSET
            23  // TYPE_HEARING_AID
        )
    }
}
