package com.example.sensory

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.isActive
import kotlin.math.abs
import kotlin.math.sqrt

data class VolumeKeySignal(
    val eventId: Long = System.nanoTime(),
    val isVolumeDown: Boolean,
    val isVolumeZero: Boolean
)

/**
 * Lightweight in-process bus for physical volume key presses captured by MainActivity
 * without intercepting or altering Android's native volume behavior.
 */
object HardwareEventBus {
    private val _volumeEvents = MutableSharedFlow<VolumeKeySignal>(extraBufferCapacity = 4)
    val volumeEvents = _volumeEvents.asSharedFlow()

    fun notifyVolumeKey(isVolumeDown: Boolean, isVolumeZero: Boolean) {
        _volumeEvents.tryEmit(
            VolumeKeySignal(
                isVolumeDown = isVolumeDown,
                isVolumeZero = isVolumeZero
            )
        )
    }
}

data class DeviceSensorState(
    val tiltX: Float = 0f,
    val tiltY: Float = 0f,
    val shakeIntensity: Float = 0f,
    val shakeEventId: Long = 0L,
    val isCharging: Boolean = false,
    val batteryPercent: Int = 85,
    val batteryTempC: Float = 27.0f,
    val ambientDarkness: Float = 0f,
    val hasLightSensor: Boolean = false,
    val isMusicActive: Boolean = false,
    val hasExternalAudioOutput: Boolean = false,
    val audioConnectedEventId: Long = 0L,
    val isMannerMode: Boolean = false,
    val volumeKeyEventId: Long = 0L,
    val isVolumeMuted: Boolean = false
)

