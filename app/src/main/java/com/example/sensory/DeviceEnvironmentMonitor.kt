package com.example.sensory

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.BatteryManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.abs
import kotlin.math.sqrt

data class DeviceSensorState(
    val tiltX: Float = 0f,
    val tiltY: Float = 0f,
    val shakeIntensity: Float = 0f,
    val shakeEventId: Long = 0L,
    val isCharging: Boolean = false,
    val batteryPercent: Int = 85,
    val ambientDarkness: Float = 0f,
    val hasLightSensor: Boolean = false
)

@Composable
fun rememberDeviceEnvironmentState(): State<DeviceSensorState> {
    val context = LocalContext.current.applicationContext
    val lifecycleOwner = LocalLifecycleOwner.current
    val state = remember { mutableStateOf(readInitialBatteryState(context)) }

    DisposableEffect(context, lifecycleOwner) {
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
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
                val (charging, pct) = extractBatteryInfo(intent)
                val cur = state.value
                if (cur.isCharging != charging || cur.batteryPercent != pct) {
                    state.value = cur.copy(
                        isCharging = charging,
                        batteryPercent = pct
                    )
                }
            }
        }

        var sensorRegistered = false
        fun registerSensor() {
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
        }

        fun unregisterSensor() {
            if (sensorRegistered && sensorManager != null) {
                sensorManager.unregisterListener(sensorListener)
                sensorRegistered = false
            }
        }

        val batteryFilter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val stickyBattery = ContextCompat.registerReceiver(
            context,
            batteryReceiver,
            batteryFilter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        if (stickyBattery != null) {
            val (charging, pct) = extractBatteryInfo(stickyBattery)
            state.value = state.value.copy(isCharging = charging, batteryPercent = pct)
        }

        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            registerSensor()
        }

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> registerSensor()
                Lifecycle.Event.ON_PAUSE -> unregisterSensor()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            unregisterSensor()
            runCatching { context.unregisterReceiver(batteryReceiver) }
        }
    }

    return state
}

private fun readInitialBatteryState(context: Context): DeviceSensorState {
    val sticky = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    if (sticky == null) return DeviceSensorState()
    val (charging, pct) = extractBatteryInfo(sticky)
    return DeviceSensorState(isCharging = charging, batteryPercent = pct)
}

private fun extractBatteryInfo(intent: Intent): Pair<Boolean, Int> {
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
    return isCharging to percent
}
