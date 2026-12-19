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
import com.example.data.QuirkKind
import com.example.data.RealWeatherCache
import com.example.data.SocialPosture
import com.example.data.TimeOfDayPhase
import com.example.data.WeatherAmbience
import com.example.sensory.LiveWeatherCondition
import com.example.sensory.LiveWeatherSnapshot
import com.example.sensory.LunarPhaseInfo
import com.example.sensory.computeLunarPhase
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

internal fun resolveWallpaperFaceStyle(
    happyTimer: Float,
    isCharging: Boolean,
    batteryPercent: Int,
    isNight: Boolean,
    isCornerRest: Boolean,
    isMusicActive: Boolean
): LumiCanvasFaceStyle = when {
    happyTimer > 0f -> LumiCanvasFaceStyle.HAPPY_PET
    (!isCharging && batteryPercent < 20) || (isNight && isCornerRest && !isMusicActive) -> LumiCanvasFaceStyle.SLEEPY
    else -> LumiCanvasFaceStyle.IDLE
}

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
        private val lumiRenderer = LumiCanvasRenderer()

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
        private var batteryPercent = 85
        private var batteryTempC = 27.0f
        private var isMusicActive = false
        private var isMannerMode = false
        private var lastAudioCheckMs = 0L
        private var liveWeather: LiveWeatherSnapshot? = null
        private var lastWeatherCheckMs = 0L
        private var lunarPhase: LunarPhaseInfo = computeLunarPhase()
        private var stormFlashAlpha = 0f
        private var nextStormFlashSec = 13.5f
        private var tempMeltFactor = 0f
        private var tempColdFactor = 0f
        private var musicGrooveFactor = 0f
        private var mannerQuietFactor = 0f
        private var prevMusicActive = false
        private var afterbeatTimer = 0f
        private var nookHopTimer = 0f
        private val batteryReceiverLock = Any()
        private var isBatteryReceiverRegistered = false
        private val chargeSparks = mutableListOf<WallpaperChargeSpark>()
        private var chargeSparkTimer = 0.25f

        private val batteryReceiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent == null) return
                isCharging = isChargingFromIntent(intent)
                batteryPercent = extractPercentFromIntent(intent)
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

        private fun extractPercentFromIntent(intent: Intent): Int {
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            return if (level >= 0 && scale > 0) {
                ((level * 100f) / scale.toFloat()).toInt().coerceIn(0, 100)
            } else {
                85
            }
        }

        private fun extractTempFromIntent(intent: Intent): Float {
            val raw = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 270)
            return if (raw > 0) (raw / 10f).coerceIn(5f, 55f) else 27.0f
        }

        private fun refreshLightweightAudioState(nowMs: Long) {
            if (nowMs - lastAudioCheckMs < 1_600L) return
            lastAudioCheckMs = nowMs
            val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            isMusicActive = runCatching { am.isMusicActive }.getOrDefault(false)
            isMannerMode = runCatching {
                val r = am.ringerMode
                r == AudioManager.RINGER_MODE_SILENT || r == AudioManager.RINGER_MODE_VIBRATE
            }.getOrDefault(false)
        }

        private fun refreshRealSkyCache(nowMs: Long, force: Boolean = false) {
            if (!force && nowMs - lastWeatherCheckMs < 60_000L) return
            lastWeatherCheckMs = nowMs
            // Automatically enforces the 3.5-hour hard expiry TTL -> falls back to seasonal ambience if stale
            liveWeather = RealWeatherCache.readFreshSnapshot(this@LumiLiveWallpaperService, nowMs)
            lunarPhase = computeLunarPhase(nowMs)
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
                        batteryPercent = extractPercentFromIntent(sticky)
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
                val nowMs = System.currentTimeMillis()
                snapshot = AmbientSnapshotCache.read(this@LumiLiveWallpaperService)
                registerBatteryReceiverSafely()
                lastAudioCheckMs = 0L
                refreshLightweightAudioState(nowMs)
                refreshRealSkyCache(nowMs, force = true)
                lastFrameMs = nowMs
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
                    val posture = snapshot.socialPosture
                    val isShy = posture == SocialPosture.SHY_WAIT || posture == SocialPosture.SOFT_SULK
                    val approachScale = when (posture) {
                        SocialPosture.SEEKING_ATTENTION -> 0.56f
                        SocialPosture.SHY_WAIT, SocialPosture.SOFT_SULK -> 0.28f
                        else -> 0.45f
                    }
                    happyTimer = if (isShy) 0.90f else 1.25f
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
                        // Gently drift partway toward the tap, tempered by Lumi's current mood posture
                        targetNormX = (normPosX + (tapFocusNormX - normPosX) * approachScale).coerceIn(0.24f, 0.76f)
                        targetNormY = (normPosY + (tapFocusNormY - normPosY) * (approachScale * 0.78f)).coerceIn(0.48f, 0.65f)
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
                            if (QuirkKind.NOOK_HOP in snapshot.activeQuirks) {
                                nookHopTimer = 0.52f
                            }
                        }
                        else -> {
                            activity = WallpaperActivity.GLANCE
                            stateTimer = 4.2f + Random.nextFloat() * 3.0f
                            val isNightNow = snapshot.timePreference.resolvePhase(
                                Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                            ) == TimeOfDayPhase.NIGHT
                            if (isNightNow && QuirkKind.MOON_GAZER in snapshot.activeQuirks && Random.nextFloat() < 0.65f) {
                                glanceTargetX = 0.52f
                                glanceTargetY = -0.42f
                            } else {
                                glanceTargetX = (Random.nextFloat() - 0.5f) * 1.1f
                                glanceTargetY = -0.35f + Random.nextFloat() * 0.42f
                            }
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

            val nowMs = System.currentTimeMillis()
            refreshLightweightAudioState(nowMs)
            refreshRealSkyCache(nowMs, force = false)

            // Silent distant storm shimmer (only when fresh real-world weather reports STORM)
            if (liveWeather?.condition == LiveWeatherCondition.STORM) {
                if (stormFlashAlpha > 0f) {
                    stormFlashAlpha = (stormFlashAlpha - dt * 0.65f).coerceAtLeast(0f)
                }
                nextStormFlashSec -= dt
                if (nextStormFlashSec <= 0f) {
                    stormFlashAlpha = 0.095f
                    nextStormFlashSec = 11.5f + Random.nextFloat() * 14f
                }
            } else {
                stormFlashAlpha = (stormFlashAlpha - dt * 1.4f).coerceAtLeast(0f)
            }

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
            if (prevMusicActive && !isMusicActive && QuirkKind.AFTERBEAT_SWAY in snapshot.activeQuirks) {
                afterbeatTimer = 30f
            } else if (isMusicActive) {
                afterbeatTimer = 0f
            }
            prevMusicActive = isMusicActive
            if (afterbeatTimer > 0f) afterbeatTimer = (afterbeatTimer - dt).coerceAtLeast(0f)
            if (nookHopTimer > 0f) nookHopTimer = (nookHopTimer - dt).coerceAtLeast(0f)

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
            if (canvas.width <= 1 || canvas.height <= 1) return
            val w = canvas.width.toFloat()
            val h = canvas.height.toFloat()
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

            // Quiet astronomical moon at night (gracefully clear of lock-screen clock, subtle swipe parallax)
            if (isNight) {
                val moonX = w * 0.82f + parallaxPx * 0.65f
                val moonY = h * 0.20f
                val moonR = (minDim * 0.052f).coerceIn(18f, 34f)
                val illum = lunarPhase.illumination.coerceIn(0f, 1f)
                val haloScale = 0.28f + illum * 0.92f
                val haloR = moonR * (3.1f + illum * 1.1f)
                fillPaint.shader = RadialGradient(
                    moonX, moonY, haloR,
                    intArrayOf(withAlpha(0xFFFFF4D2.toInt(), 0.25f * haloScale), Color.TRANSPARENT),
                    floatArrayOf(0f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawCircle(moonX, moonY, haloR, fillPaint)
                fillPaint.shader = null
                fillPaint.color = withAlpha(0xFF1A2847.toInt(), 0.22f)
                canvas.drawCircle(moonX, moonY, moonR * 0.98f, fillPaint)

                canvas.save()
                canvas.translate(moonX, moonY)
                canvas.rotate(if (lunarPhase.isWaxing) 12f else -14f)
                when {
                    illum < 0.04f -> {
                        strokePaint.shader = null
                        strokePaint.color = withAlpha(0xFFDDEAFF.toInt(), 0.18f)
                        strokePaint.strokeWidth = 2.0f
                        canvas.drawCircle(0f, 0f, moonR * 0.98f, strokePaint)
                    }
                    illum > 0.96f -> {
                        fillPaint.color = withAlpha(0xFFFFF7DE.toInt(), 0.92f)
                        canvas.drawCircle(0f, 0f, moonR, fillPaint)
                    }
                    else -> {
                        val c = 0.5522848f
                        val dir = if (lunarPhase.isWaxing) 1f else -1f
                        val tx = dir * (1f - 2f * illum) * moonR
                        fillPaint.color = withAlpha(0xFFFFF7DE.toInt(), 0.90f)
                        tempPath.reset()
                        tempPath.moveTo(0f, -moonR)
                        tempPath.cubicTo(dir * c * moonR, -moonR, dir * moonR, -c * moonR, dir * moonR, 0f)
                        tempPath.cubicTo(dir * moonR, c * moonR, dir * c * moonR, moonR, 0f, moonR)
                        tempPath.cubicTo(tx * c, moonR, tx, c * moonR, tx, 0f)
                        tempPath.cubicTo(tx, -c * moonR, tx * c, -moonR, 0f, -moonR)
                        tempPath.close()
                        canvas.drawPath(tempPath, fillPaint)
                    }
                }
                canvas.restore()
            }

            // Real-world overcast silver veil & silent rare storm sky shimmer (only when cache is fresh)
            val activeLiveCondition = liveWeather?.takeIf { it.isFresh() }?.condition
            if (activeLiveCondition == LiveWeatherCondition.CLOUDY ||
                activeLiveCondition == LiveWeatherCondition.STORM
            ) {
                val veilAlpha = if (activeLiveCondition == LiveWeatherCondition.STORM) {
                    if (isNight) 0.15f else 0.13f
                } else {
                    if (isNight) 0.08f else 0.09f
                }
                val veilColor = if (isNight) 0xFF1C2740.toInt() else 0xFFC5D2E4.toInt()
                fillPaint.shader = LinearGradient(
                    0f, 0f, 0f, h * 0.72f,
                    intArrayOf(withAlpha(veilColor, veilAlpha), Color.TRANSPARENT),
                    floatArrayOf(0f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 0f, w, h * 0.72f, fillPaint)
                fillPaint.shader = null
            }
            if (stormFlashAlpha > 0.005f) {
                fillPaint.shader = RadialGradient(
                    w * 0.74f, h * 0.14f, minDim * 0.95f,
                    intArrayOf(withAlpha(0xFFEAF3FF.toInt(), stormFlashAlpha), Color.TRANSPARENT),
                    floatArrayOf(0f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 0f, w, h * 0.65f, fillPaint)
                fillPaint.shader = null
            }

            // Autonomous living position comfortably below the lock-screen clock
            val isLowBattery = !isCharging && batteryPercent < 20
            val coldScale = 1f - tempColdFactor * 0.075f
            val radius = (minDim * 0.21f).coerceIn(78f, 195f) * coldScale
            val bobAmp = when {
                tempMeltFactor > 0.35f -> 0.024f
                isLowBattery -> 0.028f
                activity == WallpaperActivity.CORNER_REST -> 0.032f
                else -> 0.062f
            }
            val bobY = sin(timeSec * 1.35f) * (radius * bobAmp)
            val afterbeatFade = (afterbeatTimer / 30f).coerceIn(0f, 1f) * 0.34f
            val musicBeatWave = sin(timeSec * 3.6f)
            val afterbeatWave = sin(timeSec * 2.8f)
            val musicSwayX = musicBeatWave * (radius * 0.18f) * musicGrooveFactor +
                afterbeatWave * (radius * 0.08f) * afterbeatFade
            val musicHopY = -abs(musicBeatWave) * (radius * 0.125f) * musicGrooveFactor -
                abs(afterbeatWave) * (radius * 0.04f) * afterbeatFade
            val nookHopY = if (nookHopTimer > 0f) {
                val hp = 1f - (nookHopTimer / 0.52f).coerceIn(0f, 1f)
                -sin(hp * PI.toFloat()) * (radius * 0.18f)
            } else {
                0f
            }
            val cx = (w * normPosX + sin(timeSec * 0.42f) * (radius * 0.055f) + musicSwayX + parallaxPx)
                .coerceIn(radius * 1.15f, (w - radius * 1.15f).coerceAtLeast(radius * 1.15f))
            val cy = h * normPosY + bobY + musicHopY + nookHopY + tempMeltFactor * (radius * 0.20f)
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

            // Weather overlay: prefers fresh real-world weather (<3.5h TTL) when enabled, else falls back to seasonal ambience
            val weather = activeLiveCondition?.toWeatherAmbience()
                ?: snapshot.weatherPreference.resolve(Calendar.getInstance().get(Calendar.MONTH))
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
            val musicBounce = cos(timeSec * 7.2f) * 0.062f * musicGrooveFactor
            val scaleX = breath + restCozyFactor * 0.045f + tempMeltFactor * 0.22f + musicBounce +
                if (happyTimer > 0f) sin(timeSec * 15f) * 0.035f else 0f
            val scaleY = (2f - breath) - restCozyFactor * 0.045f - tempMeltFactor * 0.20f - musicBounce -
                if (happyTimer > 0f) sin(timeSec * 15f) * 0.035f else 0f

            // 3. Render Lumi via shared LumiCanvasRenderer (exact parity with main sanctuary & peek overlay)
            val blinkPhase = timeSec % 4.6f
            val blinkProgress = if (blinkPhase < 0.18f) {
                sin((blinkPhase / 0.18f) * PI.toFloat())
            } else {
                0f
            }
            lumiRenderer.drawLumi(
                canvas = canvas,
                snapshot = snapshot,
                cx = cx,
                cy = cy,
                radius = radius,
                scaleX = scaleX,
                scaleY = scaleY,
                tiltDeg = sin(timeSec * 3.6f) * 11.5f * musicGrooveFactor +
                    sin(timeSec * 2.8f) * 5.2f * afterbeatFade,
                gazeX = gazeX,
                gazeY = gazeY,
                blinkProgress = blinkProgress,
                drowsyLidAmount = (maxOf(restCozyFactor * 0.72f, if (isLowBattery) 0.65f else 0f) - musicGrooveFactor * 0.50f).coerceAtLeast(0f),
                faceStyle = resolveWallpaperFaceStyle(
                    happyTimer = happyTimer,
                    isCharging = isCharging,
                    batteryPercent = batteryPercent,
                    isNight = isNight,
                    isCornerRest = activity == WallpaperActivity.CORNER_REST,
                    isMusicActive = isMusicActive
                ),
                timeSec = timeSec,
                softOuterBloomAlpha = 0f,
                mannerAlphaScale = mannerAlphaScale,
                charmScale = 1f
            )

            // Gentle rising musical sparkles floating above Lumi while music is playing
            if (musicGrooveFactor > 0.35f) {
                fillPaint.shader = null
                for (i in 0 until 3) {
                    val phase = (timeSec * 0.58f + i * 0.34f) % 1f
                    val lift = phase * radius * 1.45f
                    val side = if (i % 2 == 0) 1f else -1f
                    val sx = cx + side * radius * (0.42f + 0.22f * i) + sin(timeSec * 2.8f + i * 1.9f) * radius * 0.12f
                    val sy = cy - radius * 0.72f - lift
                    val spAlpha = sin(phase * PI.toFloat()).coerceIn(0f, 1f) * musicGrooveFactor * mannerAlphaScale
                    if (i == 1) {
                        lumiRenderer.drawFourPointStar(canvas, sx, sy, radius * 0.075f, withAlpha(0xFFFFE599.toInt(), spAlpha * 0.92f))
                    } else {
                        fillPaint.color = withAlpha(haloArgb, spAlpha * 0.55f)
                        canvas.drawCircle(sx, sy, radius * 0.085f, fillPaint)
                        fillPaint.color = withAlpha(Color.WHITE, spAlpha * 0.92f)
                        canvas.drawCircle(sx, sy, radius * 0.038f, fillPaint)
                    }
                }
            }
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