@Composable
fun rememberDeviceEnvironmentState(): State<DeviceSensorState> {
    val context = LocalContext.current.applicationContext
    val lifecycleOwner = LocalLifecycleOwner.current
    val state = remember { mutableStateOf(readInitialDeviceState(context)) }

    // Collect foreground physical volume button signals from MainActivity
    LaunchedEffect(Unit) {
        HardwareEventBus.volumeEvents.collect { signal ->
            val cur = state.value
            state.value = cur.copy(
                volumeKeyEventId = cur.volumeKeyEventId + 1L,
                isVolumeMuted = signal.isVolumeZero
            )
        }
    }

    // Lightweight foreground-only check for external music playback (zero polling in background)
    LaunchedEffect(context, lifecycleOwner) {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        while (isActive) {
            if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && audioManager != null) {
                val active = isExternalMusicPlaying(audioManager)
                val cur = state.value
                if (cur.isMusicActive != active) {
                    state.value = cur.copy(isMusicActive = active)
                }
            }
            delay(1_600L)
        }
    }

    DisposableEffect(context, lifecycleOwner) {
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val accelerometer = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val lightSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_LIGHT)

        if (lightSensor != null && !state.value.hasLightSensor) {
            state.value = state.value.copy(hasLightSensor = true)
        }

        var filteredX = 0f
        var filteredY = 0f
        var targetDarkness = 0f
        var filteredDarkness = 0f
        var lastDarkStepMs = System.currentTimeMillis()
        var lastShakeAtMs = 0L
        var lastEmitAtMs = 0L

        fun stepFilteredDarkness(nowMs: Long): Float {
            val dtSec = ((nowMs - lastDarkStepMs).coerceIn(1L, 1_000L)) / 1000f
            lastDarkStepMs = nowMs
            // ~2.5s gentle time constant so brief hand shadows never cause abrupt shifts
            val alpha = (dtSec / 2.5f).coerceIn(0.01f, 0.25f)
            filteredDarkness += (targetDarkness - filteredDarkness) * alpha
            if (abs(targetDarkness - filteredDarkness) < 0.002f) {
                filteredDarkness = targetDarkness
            }
            return filteredDarkness.coerceIn(0f, 1f)
        }

        val sensorListener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val nowMs = System.currentTimeMillis()
                if (event.sensor.type == Sensor.TYPE_LIGHT) {
                    val lux = event.values.firstOrNull()?.coerceAtLeast(0f) ?: return
                    // Start ramping gently only below ~14 lux so daytime slightly dim rooms stay crisp
                    val normDark = ((14f - lux).coerceIn(0f, 14f) / 14f)
                    targetDarkness = normDark * normDark
                    val smoothedDark = stepFilteredDarkness(nowMs)
                    val cur = state.value
                    if (abs(cur.ambientDarkness - smoothedDark) > 0.006f) {
                        state.value = cur.copy(
                            ambientDarkness = smoothedDark,
                            hasLightSensor = true
                        )
                    }
                    return
                }

                if (event.sensor.type != Sensor.TYPE_ACCELEROMETER) return
                val ax = event.values[0]
                val ay = event.values[1]
                val az = event.values[2]

                // Screen-relative tilt: tilting phone right makes ax negative, so invert for natural roll.
                val targetTiltX = (-ax / 6.2f).coerceIn(-1f, 1f)
                // Comfortable handheld portrait angle centers around ay ≈ 4.8 m/s²
                val targetTiltY = ((ay - 4.8f) / 6.2f).coerceIn(-1f, 1f)

                filteredX += (targetTiltX - filteredX) * 0.14f
                filteredY += (targetTiltY - filteredY) * 0.14f

                val totalAccel = sqrt(ax * ax + ay * ay + az * az)
                val linearDelta = abs(totalAccel - SensorManager.GRAVITY_EARTH)
                val smoothedDark = if (lightSensor != null) stepFilteredDarkness(nowMs) else 0f

                val isBriskShake = linearDelta > 7.4f && (nowMs - lastShakeAtMs) >= 1_050L
                if (isBriskShake) {
                    lastShakeAtMs = nowMs
                    lastEmitAtMs = nowMs
                    val intensity = ((linearDelta - 6.0f) / 9.0f).coerceIn(0.45f, 1f)
                    state.value = state.value.copy(
                        tiltX = filteredX,
                        tiltY = filteredY,
                        shakeIntensity = intensity,
                        shakeEventId = state.value.shakeEventId + 1L,
                        ambientDarkness = smoothedDark
                    )
                } else if (nowMs - lastEmitAtMs >= 32L) {
                    lastEmitAtMs = nowMs
                    val decayedShake = (state.value.shakeIntensity * 0.86f).let { if (it < 0.02f) 0f else it }
                    val cur = state.value
                    if (abs(cur.tiltX - filteredX) > 0.008f ||
                        abs(cur.tiltY - filteredY) > 0.008f ||
                        abs(cur.ambientDarkness - smoothedDark) > 0.006f ||
                        cur.shakeIntensity != decayedShake
                    ) {
                        state.value = cur.copy(
                            tiltX = filteredX,
                            tiltY = filteredY,
                            shakeIntensity = decayedShake,
                            ambientDarkness = smoothedDark
                        )
                    }
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        val batteryReceiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent == null) return
                val info = extractBatterySnapshot(intent)
                val cur = state.value
                if (cur.isCharging != info.isCharging ||
                    cur.batteryPercent != info.percent ||
                    abs(cur.batteryTempC - info.tempC) >= 0.4f
                ) {
                    state.value = cur.copy(
                        isCharging = info.isCharging,
                        batteryPercent = info.percent,
                        batteryTempC = info.tempC
                    )
                }
            }
        }

        val ringerReceiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val am = audioManager ?: return
                val manner = isRingerMannerMode(am)
                val muted = isMediaVolumeZero(am)
                val cur = state.value
                if (cur.isMannerMode != manner || cur.isVolumeMuted != muted) {
                    state.value = cur.copy(
                        isMannerMode = manner,
                        isVolumeMuted = muted
                    )
                }
            }
        }

        // Track already-attached external outputs & ignore the brief registration burst
        // so built-in speakers or pre-connected devices never trigger a false bounce on launch,
        // while ensuring the very first real earphone/Bluetooth plug-in always fires cleanly.
        val mainHandler = Handler(Looper.getMainLooper())
        val knownExternalDeviceIds = mutableSetOf<Int>()
        var audioCallbackRegistered = false
        var audioCallbackRegisteredAtMs = 0L
        var lastAudioConnectEmitMs = 0L

        fun syncMusicActiveNow() {
            val am = audioManager ?: return
            val active = isExternalMusicPlaying(am)
            val extOut = hasExternalAudioOutputNow(am)
            val cur = state.value
            if (cur.isMusicActive != active || cur.hasExternalAudioOutput != extOut) {
                state.value = cur.copy(
                    isMusicActive = active,
                    hasExternalAudioOutput = extOut
                )
            }
        }

        val audioDeviceCallback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                val list = addedDevices ?: return
                val externalSinks = list.filter { it.isSink && isExternalAudioOutputDevice(it.type) }
                if (externalSinks.isEmpty()) return
                val nowMs = System.currentTimeMillis()
                if ((nowMs - audioCallbackRegisteredAtMs) < 450L) {
                    externalSinks.forEach { knownExternalDeviceIds.add(it.id) }
                    val extOut = audioManager?.let { hasExternalAudioOutputNow(it) } ?: false
                    val cur = state.value
                    if (cur.hasExternalAudioOutput != extOut) {
                        state.value = cur.copy(hasExternalAudioOutput = extOut)
                    }
                    return
                }
                var newlyConnected = false
                for (device in externalSinks) {
                    if (knownExternalDeviceIds.add(device.id)) {
                        newlyConnected = true
                    }
                }
                if (newlyConnected && (nowMs - lastAudioConnectEmitMs) >= 1_500L) {
                    lastAudioConnectEmitMs = nowMs
                    val musicNow = audioManager?.let { isExternalMusicPlaying(it) } ?: false
                    val extOut = audioManager?.let { hasExternalAudioOutputNow(it) } ?: true
                    val cur = state.value
                    state.value = cur.copy(
                        audioConnectedEventId = cur.audioConnectedEventId + 1L,
                        isMusicActive = musicNow,
                        hasExternalAudioOutput = extOut
                    )
                } else {
                    syncMusicActiveNow()
                }
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                val list = removedDevices ?: return
                for (device in list) {
                    knownExternalDeviceIds.remove(device.id)
                }
                syncMusicActiveNow()
                mainHandler.postDelayed({ syncMusicActiveNow() }, 250L)
            }
        }

        var playbackCallbackRegistered = false
        val playbackCallback: Any? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            object : AudioManager.AudioPlaybackCallback() {
                override fun onPlaybackConfigChanged(configs: MutableList<android.media.AudioPlaybackConfiguration>?) {
                    syncMusicActiveNow()
                    mainHandler.postDelayed({ syncMusicActiveNow() }, 220L)
                }
            }
        } else {
            null
        }

        var sensorRegistered = false
        fun registerForegroundHardware() {
            if (!sensorRegistered && sensorManager != null) {
                var registeredAny = false
                if (accelerometer != null) {
                    sensorManager.registerListener(
                        sensorListener,
                        accelerometer,
                        SensorManager.SENSOR_DELAY_GAME
                    )
                    registeredAny = true
                }
                if (lightSensor != null) {
                    sensorManager.registerListener(
                        sensorListener,
                        lightSensor,
                        SensorManager.SENSOR_DELAY_NORMAL
                    )
                    registeredAny = true
                }
                sensorRegistered = registeredAny
            }
            if (!audioCallbackRegistered && audioManager != null) {
                runCatching {
                    knownExternalDeviceIds.clear()
                    audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                        .filter { it.isSink && isExternalAudioOutputDevice(it.type) }
                        .forEach { knownExternalDeviceIds.add(it.id) }
                    audioCallbackRegisteredAtMs = System.currentTimeMillis()
                    audioManager.registerAudioDeviceCallback(audioDeviceCallback, mainHandler)
                    audioCallbackRegistered = true
                }
            }
            if (!playbackCallbackRegistered && audioManager != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val cb = playbackCallback as? AudioManager.AudioPlaybackCallback
                if (cb != null) {
                    runCatching {
                        audioManager.registerAudioPlaybackCallback(cb, mainHandler)
                        playbackCallbackRegistered = true
                    }
                }
            }
            if (audioManager != null) {
                val musicNow = isExternalMusicPlaying(audioManager)
                val extOutNow = hasExternalAudioOutputNow(audioManager)
                val mannerNow = isRingerMannerMode(audioManager)
                val mutedNow = isMediaVolumeZero(audioManager)
                val cur = state.value
                if (cur.isMusicActive != musicNow ||
                    cur.hasExternalAudioOutput != extOutNow ||
                    cur.isMannerMode != mannerNow ||
                    cur.isVolumeMuted != mutedNow
                ) {
                    state.value = cur.copy(
                        isMusicActive = musicNow,
                        hasExternalAudioOutput = extOutNow,
                        isMannerMode = mannerNow,
                        isVolumeMuted = mutedNow
                    )
                }
            }
        }

        fun unregisterForegroundHardware() {
            if (sensorRegistered && sensorManager != null) {
                sensorManager.unregisterListener(sensorListener)
                sensorRegistered = false
            }
            if (audioCallbackRegistered && audioManager != null) {
                runCatching { audioManager.unregisterAudioDeviceCallback(audioDeviceCallback) }
                audioCallbackRegistered = false
            }
            if (playbackCallbackRegistered && audioManager != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val cb = playbackCallback as? AudioManager.AudioPlaybackCallback
                if (cb != null) {
                    runCatching { audioManager.unregisterAudioPlaybackCallback(cb) }
                }
                playbackCallbackRegistered = false
            }
            mainHandler.removeCallbacksAndMessages(null)
        }

        var batteryReceiverRegistered = false
        var ringerReceiverRegistered = false
        runCatching {
            val stickyBattery = ContextCompat.registerReceiver(
                context,
                batteryReceiver,
                IntentFilter(Intent.ACTION_BATTERY_CHANGED),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            batteryReceiverRegistered = true
            if (stickyBattery != null) {
                val info = extractBatterySnapshot(stickyBattery)
                state.value = state.value.copy(
                    isCharging = info.isCharging,
                    batteryPercent = info.percent,
                    batteryTempC = info.tempC
                )
            }
        }
        runCatching {
            ContextCompat.registerReceiver(
                context,
                ringerReceiver,
                IntentFilter(AudioManager.RINGER_MODE_CHANGED_ACTION),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            ringerReceiverRegistered = true
        }

        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            registerForegroundHardware()
        }

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> registerForegroundHardware()
                Lifecycle.Event.ON_PAUSE -> unregisterForegroundHardware()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            unregisterForegroundHardware()
            if (batteryReceiverRegistered) {
                batteryReceiverRegistered = false
                runCatching { context.unregisterReceiver(batteryReceiver) }
            }
            if (ringerReceiverRegistered) {
                ringerReceiverRegistered = false
                runCatching { context.unregisterReceiver(ringerReceiver) }
            }
        }
    }

    return state
}

