package com.example.ambient

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.Choreographer
import android.view.MotionEvent
import android.view.View
import androidx.core.graphics.ColorUtils
import com.example.data.AmbientSnapshot
import com.example.data.SocialPosture
import com.example.data.TimeOfDayPhase
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

enum class PeekEdge {
    LEFT,
    RIGHT
}

enum class PeekStyle {
    CURIOUS_EDGE,
    SHADE_SLEEPY
}

internal data class PeekPostureProfile(
    val peekDepthRatio: Float,
    val holdDurationDeltaSec: Float
)

internal fun resolveAppPeekStyle(
    hourOfDay: Int,
    isCharging: Boolean,
    batteryPercent: Int
): PeekStyle = if (
    (!isCharging && batteryPercent < 20) ||
    TimeOfDayPhase.fromHour(hourOfDay) == TimeOfDayPhase.NIGHT
) {
    PeekStyle.SHADE_SLEEPY
} else {
    PeekStyle.CURIOUS_EDGE
}

internal fun resolvePeekPostureProfile(
    posture: SocialPosture,
    style: PeekStyle
): PeekPostureProfile = when (posture) {
    SocialPosture.SHY_WAIT, SocialPosture.SOFT_SULK -> PeekPostureProfile(
        peekDepthRatio = 0.38f,
        holdDurationDeltaSec = -0.55f
    )
    SocialPosture.SEEKING_ATTENTION -> PeekPostureProfile(
        peekDepthRatio = 0.56f,
        holdDurationDeltaSec = 0.55f
    )
    SocialPosture.OPEN_WARM, SocialPosture.SELF_ABSORBED -> PeekPostureProfile(
        peekDepthRatio = if (style == PeekStyle.SHADE_SLEEPY) 0.44f else 0.50f,
        holdDurationDeltaSec = 0f
    )
}

/**
 * Lightweight, silent Canvas View rendering Lumi peeking gently from a screen edge.
 * Delegates all creature rendering to the shared LumiCanvasRenderer so body translucency,
 * radial aura glow, pure-white pill eyes, growth motifs, and LightCharm match the main
 * app and live wallpaper seamlessly.
 */
