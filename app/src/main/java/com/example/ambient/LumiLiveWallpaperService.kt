package com.example.ambient

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.service.wallpaper.WallpaperService
import android.view.MotionEvent
import android.view.SurfaceHolder
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import com.example.data.AmbientSnapshot
import com.example.data.AmbientSnapshotCache
import com.example.data.AuraColor
import com.example.data.GrowthStage
import com.example.data.LightCharm
import com.example.data.PersonalityArchetype
import com.example.data.TimeOfDayPhase
import com.example.data.WeatherAmbience
import java.util.Calendar
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

private data class WallpaperMote(
    val nx: Float,
    val ny: Float,
    val speed: Float,
    val phase: Float,
    val radiusScale: Float
)

private enum class WallpaperActivity {
    DRIFT,
    CORNER_REST,
    GLANCE,
    CHARGING_SIP
}

private data class WallpaperChargeSpark(
    var nx: Float,
    var ny: Float,
    var speedY: Float,
    var life: Float,
    val maxLife: Float,
    val radius: Float
)

/**
 * Battery-friendly lock-screen & home live wallpaper rendering Lumi's serene porcelain sanctuary,
 * translucent luminous orb, 3D white pill eyes, and equipped Light Charm.
 * Pauses all rendering immediately whenever the surface is hidden.
 */
class LumiLiveWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine = LumiWallpaperEngine()

    private inner class LumiWallpaperEngine : Engine() {
        private val handler = Handler(Looper.getMainLooper())
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private val tempRect = RectF()
        private val tempPath = Path()

        private var visible = false
        private var snapshot: AmbientSnapshot = AmbientSnapshot()
        private var startNanos = System.nanoTime()
        private var happyTimer = 0f
        private var rippleRadius = 0f
        private var rippleAlpha = 0f
        private var rippleX = 0f
        private var rippleY = 0f
        private var lastFrameMs = 0L
        private var surfaceW = 1080f
        private var surfaceH = 2200f

        // Launcher swipe parallax
        private var targetPageParallax = 0f
        private var pageParallax = 0f

        // Autonomous mini-habitat state (battery-lean, pauses completely when hidden)
        private var activity = WallpaperActivity.DRIFT
        private var stateTimer = 6.5f
        private var normPosX = 0.50f
        private var normPosY = 0.57f
        private var targetNormX = 0.50f
        private var targetNormY = 0.57f
        private var gazeX = 0f
        private var gazeY = 0f
        private var glanceTargetX = 0.25f
        private var glanceTargetY = -0.14f
        private var restCozyFactor = 0f

        // Restrained tap reaction with cooldown & safe-band guard
        private var lastTapReactionMs = 0L
        private var tapFocusTimer = 0f
        private var tapFocusNormX = 0.5f
        private var tapFocusNormY = 0.57f

        // Charging, temperature, music playback & manner-mode awareness (crash-proof guarded receivers)
        private var isCharging = false
        private var batteryTempC = 27.0f
        private var isMusicActive = false
        private var isMannerMode = false
        private var lastAudioCheckMs = 0L
        private var tempMeltFactor = 0f
        private var tempColdFactor = 0f
        private var musicGrooveFactor = 0f
        private var mannerQuietFactor = 0f
        private val batteryReceiverLock = Any()
        private var isBatteryReceiverRegistered = false
        private val chargeSparks = mutableListOf<WallpaperChargeSpark>()
        private var chargeSparkTimer = 0.25f

        private val batteryReceiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent == null) return
                isCharging = isChargingFromIntent(intent)
                batteryTempC = extractTempFromIntent(intent)
            }
        }

        private val motes = List(16) { idx ->
            val rng = Random(idx * 131 + 7)
            WallpaperMote(
                nx = rng.nextFloat(),
                ny = rng.nextFloat(),
                speed = 0.35f + rng.nextFloat() * 0.65f,
                phase = rng.nextFloat() * (2f * PI.toFloat()),
                radiusScale = 1.6f + rng.nextFloat() * 2.4f
            )
        }

        private val frameRunnable = object : Runnable {
            override fun run() {
                if (!visible) return
                drawFrame()
                handler.postDelayed(this, FRAME_INTERVAL_MS)
            }
        }

        private fun isChargingFromIntent(intent: Intent): Boolean {
            val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
            return status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL ||
                plugged > 0
        }

        private fun extractTempFromIntent(intent: Intent): Float {
            val raw = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 270)
            return if (raw > 0) (raw / 10f).coerceIn(5f, 55f) else 27.0f
        }

        private fun refreshLightweightAudioState(nowMs: Long) {
            if (nowMs - lastAudioCheckMs < 2_500L) return
            lastAudioCheckMs = nowMs
            val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            isMusicActive = runCatching { am.isMusicActive }.getOrDefault(false)
            isMannerMode = runCatching {
                val r = am.ringerMode
                r == AudioManager.RINGER_MODE_SILENT || r == AudioManager.RINGER_MODE_VIBRATE
            }.getOrDefault(false)
        }

        private fun registerBatteryReceiverSafely() {
            synchronized(batteryReceiverLock) {
                if (isBatteryReceiverRegistered) return
                runCatching {
                    val sticky = ContextCompat.registerReceiver(
                        this@LumiLiveWallpaperService,
                        batteryReceiver,
                        IntentFilter(Intent.ACTION_BATTERY_CHANGED),
                        ContextCompat.RECEIVER_NOT_EXPORTED
                    )
                    isBatteryReceiverRegistered = true
                    if (sticky != null) {
                        isCharging = isChargingFromIntent(sticky)
                        batteryTempC = extractTempFromIntent(sticky)
                    }
                }
            }
        }

        private fun unregisterBatteryReceiverSafely() {
            synchronized(batteryReceiverLock) {
                if (!isBatteryReceiverRegistered) return
                isBatteryReceiverRegistered = false
                runCatching {
                    this@LumiLiveWallpaperService.unregisterReceiver(batteryReceiver)
                }
            }
        }

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            setTouchEventsEnabled(true)
            snapshot = AmbientSnapshotCache.read(this@LumiLiveWallpaperService)
        }

        override fun onOffsetsChanged(
            xOffset: Float,
            yOffset: Float,
            xOffsetStep: Float,
            yOffsetStep: Float,
            xPixelOffset: Int,
            yPixelOffset: Int
        ) {
            super.onOffsetsChanged(xOffset, yOffset, xOffsetStep, yOffsetStep, xPixelOffset, yPixelOffset)
            targetPageParallax = (xOffset - 0.5f).coerceIn(-0.5f, 0.5f)
        }

        override fun onVisibilityChanged(visible: Boolean) {
            this.visible = visible
            handler.removeCallbacks(frameRunnable)
            if (visible) {
                snapshot = AmbientSnapshotCache.read(this@LumiLiveWallpaperService)
                registerBatteryReceiverSafely()
                lastAudioCheckMs = 0L
                refreshLightweightAudioState(System.currentTimeMillis())
                lastFrameMs = System.currentTimeMillis()
                handler.post(frameRunnable)
            } else {
                unregisterBatteryReceiverSafely()
            }
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            surfaceW = width.toFloat().coerceAtLeast(1f)
            surfaceH = height.toFloat().coerceAtLeast(1f)
            if (visible) {
                drawFrame()
            }
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            super.onSurfaceDestroyed(holder)
            visible = false
            handler.removeCallbacks(frameRunnable)
            unregisterBatteryReceiverSafely()
        }

        override fun onDestroy() {
            visible = false
            handler.removeCallbacks(frameRunnable)
            unregisterBatteryReceiverSafely()
            super.onDestroy()
        }

        override fun onTouchEvent(event: MotionEvent) {
            if (event.action == MotionEvent.ACTION_DOWN) {
                val nowMs = System.currentTimeMillis()
                val normY = (event.y / surfaceH.coerceAtLeast(1f)).coerceIn(0f, 1f)
                // Guard top 16% (status/notification bar) & bottom 16% (dock/nav) and apply ~2.2s cooldown
                val insideCalmBand = normY in 0.16f..0.84f
                if (insideCalmBand && (nowMs - lastTapReactionMs) >= TAP_REACTION_COOLDOWN_MS) {
                    lastTapReactionMs = nowMs
                    happyTimer = 1.25f
                    tapFocusTimer = 2.6f
                    tapFocusNormX = (event.x / surfaceW.coerceAtLeast(1f)).coerceIn(0.15f, 0.85f)
                    tapFocusNormY = normY.coerceIn(0.46f, 0.67f)
                    rippleX = event.x
                    rippleY = event.y
                    rippleRadius = 22f
                    rippleAlpha = 0.48f
                    if (!isCharging) {
                        activity = WallpaperActivity.DRIFT
                        stateTimer = 5.5f
                        // Gently drift partway toward the tap while staying gracefully below lock clock
                        targetNormX = (normPosX + (tapFocusNormX - normPosX) * 0.45f).coerceIn(0.24f, 0.76f)
                        targetNormY = (normPosY + (tapFocusNormY - normPosY) * 0.35f).coerceIn(0.48f, 0.65f)
                    }
                }
            }
            super.onTouchEvent(event)
        }

        private fun stepAutonomousLife(dt: Float) {
            pageParallax += (targetPageParallax - pageParallax) * (4.5f * dt).coerceAtMost(1f)
            if (happyTimer > 0f) happyTimer = (happyTimer - dt).coerceAtLeast(0f)
            if (tapFocusTimer > 0f) tapFocusTimer = (tapFocusTimer - dt).coerceAtLeast(0f)
            if (rippleAlpha > 0f) {
                rippleRadius += dt * 235f
                rippleAlpha = (rippleAlpha - dt * 0.58f).coerceAtLeast(0f)
            }

            if (isCharging) {
                activity = WallpaperActivity.CHARGING_SIP
                targetNormX = 0.50f
                targetNormY = 0.67f
                chargeSparkTimer -= dt
                if (chargeSparkTimer <= 0f && chargeSparks.size < 10) {
                    chargeSparkTimer = 0.28f + Random.nextFloat() * 0.24f
                    chargeSparks.add(
                        WallpaperChargeSpark(
                            nx = 0.44f + Random.nextFloat() * 0.12f,
                            ny = 0.96f,
                            speedY = 0.15f + Random.nextFloat() * 0.10f,
                            life = 1.6f + Random.nextFloat() * 0.6f,
                            maxLife = 2.2f,
                            radius = 2.6f + Random.nextFloat() * 2.4f
                        )
                    )
                }
            } else {
                if (activity == WallpaperActivity.CHARGING_SIP) {
                    activity = WallpaperActivity.DRIFT
                    stateTimer = 5.0f
                    targetNormX = 0.50f
                    targetNormY = 0.57f
                }
                stateTimer -= dt
                if (stateTimer <= 0f && tapFocusTimer <= 0f) {
                    val roll = Random.nextFloat()
                    when {
                        roll < 0.48f -> {
                            activity = WallpaperActivity.DRIFT
                            stateTimer = 6.5f + Random.nextFloat() * 5.0f
                            targetNormX = 0.28f + Random.nextFloat() * 0.44f
                            targetNormY = 0.50f + Random.nextFloat() * 0.14f
                        }
                        roll < 0.76f -> {
                            activity = WallpaperActivity.CORNER_REST
                            stateTimer = 8.0f + Random.nextFloat() * 6.0f
                            targetNormX = if (Random.nextBoolean()) 0.25f else 0.75f
                            targetNormY = 0.63f
                        }
                        else -> {
                            activity = WallpaperActivity.GLANCE
                            stateTimer = 4.2f + Random.nextFloat() * 3.0f
                            glanceTargetX = (Random.nextFloat() - 0.5f) * 1.1f
                            glanceTargetY = -0.35f + Random.nextFloat() * 0.42f
                        }
                    }
                }
            }

            // Smooth autonomous drift & rest posture interpolation
            val moveSpeed = when (activity) {
                WallpaperActivity.CHARGING_SIP -> 1.15f
                WallpaperActivity.CORNER_REST -> 0.85f
                else -> 1.05f
            }
            normPosX += (targetNormX - normPosX) * (moveSpeed * dt).coerceAtMost(1f)
            normPosY += (targetNormY - normPosY) * (moveSpeed * dt).coerceAtMost(1f)

            val desiredRest = if (activity == WallpaperActivity.CORNER_REST) 1f else 0f
            restCozyFactor += (desiredRest - restCozyFactor) * (1.8f * dt).coerceAtMost(1f)

            refreshLightweightAudioState(System.currentTimeMillis())
            val desiredWarmMelt = if (!isCharging && batteryTempC >= 33.0f) {
                ((batteryTempC - 32.0f) / 6.0f).coerceIn(0f, 1f)
            } else {
                0f
            }
            val desiredCold = if (batteryTempC < 22.0f) {
                ((22.0f - batteryTempC) / 6.0f).coerceIn(0f, 1f)
            } else {
                0f
            }
            val desiredMusic = if (isMusicActive) 1f else 0f
            val desiredManner = if (isMannerMode) 1f else 0f
            tempMeltFactor += (desiredWarmMelt - tempMeltFactor) * (1.2f * dt).coerceAtMost(1f)
            tempColdFactor += (desiredCold - tempColdFactor) * (1.5f * dt).coerceAtMost(1f)
            musicGrooveFactor += (desiredMusic - musicGrooveFactor) * (2.2f * dt).coerceAtMost(1f)
            mannerQuietFactor += (desiredManner - mannerQuietFactor) * (2.2f * dt).coerceAtMost(1f)

            // Smooth gaze selection
            val (desiredGazeX, desiredGazeY) = when {
                tapFocusTimer > 0f -> {
                    ((tapFocusNormX - normPosX) * 2.6f).coerceIn(-0.75f, 0.75f) to
                        ((tapFocusNormY - normPosY) * 2.2f).coerceIn(-0.55f, 0.55f)
                }
                activity == WallpaperActivity.CHARGING_SIP -> 0f to 0.32f
                activity == WallpaperActivity.CORNER_REST -> {
                    (if (normPosX < 0.5f) 0.28f else -0.28f) to 0.14f
                }
                activity == WallpaperActivity.GLANCE -> glanceTargetX.coerceIn(-0.65f, 0.65f) to glanceTargetY.coerceIn(-0.45f, 0.35f)
                else -> {
                    ((targetNormX - normPosX) * 2.8f).coerceIn(-0.55f, 0.55f) to
                        ((targetNormY - normPosY) * 2.0f).coerceIn(-0.35f, 0.35f)
                }
            }
            gazeX += (desiredGazeX - gazeX) * (4.2f * dt).coerceAtMost(1f)
            gazeY += (desiredGazeY - gazeY) * (4.2f * dt).coerceAtMost(1f)

            // Update & prune rising charging sparks
            val spIter = chargeSparks.iterator()
            while (spIter.hasNext()) {
                val sp = spIter.next()
                sp.life -= dt
                if (sp.life <= 0f || sp.ny < normPosY + 0.02f) {
                    spIter.remove()
                } else {
                    sp.ny -= sp.speedY * dt
                    sp.nx += (normPosX - sp.nx) * (1.4f * dt).coerceAtMost(1f)
                }
            }
        }

        private fun drawFrame() {
            val holder = surfaceHolder ?: return
            var canvas: Canvas? = null
            try {
                canvas = holder.lockCanvas()
                if (canvas != null) {
                    val nowMs = System.currentTimeMillis()
                    val dt = ((nowMs - lastFrameMs).coerceIn(1L, 80L)) / 1000f
                    lastFrameMs = nowMs
                    stepAutonomousLife(dt)

                    val timeSec = (System.nanoTime() - startNanos) / 1_000_000_000f
                    renderScene(canvas, timeSec)
                }
            } catch (_: Throwable) {
                // Ignore transient surface lock races during screen wake/sleep transitions
            } finally {
                if (canvas != null) {
                    runCatching { holder.unlockCanvasAndPost(canvas) }
                }
            }
        }

        private fun renderScene(canvas: Canvas, timeSec: Float) {
            val w = canvas.width.toFloat().coerceAtLeast(1f)
            val h = canvas.height.toFloat().coerceAtLeast(1f)
            val minDim = min(w, h)
            val aura = snapshot.auraColor
            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            val phase = snapshot.timePreference.resolvePhase(hour)

            // 1. Circadian backdrop harmonized with the main sanctuary (deep indigo moonlit night)
            val isNight = phase == TimeOfDayPhase.NIGHT
            val (topBg, midBg, botBg) = when (phase) {
                TimeOfDayPhase.MORNING -> Triple(0xFFF3F9FF.toInt(), 0xFFEAF5FF.toInt(), 0xFFE0EEFF.toInt())
                TimeOfDayPhase.DAY -> Triple(0xFFFFFFFF.toInt(), 0xFFF8FBFF.toInt(), 0xFFEEF5FE.toInt())
                TimeOfDayPhase.DUSK -> Triple(0xFFFFF7F0.toInt(), 0xFFFDEEE8.toInt(), 0xFFF8E3EC.toInt())
                TimeOfDayPhase.NIGHT -> Triple(0xFF111A2E.toInt(), 0xFF192642.toInt(), 0xFF233458.toInt())
            }
            fillPaint.shader = LinearGradient(
                0f, 0f, 0f, h,
                intArrayOf(topBg, midBg, botBg),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, w, h, fillPaint)

            val parallaxPx = -pageParallax * minDim * 0.085f

            // Quiet crescent moon at night (gracefully clear of lock-screen clock, subtle swipe parallax)
            if (isNight) {
                val moonX = w * 0.82f + parallaxPx * 0.65f
                val moonY = h * 0.20f
                val moonR = (minDim * 0.052f).coerceIn(18f, 34f)
                fillPaint.shader = RadialGradient(
                    moonX, moonY, moonR * 3.6f,
                    intArrayOf(withAlpha(0xFFFFF4D2.toInt(), 0.24f), Color.TRANSPARENT),
                    floatArrayOf(0f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawCircle(moonX, moonY, moonR * 3.6f, fillPaint)
                fillPaint.shader = null
                fillPaint.color = withAlpha(0xFFFFF7DE.toInt(), 0.90f)
                canvas.save()
                canvas.translate(moonX, moonY)
                canvas.rotate(-18f)
                tempPath.reset()
                tempPath.moveTo(0f, -moonR)
                tempPath.cubicTo(-moonR * 0.88f, -moonR * 0.92f, -moonR * 0.88f, moonR * 0.92f, 0f, moonR)
                tempPath.cubicTo(-moonR * 0.38f, moonR * 0.62f, -moonR * 0.38f, -moonR * 0.62f, 0f, -moonR)
                tempPath.close()
                canvas.drawPath(tempPath, fillPaint)
                canvas.restore()
            }

            // Autonomous living position comfortably below the lock-screen clock
            val coldScale = 1f - tempColdFactor * 0.075f
            val radius = (minDim * 0.21f).coerceIn(78f, 195f) * coldScale
            val bobAmp = when {
                tempMeltFactor > 0.35f -> 0.024f
                activity == WallpaperActivity.CORNER_REST -> 0.032f
                else -> 0.062f + musicGrooveFactor * 0.025f
            }
            val bobFreq = 1.35f + musicGrooveFactor * 2.1f
            val bobY = sin(timeSec * bobFreq) * (radius * bobAmp)
            val musicSwayX = sin(timeSec * 3.1f) * (radius * 0.085f) * musicGrooveFactor
            val cx = (w * normPosX + sin(timeSec * 0.42f) * (radius * 0.055f) + musicSwayX + parallaxPx)
                .coerceIn(radius * 1.15f, (w - radius * 1.15f).coerceAtLeast(radius * 1.15f))
            val cy = h * normPosY + bobY + tempMeltFactor * (radius * 0.20f)
            // Keep floor shadow naturally underneath Lumi even when descending toward the bottom USB port
            val floorY = (cy + radius * (if (isCharging) 1.12f else 1.44f)).coerceAtMost(h * 0.94f)

            val coreArgb = snapshot.dyedBodyCoreArgb ?: aura.bodyCore.toArgb()
            val edgeArgb = snapshot.dyedBodyEdgeArgb ?: aura.bodyEdge.toArgb()
            val haloArgb = snapshot.dyedHaloGlowArgb ?: aura.haloGlow.toArgb()
            val cheekArgb = snapshot.dyedCheekBlushArgb ?: aura.cheekBlush.toArgb()

            val mannerAlphaScale = 1f - mannerQuietFactor * 0.34f
            // Soft atmospheric bloom behind Lumi
            val bloomR = minDim * (if (isNight) 0.66f else 0.58f)
            fillPaint.shader = RadialGradient(
                cx, cy, bloomR,
                intArrayOf(
                    withAlpha(haloArgb, (if (isNight) 0.28f else 0.14f) * mannerAlphaScale),
                    withAlpha(edgeArgb, (if (isNight) 0.10f else 0.04f) * mannerAlphaScale),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx, cy, bloomR, fillPaint)

            // Subtle ambient motes (brighter starlight at night, extra sparkle during music, hushed in manner mode)
            fillPaint.shader = null
            val moteBase = if (isNight) 0xFFE3F0FF.toInt() else haloArgb
            val moteSpeedScale = (1f + musicGrooveFactor * 0.55f) * (1f - mannerQuietFactor * 0.35f)
            motes.forEach { m ->
                val mx = ((m.nx + sin(timeSec * m.speed * 0.35f * moteSpeedScale + m.phase) * 0.02f).coerceIn(0f, 1f)) * w + parallaxPx * 0.45f
                val rawY = (m.ny - timeSec * m.speed * 0.01f * moteSpeedScale) % 1f
                val my = (if (rawY < 0f) rawY + 1f else rawY) * h
                val twinkle = (0.20f + (if (isNight) 0.52f else 0.32f + musicGrooveFactor * 0.16f) *
                    ((sin(timeSec * 1.5f * moteSpeedScale + m.phase) + 1f) * 0.5f)) * mannerAlphaScale
                fillPaint.color = withAlpha(moteBase, twinkle)
                canvas.drawCircle(mx, my, m.radiusScale * (1f + musicGrooveFactor * 0.18f), fillPaint)
            }

            // Lightweight seasonal weather overlay synced with Lumi's weather preference
            val weather = snapshot.weatherPreference.resolve(Calendar.getInstance().get(Calendar.MONTH))
            drawWallpaperWeather(canvas, weather, isNight, w, h, timeSec)

            // Rising charging sparks & subtle bottom charging glow when plugged in
            if (chargeSparks.isNotEmpty() || isCharging) {
                if (isCharging) {
                    val portGlowR = minDim * 0.34f
                    fillPaint.shader = RadialGradient(
                        w * 0.5f, h * 0.98f, portGlowR,
                        intArrayOf(withAlpha(0xFFFFE59E.toInt(), 0.24f), withAlpha(haloArgb, 0.10f), Color.TRANSPARENT),
                        floatArrayOf(0f, 0.5f, 1f),
                        Shader.TileMode.CLAMP
                    )
                    canvas.drawCircle(w * 0.5f, h * 0.98f, portGlowR, fillPaint)
                }
                fillPaint.shader = null
                chargeSparks.forEach { sp ->
                    val ratio = (sp.life / sp.maxLife).coerceIn(0f, 1f)
                    val spAlpha = sin(ratio * PI.toFloat()).coerceIn(0f, 1f) * 0.85f
                    val sx = sp.nx * w + sin(timeSec * 3.5f + sp.radius) * 8f
                    val sy = sp.ny * h
                    fillPaint.color = withAlpha(0xFFFFE8A6.toInt(), spAlpha * 0.48f)
                    canvas.drawCircle(sx, sy, sp.radius * 2.2f, fillPaint)
                    fillPaint.color = withAlpha(Color.WHITE, spAlpha)
                    canvas.drawCircle(sx, sy, sp.radius, fillPaint)
                }
            }

            // Soft double ripple feedback on restrained tap
            if (rippleAlpha > 0.01f) {
                strokePaint.shader = null
                strokePaint.color = withAlpha(haloArgb, rippleAlpha)
                strokePaint.strokeWidth = 3.2f
                canvas.drawCircle(rippleX, rippleY, rippleRadius, strokePaint)
                if (rippleRadius > 32f) {
                    strokePaint.color = withAlpha(edgeArgb, rippleAlpha * 0.55f)
                    strokePaint.strokeWidth = 2.0f
                    canvas.drawCircle(rippleX, rippleY, rippleRadius * 0.64f, strokePaint)
                }
            }

            // 2. Delicate floor reflection & shadow (tracks below Lumi & melts softly into charging port glow)
            val chargingShadowFade = if (isCharging) 0.42f else 1f
            val shadowW = radius * (1.52f + restCozyFactor * 0.12f + tempMeltFactor * 0.32f)
            val shadowH = radius * (0.26f - tempMeltFactor * 0.04f)
            fillPaint.shader = RadialGradient(
                cx, floorY, shadowW * 0.58f,
                intArrayOf(
                    withAlpha(
                        if (isNight) haloArgb else coreArgb,
                        (if (isNight) 0.20f else 0.14f) * chargingShadowFade * mannerAlphaScale
                    ),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
            tempRect.set(cx - shadowW / 2f, floorY - shadowH / 2f, cx + shadowW / 2f, floorY + shadowH / 2f)
            canvas.drawOval(tempRect, fillPaint)

            // 3. Asymmetric natural breathing translucent luminous sphere (melts horizontally when warm, grooves to music)
            val breathWave = sin(timeSec * 1.85f) + 0.24f * sin(timeSec * 3.7f - 0.65f)
            val breath = 1f + breathWave * 0.022f
            val musicBounce = sin(timeSec * 6.2f) * 0.028f * musicGrooveFactor
            val scaleX = breath + restCozyFactor * 0.045f + tempMeltFactor * 0.22f + musicBounce +
                if (happyTimer > 0f) sin(timeSec * 15f) * 0.035f else 0f
            val scaleY = (2f - breath) - restCozyFactor * 0.045f - tempMeltFactor * 0.20f - musicBounce -
                if (happyTimer > 0f) sin(timeSec * 15f) * 0.035f else 0f

            canvas.save()
            canvas.translate(cx, cy)
            canvas.rotate(sin(timeSec * 3.1f) * 4.5f * musicGrooveFactor)
            canvas.scale(scaleX, scaleY)

            // Misty outer halo (grows deeper with evolution stage)
            val stage = snapshot.growthStage
            val personality = snapshot.personality
            val stageHaloScale = when (stage) {
                GrowthStage.SPROUT -> 1.0f
                GrowthStage.GLOW -> 1.05f
                GrowthStage.RADIANT -> 1.10f
                GrowthStage.ASTRAL -> 1.16f
            }
            val haloR = radius * 1.24f * stageHaloScale
            fillPaint.shader = RadialGradient(
                0f, 0f, haloR,
                intArrayOf(
                    withAlpha(haloArgb, 0.25f),
                    withAlpha(edgeArgb, 0.13f),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0.64f, 0.85f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(0f, 0f, haloR, fillPaint)

            // Stage 3+ subtle evolved ring behind orb
            if (stage.stageNumber >= GrowthStage.RADIANT.stageNumber) {
                strokePaint.shader = null
                val motifColor = when (personality) {
                    PersonalityArchetype.AFFECTIONATE -> cheekArgb
                    PersonalityArchetype.CURIOUS -> 0xFFFFD873.toInt()
                    PersonalityArchetype.SERENE -> 0xFF9FB8FF.toInt()
                    else -> edgeArgb
                }
                strokePaint.color = withAlpha(motifColor, 0.34f)
                strokePaint.strokeWidth = 2.6f
                canvas.drawCircle(0f, 0f, radius * (1.28f + sin(timeSec * 1.3f) * 0.03f), strokePaint)
            }

            // Main jelly-glass orb
            fillPaint.shader = RadialGradient(
                gazeX * radius * 0.08f, radius * 0.05f, radius,
                intArrayOf(
                    coreArgb,
                    withAlpha(coreArgb, 0.95f),
                    withAlpha(edgeArgb, 0.90f),
                    withAlpha(haloArgb, 0.78f)
                ),
                floatArrayOf(0f, 0.56f, 0.84f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(0f, 0f, radius, fillPaint)

            // Stage 2+ inner light nucleus
            if (stage.stageNumber >= GrowthStage.GLOW.stageNumber) {
                val coreR = radius * (if (stage == GrowthStage.ASTRAL) 0.54f else 0.44f) * (0.9f + 0.1f * sin(timeSec * 2.2f))
                fillPaint.shader = RadialGradient(
                    0f, radius * 0.22f, coreR,
                    intArrayOf(withAlpha(Color.WHITE, 0.40f), Color.TRANSPARENT),
                    floatArrayOf(0f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawCircle(0f, radius * 0.22f, coreR, fillPaint)
            }

            // Subtle lower floor bounce-light + soft top highlight
            fillPaint.shader = RadialGradient(
                0f, radius * 0.66f, radius * 0.54f,
                intArrayOf(withAlpha(Color.WHITE, 0.20f), Color.TRANSPARENT),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(0f, 0f, radius * 0.96f, fillPaint)

            fillPaint.shader = RadialGradient(
                -radius * 0.28f, -radius * 0.34f, radius * 0.72f,
                intArrayOf(withAlpha(Color.WHITE, 0.32f), withAlpha(Color.WHITE, 0.06f), Color.TRANSPARENT),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(0f, 0f, radius, fillPaint)

            // Glossy jelly specular crescent + glint dot
            strokePaint.shader = null
            strokePaint.color = withAlpha(Color.WHITE, 0.46f)
            strokePaint.strokeWidth = radius * 0.064f
            tempPath.reset()
            tempPath.moveTo(-radius * 0.52f, -radius * 0.26f)
            tempPath.quadTo(-radius * 0.40f, -radius * 0.60f, -radius * 0.08f, -radius * 0.64f)
            canvas.drawPath(tempPath, strokePaint)
            fillPaint.shader = null
            fillPaint.color = withAlpha(Color.WHITE, 0.58f)
            canvas.drawCircle(-radius * 0.56f, -radius * 0.14f, radius * 0.034f, fillPaint)

            // Rim sheen
            strokePaint.shader = LinearGradient(
                0f, -radius, 0f, radius,
                intArrayOf(withAlpha(Color.WHITE, 0.65f), withAlpha(edgeArgb, 0.32f), withAlpha(Color.WHITE, 0.25f)),
                null,
                Shader.TileMode.CLAMP
            )
            strokePaint.strokeWidth = if (stage == GrowthStage.ASTRAL) 3.1f else 2.6f
            canvas.drawCircle(0f, 0f, radius - 1.5f, strokePaint)
            strokePaint.shader = null

            // 4. 3D-projected pure-white pill eyes (or happy curved arcs on tap)
            val faceX = gazeX * radius * 0.32f
            val faceY = gazeY * radius * 0.24f - radius * 0.12f
            val hCompress = (1f - abs(gazeX) * 0.20f).coerceIn(0.76f, 1f)
            val eyeSpacing = radius * 0.235f * hCompress

            if (happyTimer > 0f) {
                val arcW = radius * 0.24f * hCompress
                val arcH = radius * 0.15f
                strokePaint.color = Color.WHITE
                strokePaint.strokeWidth = radius * 0.095f
                for (dir in listOf(-1f, 1f)) {
                    val ex = faceX + dir * eyeSpacing
                    tempPath.reset()
                    tempPath.moveTo(ex - arcW / 2f, faceY + arcH * 0.3f)
                    tempPath.quadTo(ex, faceY - arcH * 0.85f, ex + arcW / 2f, faceY + arcH * 0.3f)
                    canvas.drawPath(tempPath, strokePaint)
                }
            } else {
                // Periodic gentle blink every ~4.6 seconds
                val blinkPhase = timeSec % 4.6f
                val blinkAmt = if (blinkPhase < 0.18f) {
                    sin((blinkPhase / 0.18f) * PI.toFloat())
                } else {
                    0f
                }
                val openness = ((1f - blinkAmt) * (1f - restCozyFactor * 0.48f)).coerceIn(0.08f, 1f)
                val pillW = radius * 0.195f
                val pillH = radius * 0.36f * openness

                fillPaint.shader = null
                for (dir in listOf(-1f, 1f)) {
                    val ex = faceX + dir * eyeSpacing
                    val ey = faceY - dir * gazeX * radius * 0.03f
                    val edgeProx = (abs(ex) / radius).coerceIn(0f, 0.85f)
                    val ew = pillW * (1f - edgeProx * 0.24f)

                    fillPaint.color = withAlpha(Color.WHITE, 0.24f)
                    tempRect.set(ex - ew / 2f - 2.5f, ey - pillH / 2f - 2.5f, ex + ew / 2f + 2.5f, ey + pillH / 2f + 2.5f)
                    canvas.drawRoundRect(tempRect, ew, ew, fillPaint)

                    fillPaint.color = Color.WHITE
                    tempRect.set(ex - ew / 2f, ey - pillH / 2f, ex + ew / 2f, ey + pillH / 2f)
                    canvas.drawRoundRect(tempRect, ew / 2f, ew / 2f, fillPaint)
                }
            }

            // 5. Stage 4 Astral constellation stars
            if (stage == GrowthStage.ASTRAL) {
                fillPaint.shader = null
                val twoPi = 2f * PI.toFloat()
                for (i in 0 until 4) {
                    val angle = -timeSec * 0.42f + i * (twoPi / 4f)
                    val sx = cos(angle) * radius * 1.40f
                    val sy = sin(angle) * radius * 1.40f
                    val twinkle = 0.55f + 0.45f * ((sin(timeSec * 3.0f + i * 1.6f) + 1f) * 0.5f)
                    drawStar(canvas, sx, sy, radius * (0.06f + 0.03f * twinkle), withAlpha(0xFFFFF1B8.toInt(), twinkle))
                }
            }

            // 6. Equipped Light Charm
            drawCharm(canvas, snapshot.equippedCharm, radius, aura, timeSec)

            canvas.restore()
        }

        private fun drawCharm(
            canvas: Canvas,
            charm: LightCharm,
            radius: Float,
            aura: AuraColor,
            timeSec: Float
        ) {
            if (charm == LightCharm.NONE) return
            val bob = sin(timeSec * 2.5f) * (radius * 0.045f)
            fillPaint.shader = null
            strokePaint.shader = null

            when (charm) {
                LightCharm.NONE -> Unit

                LightCharm.DEW_DROP -> {
                    val dx = radius * 0.05f
                    val dy = -radius * 1.24f + bob
                    val r = radius * 0.15f
                    tempPath.reset()
                    tempPath.moveTo(dx, dy - r * 1.35f)
                    tempPath.cubicTo(dx + r * 0.95f, dy - r * 0.1f, dx + r * 0.95f, dy + r * 1.05f, dx, dy + r * 1.05f)
                    tempPath.cubicTo(dx - r * 0.95f, dy + r * 1.05f, dx - r * 0.95f, dy - r * 0.1f, dx, dy - r * 1.35f)
                    tempPath.close()
                    fillPaint.shader = LinearGradient(
                        dx, dy - r * 1.3f, dx, dy + r * 1.1f,
                        intArrayOf(Color.WHITE, 0xFFB5ECFF.toInt(), aura.haloGlow.toArgb()),
                        null,
                        Shader.TileMode.CLAMP
                    )
                    canvas.drawPath(tempPath, fillPaint)
                    fillPaint.shader = null
                }

                LightCharm.STAR_CROWN -> {
                    val cy = -radius * 1.18f + bob
                    drawStar(canvas, 0f, cy - radius * 0.07f, radius * 0.18f, 0xFFFFC95C.toInt())
                    drawStar(canvas, -radius * 0.29f, cy + radius * 0.05f, radius * 0.11f, 0xFFFFE599.toInt())
                    drawStar(canvas, radius * 0.29f, cy + radius * 0.05f, radius * 0.11f, 0xFFFFE599.toInt())
                }

                LightCharm.CRESCENT_HALO -> {
                    val hy = -radius * 1.23f + bob
                    strokePaint.color = withAlpha(0xFFD5E1FF.toInt(), 0.78f)
                    strokePaint.strokeWidth = 2.6f
                    tempRect.set(-radius * 0.44f, hy - radius * 0.09f, radius * 0.44f, hy + radius * 0.09f)
                    canvas.drawOval(tempRect, strokePaint)

                    val mx = radius * 0.36f
                    val my = hy - radius * 0.08f
                    val mr = radius * 0.13f
                    fillPaint.color = 0xFF8AA8FF.toInt()
                    canvas.drawCircle(mx, my, mr, fillPaint)
                    fillPaint.color = 0xFFF6F9FF.toInt()
                    canvas.drawCircle(mx + mr * 0.42f, my - mr * 0.22f, mr * 0.82f, fillPaint)
                }

                LightCharm.FIREFLY_RING -> {
                    val twoPi = 2f * PI.toFloat()
                    for (i in 0 until 3) {
                        val angle = timeSec * 1.35f + i * (twoPi / 3f)
                        val ox = cos(angle) * radius * 1.28f
                        val oy = sin(angle) * radius * 0.42f - radius * 0.18f
                        val alpha = (0.48f + 0.52f * ((sin(angle) + 1f) * 0.5f)).coerceIn(0.35f, 1f)
                        fillPaint.color = withAlpha(0xFFFFDE7A.toInt(), 0.55f * alpha)
                        canvas.drawCircle(ox, oy, radius * 0.13f, fillPaint)
                        fillPaint.color = withAlpha(Color.WHITE, 0.95f * alpha)
                        canvas.drawCircle(ox, oy, radius * 0.055f, fillPaint)
                    }
                }
            }
        }

        private fun drawStar(canvas: Canvas, cx: Float, cy: Float, s: Float, color: Int) {
            val inner = s * 0.26f
            tempPath.reset()
            tempPath.moveTo(cx, cy - s)
            tempPath.lineTo(cx + inner, cy - inner)
            tempPath.lineTo(cx + s, cy)
            tempPath.lineTo(cx + inner, cy + inner)
            tempPath.lineTo(cx, cy + s)
            tempPath.lineTo(cx - inner, cy + inner)
            tempPath.lineTo(cx - s, cy)
            tempPath.lineTo(cx - inner, cy - inner)
            tempPath.close()
            fillPaint.color = color
            canvas.drawPath(tempPath, fillPaint)
        }

        private fun drawWallpaperWeather(
            canvas: Canvas,
            weather: WeatherAmbience,
            isNight: Boolean,
            w: Float,
            h: Float,
            timeSec: Float
        ) {
            if (weather == WeatherAmbience.CLEAR) return
            fillPaint.shader = null
            strokePaint.shader = null

            when (weather) {
                WeatherAmbience.GENTLE_RAIN -> {
                    strokePaint.color = withAlpha(if (isNight) 0xFFB8DAFF.toInt() else 0xFF7CB2F5.toInt(), 0.36f)
                    strokePaint.strokeWidth = 2.2f
                    motes.forEach { m ->
                        val rawY = (m.ny + timeSec * (0.42f + m.speed * 0.35f)) % 1.08f
                        val rawX = (m.nx - timeSec * 0.07f + 10f) % 1f
                        val x = rawX * w
                        val y = rawY * h
                        canvas.drawLine(x, y, x - 5f, y + 28f, strokePaint)
                    }
                }

                WeatherAmbience.SAKURA -> {
                    motes.forEachIndexed { idx, m ->
                        val y = ((m.ny + timeSec * (0.045f + m.speed * 0.03f)) % 1.05f) * h
                        val x = ((m.nx + timeSec * 0.028f + sin(timeSec * 1.2f + m.phase) * 0.03f) % 1f) * w
                        fillPaint.color = withAlpha(if (idx % 2 == 0) 0xFFFFB7CE.toInt() else 0xFFFFD8E6.toInt(), 0.72f)
                        canvas.save()
                        canvas.translate(x, y)
                        canvas.rotate((timeSec * 40f + idx * 35f) % 360f)
                        tempRect.set(-6f, -3.5f, 6f, 3.5f)
                        canvas.drawOval(tempRect, fillPaint)
                        canvas.restore()
                    }
                }

                WeatherAmbience.FIREFLY_BREEZE -> {
                    motes.forEach { m ->
                        val x = ((m.nx + sin(timeSec * 0.45f + m.phase) * 0.05f).coerceIn(0.04f, 0.96f)) * w
                        val y = ((m.ny + cos(timeSec * 0.38f + m.phase) * 0.04f).coerceIn(0.10f, 0.86f)) * h
                        val glow = 0.25f + 0.65f * ((sin(timeSec * 2.1f + m.phase) + 1f) * 0.5f)
                        fillPaint.color = withAlpha(0xFFFFE07D.toInt(), glow * 0.45f)
                        canvas.drawCircle(x, y, m.radiusScale * 3.2f, fillPaint)
                        fillPaint.color = withAlpha(0xFFFFF8D6.toInt(), glow * 0.92f)
                        canvas.drawCircle(x, y, m.radiusScale * 1.1f, fillPaint)
                    }
                }

                WeatherAmbience.AUTUMN_LEAVES -> {
                    val palette = intArrayOf(0xFFE06D44.toInt(), 0xFFF29D4B.toInt(), 0xFFD9534F.toInt())
                    motes.forEachIndexed { idx, m ->
                        val y = ((m.ny + timeSec * (0.05f + m.speed * 0.035f)) % 1.05f) * h
                        val x = ((m.nx + sin(timeSec * 1.1f + m.phase) * 0.05f + 1f) % 1f) * w
                        fillPaint.color = withAlpha(palette[idx % palette.size], 0.72f)
                        canvas.save()
                        canvas.translate(x, y)
                        canvas.rotate((timeSec * 48f + idx * 42f) % 360f)
                        tempRect.set(-7.5f, -4f, 7.5f, 4f)
                        canvas.drawOval(tempRect, fillPaint)
                        canvas.restore()
                    }
                }

                WeatherAmbience.WINTER_SNOW -> {
                    motes.forEach { m ->
                        val y = ((m.ny + timeSec * (0.035f + m.speed * 0.025f)) % 1.05f) * h
                        val x = ((m.nx + sin(timeSec * 0.85f + m.phase) * 0.025f + 1f) % 1f) * w
                        fillPaint.color = withAlpha(if (isNight) 0xFFFFFFFF.toInt() else 0xFFDCEBFF.toInt(), 0.78f)
                        canvas.drawCircle(x, y, m.radiusScale * 1.35f, fillPaint)
                    }
                }

                WeatherAmbience.CLEAR -> Unit
            }
        }

        private fun withAlpha(argb: Int, alphaFraction: Float): Int {
            val a = (alphaFraction.coerceIn(0f, 1f) * 255f).toInt()
            return (argb and 0x00FFFFFF) or (a shl 24)
        }
    }

    companion object {
        private const val FRAME_INTERVAL_MS = 33L // Smooth ~30fps when visible, zero work when hidden
        private const val TAP_REACTION_COOLDOWN_MS = 2_200L // Restrained tap frequency on home screen
    }
}