internal data class BatterySnapshot(
    val isCharging: Boolean,
    val percent: Int,
    val tempC: Float
)

internal fun extractBatterySnapshot(intent: Intent): BatterySnapshot {
    val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
    val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
    val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
        status == BatteryManager.BATTERY_STATUS_FULL ||
        plugged > 0
    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
    val percent = if (level >= 0 && scale > 0) {
        ((level * 100f) / scale.toFloat()).toInt().coerceIn(0, 100)
    } else {
        85
    }
    val rawTemp = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 270)
    val tempC = if (rawTemp > 0) (rawTemp / 10f).coerceIn(5f, 55f) else 27.0f
    return BatterySnapshot(isCharging = isCharging, percent = percent, tempC = tempC)
}

internal fun isRingerMannerMode(audioManager: AudioManager): Boolean =
    runCatching {
        val mode = audioManager.ringerMode
        mode == AudioManager.RINGER_MODE_SILENT || mode == AudioManager.RINGER_MODE_VIBRATE
    }.getOrDefault(false)

internal fun isMediaVolumeZero(audioManager: AudioManager): Boolean =
    runCatching {
        audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) == 0
    }.getOrDefault(false)

internal fun isExternalAudioOutputDevice(type: Int): Boolean {
    if (type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
        type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
        type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
        type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
        type == AudioDeviceInfo.TYPE_USB_DEVICE ||
        type == AudioDeviceInfo.TYPE_USB_ACCESSORY
    ) {
        return true
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && type == AudioDeviceInfo.TYPE_USB_HEADSET) {
        return true
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && type == AudioDeviceInfo.TYPE_HEARING_AID) {
        return true
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        (type == AudioDeviceInfo.TYPE_BLE_HEADSET || type == AudioDeviceInfo.TYPE_BLE_SPEAKER)
    ) {
        return true
    }
    return false
}