@SuppressLint("ViewConstructor")
class LumiPeekOverlayView(
    context: Context,
    private val snapshot: AmbientSnapshot,
    private val edge: PeekEdge,
    private val style: PeekStyle,
    private val hapticsEnabled: Boolean,
    private val isMannerMode: Boolean = false,
    private val onEyeContact: () -> Unit = {},
    private val onTouchableChanged: (Boolean) -> Unit = {},
    private val onFinished: () -> Unit
) : View(context) {

    private enum class Phase {
        ENTERING,
        HOLDING,
        STARTLED,
        EXITING,
        DONE
    }

    private val density = resources.displayMetrics.density
    private val renderer = LumiCanvasRenderer()
    private val sparklePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val postureProfile = resolvePeekPostureProfile(snapshot.socialPosture, style)

    private val holdDurationSec: Float = (when (style) {
        PeekStyle.CURIOUS_EDGE -> 3.3f + Random.nextFloat() * 1.4f
        PeekStyle.SHADE_SLEEPY -> 3.9f + Random.nextFloat() * 0.9f
    } + postureProfile.holdDurationDeltaSec).coerceAtLeast(2.2f)

    private var phase = Phase.ENTERING
    private var lastReportedTouchable = false
    private var phaseElapsedSec = 0f
    private var totalElapsedSec = 0f
    private var lastFrameNanos = 0L
    private var running = false
    private var finishDispatched = false

    private var lastBodyCenterX = 0f
    private var lastBodyCenterY = 0f
    private var lastBodyRadius = 28f * density
    private var startledFromProgress = 1f

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!running) return
            val dt = if (lastFrameNanos == 0L) {
                0.016f
            } else {
                ((frameTimeNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
            }
            lastFrameNanos = frameTimeNanos
            stepSimulation(dt)
            invalidate()
            if (running) {
                Choreographer.getInstance().postFrameCallback(this)
            }
        }
    }

    init {
        isClickable = true
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        startAnimation()
    }

    override fun onDetachedFromWindow() {
        stopAnimation()
        super.onDetachedFromWindow()
    }

    fun startAnimation() {
        if (running || phase == Phase.DONE) return
        running = true
        lastFrameNanos = 0L
        Choreographer.getInstance().postFrameCallback(frameCallback)
    }

    fun stopAnimation() {
        running = false
        Choreographer.getInstance().removeFrameCallback(frameCallback)
    }

    private fun setPhase(newPhase: Phase) {
        if (phase == newPhase) return
        phase = newPhase
        val shouldBeTouchable = phase == Phase.HOLDING
        if (lastReportedTouchable != shouldBeTouchable) {
            lastReportedTouchable = shouldBeTouchable
            onTouchableChanged(shouldBeTouchable)
        }
    }

    fun triggerEscape() {
        if (phase == Phase.DONE || phase == Phase.EXITING) return
        startledFromProgress = currentSlideProgress()
        setPhase(Phase.EXITING)
        phaseElapsedSec = 0f
    }

    private fun triggerStartled() {
        if (phase == Phase.STARTLED || phase == Phase.EXITING || phase == Phase.DONE) return
        startledFromProgress = currentSlideProgress()
        setPhase(Phase.STARTLED)
        phaseElapsedSec = 0f
        onEyeContact()
        if (hapticsEnabled) {
            playGentleTapHaptic()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (phase != Phase.HOLDING) return false
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            val dist = hypot(event.x - lastBodyCenterX, event.y - lastBodyCenterY)
            if (dist <= lastBodyRadius * 1.48f) {
                triggerStartled()
                return true
            }
        }
        return false
    }

    private fun stepSimulation(dt: Float) {
        totalElapsedSec += dt
        phaseElapsedSec += dt
        when (phase) {
            Phase.ENTERING -> {
                if (phaseElapsedSec >= ENTER_DURATION_SEC) {
                    setPhase(Phase.HOLDING)
                    phaseElapsedSec = 0f
                }
            }
            Phase.HOLDING -> {
                if (phaseElapsedSec >= holdDurationSec) {
                    startledFromProgress = 1f
                    setPhase(Phase.EXITING)
                    phaseElapsedSec = 0f
                }
            }
            Phase.STARTLED -> {
                if (phaseElapsedSec >= STARTLED_DURATION_SEC) {
                    finishSafely()
                }
            }
            Phase.EXITING -> {
                if (phaseElapsedSec >= EXIT_DURATION_SEC) {
                    finishSafely()
                }
            }
            Phase.DONE -> Unit
        }
    }

    private fun finishSafely() {
        setPhase(Phase.DONE)
        stopAnimation()
        if (!finishDispatched) {
            finishDispatched = true
            post { onFinished() }
        }
    }

    private fun currentSlideProgress(): Float {
        return when (phase) {
            Phase.ENTERING -> {
                val t = (phaseElapsedSec / ENTER_DURATION_SEC).coerceIn(0f, 1f)
                val inv = 1f - t
                1f - inv * inv * inv
            }
            Phase.HOLDING -> 1f
            Phase.STARTLED -> {
                val t = (phaseElapsedSec / STARTLED_DURATION_SEC).coerceIn(0f, 1f)
                if (t < 0.34f) {
                    val pop = sin((t / 0.34f) * PI.toFloat())
                    (startledFromProgress + pop * 0.14f).coerceAtMost(1.16f)
                } else {
                    val fleeT = ((t - 0.34f) / 0.66f).coerceIn(0f, 1f)
                    startledFromProgress * (1f - fleeT * fleeT)
                }
            }
            Phase.EXITING -> {
                val t = (phaseElapsedSec / EXIT_DURATION_SEC).coerceIn(0f, 1f)
                startledFromProgress * (1f - t * t)
            }
            Phase.DONE -> 0f
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0 || phase == Phase.DONE) return

        val slide = currentSlideProgress()
        if (slide <= 0.005f) return

        // Compact radius matched to tightened overlay window so outer aura and charms fade to 0 alpha unclipped
        val radius = (minOf(width * 0.33f, height * 0.23f)).coerceIn(22f * density, 28.5f * density)
        val breathWave = sin(totalElapsedSec * if (style == PeekStyle.SHADE_SLEEPY) 1.55f else 2.0f) +
            0.22f * sin(totalElapsedSec * 3.8f - 0.6f)
        val isStartled = phase == Phase.STARTLED

        val scaleX = when {
            isStartled -> 0.93f + sin((phaseElapsedSec * 36f).coerceAtMost(12f)) * 0.07f
            style == PeekStyle.SHADE_SLEEPY -> 1.07f + breathWave * 0.024f
            else -> 1.0f + breathWave * 0.024f
        }
        val scaleY = when {
            isStartled -> 1.09f
            style == PeekStyle.SHADE_SLEEPY -> 0.92f - breathWave * 0.022f
            else -> 1.0f - breathWave * 0.024f
        }

        // Slide smoothly out from behind the physical screen bezel (~half-body peeking, posture-modulated)
        val hiddenOffset = -radius * 1.55f
        val peekedOffset = radius * postureProfile.peekDepthRatio
        val edgeDist = hiddenOffset + (peekedOffset - hiddenOffset) * slide

        val shakeX = if (isStartled && phaseElapsedSec < 0.16f) {
            sin(phaseElapsedSec * 92f) * 3.4f * density
        } else {
            0f
        }
        val bobY = if (isStartled) {
            -sin((phaseElapsedSec / STARTLED_DURATION_SEC).coerceIn(0f, 1f) * PI.toFloat()) * 6.5f * density
        } else {
            sin(totalElapsedSec * 1.85f) * 2.4f * density
        }

        val cx = when (edge) {
            PeekEdge.LEFT -> edgeDist + shakeX
            PeekEdge.RIGHT -> width - edgeDist + shakeX
        }
        // Slightly below vertical center to give top charms & halo extra unclipped headroom
        val cy = height * 0.52f + bobY

        lastBodyCenterX = cx
        lastBodyCenterY = cy
        lastBodyRadius = radius

        val lookDir = if (edge == PeekEdge.LEFT) 1f else -1f
        val tiltDeg = when {
            isStartled -> -lookDir * 13f
            style == PeekStyle.SHADE_SLEEPY -> lookDir * (6f + sin(totalElapsedSec * 1.1f) * 2.0f)
            else -> lookDir * (10f + sin(totalElapsedSec * 1.35f) * 4.2f)
        }

        // Spherical 3D gaze directed out toward the screen so both white pill eyes peek clearly
        val gazeX = when {
            isStartled -> lookDir * 0.52f
            style == PeekStyle.SHADE_SLEEPY -> lookDir * 0.46f
            else -> (lookDir * 0.58f + sin(totalElapsedSec * 1.65f) * 0.22f).coerceIn(-0.92f, 0.92f)
        }
        val gazeY = when {
            isStartled -> -0.10f
            style == PeekStyle.SHADE_SLEEPY -> 0.14f
            else -> cos(totalElapsedSec * 1.15f) * 0.22f
        }

        // Natural soft blink cycle while curious
        val blinkPhase = totalElapsedSec % 3.4f
        val blinkProgress = if (style == PeekStyle.CURIOUS_EDGE && !isStartled && blinkPhase < 0.17f) {
            sin((blinkPhase / 0.17f) * PI.toFloat())
        } else {
            0f
        }

        val faceStyle = when {
            isStartled -> LumiCanvasFaceStyle.SURPRISED
            style == PeekStyle.SHADE_SLEEPY -> LumiCanvasFaceStyle.SLEEPY
            else -> LumiCanvasFaceStyle.IDLE
        }

        renderer.drawLumi(
            canvas = canvas,
            snapshot = snapshot,
            cx = cx,
            cy = cy,
            radius = radius,
            scaleX = scaleX,
            scaleY = scaleY,
            tiltDeg = tiltDeg,
            gazeX = gazeX,
            gazeY = gazeY,
            blinkProgress = blinkProgress,
            drowsyLidAmount = if (style == PeekStyle.SHADE_SLEEPY) 0.4f else 0f,
            faceStyle = faceStyle,
            timeSec = totalElapsedSec,
            softOuterBloomAlpha = (if (isMannerMode) 0.12f else 0.20f) * slide.coerceIn(0f, 1f),
            mannerAlphaScale = if (isMannerMode) 0.72f else 1f,
            charmScale = 0.86f
        )

        // Startled delicate white starlight droplets when poked
        if (isStartled) {
            val burst = (phaseElapsedSec / STARTLED_DURATION_SEC).coerceIn(0f, 1f)
            val alpha = ((1f - burst) * 220).toInt().coerceIn(0, 255)
            val baseColor = ColorUtils.setAlphaComponent(Color.WHITE, alpha)
            for (i in 0 until 3) {
                val angle = (-0.72f + i * 0.72f) + if (edge == PeekEdge.RIGHT) PI.toFloat() else 0f
                val dist = radius * (1.12f + burst * 0.56f)
                val sx = cx + cos(angle) * dist
                val sy = cy + sin(angle) * dist
                if (i == 1) {
                    renderer.drawFourPointStar(canvas, sx, sy, (3.4f - burst * 1.5f) * density, baseColor)
                } else {
                    sparklePaint.color = baseColor
                    canvas.drawCircle(sx, sy, (2.1f - burst * 1.0f) * density, sparklePaint)
                }
            }
        }
    }

    private fun playGentleTapHaptic() {
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                manager?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (vibrator?.hasVibrator() == true) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createOneShot(16L, 70))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(16L)
                }
            }
        }
    }

    companion object {
        private const val ENTER_DURATION_SEC = 0.28f
        private const val STARTLED_DURATION_SEC = 0.34f
        private const val EXIT_DURATION_SEC = 0.28f
    }
}
