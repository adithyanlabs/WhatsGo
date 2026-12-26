package com.whatsgo.app.data.media

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import com.whatsgo.app.core.call.CallManager

@OptIn(UnstableApi::class)
internal class VoiceNotePlayback(context: Context) : SensorEventListener {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val sensors = context.getSystemService(SensorManager::class.java)
    private val power = context.getSystemService(PowerManager::class.java)
    private val proximity = sensors?.getDefaultSensor(Sensor.TYPE_PROXIMITY)
    private val main = Handler(Looper.getMainLooper())

    // Media3 creates the track on its playback thread. Read the actual route before blanking
    // the screen, since Android treats a preferred output as a request.
    @Volatile private var track: AudioTrack? = null
    private val renderers = object : DefaultRenderersFactory(context) {
        override fun buildAudioSink(
            context: Context,
            enableFloatOutput: Boolean,
            enableAudioTrackPlaybackParams: Boolean
        ): AudioSink = DefaultAudioSink.Builder(context)
            .setEnableFloatOutput(enableFloatOutput)
            .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
            .setAudioTrackProvider { config, attributes, sessionId ->
                DefaultAudioSink.AudioTrackProvider.DEFAULT.getAudioTrack(config, attributes, sessionId)
                    .also { track = it }
            }
            .build()
    }
    val player: ExoPlayer = ExoPlayer.Builder(context, renderers)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(), true)
        .setHandleAudioBecomingNoisy(true)
        .build()

    var pendingSeekFraction: Float? = null
    private var listening = false
    private var near = false
    private var preferredEarpiece: AudioDeviceInfo? = null
    private var wakeLock: PowerManager.WakeLock? = null

    private val devices = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = updateRoute()
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = updateRoute()
    }

    private val monitor = object : Runnable {
        override fun run() {
            if (callHasAudio(audio)) {
                player.pause()
                return
            }
            updateScreen()
            main.postDelayed(this, 100L)
        }
    }

    init {
        player.addListener(object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                main.removeCallbacks(monitor)
                val state = player.playbackState
                if (!player.playWhenReady || state == Player.STATE_IDLE || state == Player.STATE_ENDED) {
                    stopSensing()
                    return
                }
                if (callHasAudio(audio) || player.playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE) {
                    // Even a transient interruption requires an explicit resume.
                    stopSensing()
                    player.pause()
                    return
                }
                if (player.isPlaying) startSensing()
                updateScreen()
                main.postDelayed(monitor, 100L)
            }
        })
    }

    fun canStart(): Boolean = !callHasAudio(audio)

    fun play() {
        if (canStart()) player.play()
    }

    private fun startSensing() {
        if (listening || proximity == null || audio == null) return
        listening = sensors?.registerListener(this, proximity, SensorManager.SENSOR_DELAY_NORMAL, main) == true
        if (listening) audio.registerAudioDeviceCallback(devices, main)
    }

    private fun stopSensing() {
        if (!listening) return
        listening = false
        near = false
        sensors?.unregisterListener(this)
        audio?.unregisterAudioDeviceCallback(devices)
        setEarpiece(null)
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (!listening) return
        val distance = event.values.firstOrNull() ?: return
        val isNear = distance >= 0f && distance < event.sensor.maximumRange && distance <= 5f
        if (isNear == near) return
        near = isNear
        updateRoute()
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit

    private fun updateRoute() {
        if (!listening) return
        if (!near || callHasAudio(audio)) {
            setEarpiece(null)
            return
        }
        val outputs = audio?.getDevices(AudioManager.GET_DEVICES_OUTPUTS).orEmpty()
        val routedType = track?.routedDevice?.type
        val onPhone = routedType == null || routedType == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER ||
            routedType == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE || routedType == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
        val earpiece = if (onPhone && outputs.none { it.type in HEADSET_OUTPUTS }) {
            outputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }
        } else null
        setEarpiece(earpiece)
    }

    private fun setEarpiece(device: AudioDeviceInfo?) {
        if (device?.id != preferredEarpiece?.id) {
            preferredEarpiece = device
            // Null restores Android's media routing, including any newly connected headset.
            player.setPreferredAudioDevice(device)
        }
        updateScreen()
    }

    private fun updateScreen() {
        val earpiece = preferredEarpiece
        if (earpiece != null && player.isPlaying && track?.routedDevice?.id == earpiece.id) {
            if (wakeLock == null && power?.isWakeLockLevelSupported(PROXIMITY_LOCK) == true) {
                wakeLock = power.newWakeLock(PROXIMITY_LOCK, "WhatsGo:VoiceNoteProximity")
                    .apply { setReferenceCounted(false) }
            }
            wakeLock?.let { if (!it.isHeld) it.acquire() }
        } else {
            wakeLock?.let { if (it.isHeld) it.release() }
        }
    }

    fun release() {
        main.removeCallbacks(monitor)
        stopSensing()
        player.release()
        track = null
    }

    companion object {
        private const val PROXIMITY_LOCK = PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK
        private val HEADSET_OUTPUTS = setOf(
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_ACCESSORY, AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
            AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER,
            AudioDeviceInfo.TYPE_BLE_BROADCAST, AudioDeviceInfo.TYPE_HEARING_AID
        )

        fun callHasAudio(audio: AudioManager?): Boolean =
            CallManager.state.value?.isTerminal == false ||
                (audio != null && audio.mode != AudioManager.MODE_NORMAL)
    }
}