internal fun hasExternalAudioOutputNow(audioManager: AudioManager): Boolean {
    val devices = runCatching { audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS) }.getOrNull()
        ?: return false
    return devices.any { it.isSink && isExternalAudioOutputDevice(it.type) }
}

internal fun isExternalMusicPlaying(audioManager: AudioManager): Boolean {
    if (!LumiAudioSessionRegistry.isAnyInternalStreamActive) {
        return runCatching { audioManager.isMusicActive }.getOrDefault(false)
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        return runCatching {
            val configs = audioManager.activePlaybackConfigurations
            configs.any { cfg ->
                val attr = cfg.audioAttributes
                (attr.usage == AudioAttributes.USAGE_MEDIA || attr.usage == AudioAttributes.USAGE_GAME) &&
                    attr.contentType != AudioAttributes.CONTENT_TYPE_SONIFICATION
            }
        }.getOrDefault(false)
    }
    return false
}

private fun readInitialDeviceState(context: Context): DeviceSensorState {
    val sticky = runCatching {
        context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    }.getOrNull()
    val battery = if (sticky != null) extractBatterySnapshot(sticky) else BatterySnapshot(false, 85, 27.0f)
    val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    val isMusic = audioManager?.let { isExternalMusicPlaying(it) } ?: false
    val hasExtOutput = audioManager?.let { hasExternalAudioOutputNow(it) } ?: false
    val isManner = audioManager?.let { isRingerMannerMode(it) } ?: false
    val isMuted = audioManager?.let { isMediaVolumeZero(it) } ?: false
    return DeviceSensorState(
        isCharging = battery.isCharging,
        batteryPercent = battery.percent,
        batteryTempC = battery.tempC,
        isMusicActive = isMusic,
        hasExternalAudioOutput = hasExtOutput,
        isMannerMode = isManner,
        isVolumeMuted = isMuted
    )
}
