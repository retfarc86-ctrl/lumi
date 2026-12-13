package com.example.ambient

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.Choreographer
import android.view.MotionEvent
import android.view.View
import androidx.core.graphics.ColorUtils
import com.example.data.AmbientSnapshot
import com.example.data.AuraColor
import com.example.data.GrowthStage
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

/**
 * Lightweight, silent Canvas View rendering Lumi peeking gently from a screen edge.
 * Runs Choreographer strictly during its brief 3-5s on-screen life and never plays audio.
 */
@SuppressLint("ViewConstructor")
class LumiPeekOverlayView(
    context: Context,
    private val snapshot: AmbientSnapshot,
    private val edge: PeekEdge,
    private val style: PeekStyle,
    private val hapticsEnabled: Boolean,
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
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val eyePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(232, 24, 38, 60)
        style = Paint.Style.FILL
    }
    private val eyeStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(226, 24, 38, 60)
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val sparklePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ovalRect = RectF()
    private val arcPath = Path()

    private val bodyCoreColor: Int
    private val bodyEdgeColor: Int
    private val haloGlowColor: Int
    private val cheekBlushColor: Int

    private val holdDurationSec: Float = when (style) {
        PeekStyle.CURIOUS_EDGE -> 3.3f + Random.nextFloat() * 1.4f
        PeekStyle.SHADE_SLEEPY -> 3.9f + Random.nextFloat() * 0.9f
    }

    private var phase = Phase.ENTERING
    private var phaseElapsedSec = 0f
    private var totalElapsedSec = 0f
    private var lastFrameNanos = 0L
    private var running = false
    private var finishDispatched = false

    private var lastBodyCenterX = 0f
    private var lastBodyCenterY = 0f
    private var lastBodyRadius = 32f * density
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
        val (fallbackCore, fallbackEdge, fallbackHalo, fallbackBlush) = resolveAuraPalette(snapshot.auraColor)
        bodyCoreColor = snapshot.dyedBodyCoreArgb ?: fallbackCore
        bodyEdgeColor = snapshot.dyedBodyEdgeArgb ?: fallbackEdge
        haloGlowColor = snapshot.dyedHaloGlowArgb ?: fallbackHalo
        cheekBlushColor = snapshot.dyedCheekBlushArgb ?: fallbackBlush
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

    fun triggerEscape() {
        if (phase == Phase.DONE || phase == Phase.EXITING) return
        startledFromProgress = currentSlideProgress()
        phase = Phase.EXITING
        phaseElapsedSec = 0f
    }

    private fun triggerStartled() {
        if (phase == Phase.STARTLED || phase == Phase.EXITING || phase == Phase.DONE) return
        startledFromProgress = currentSlideProgress()
        phase = Phase.STARTLED
        phaseElapsedSec = 0f
        if (hapticsEnabled) {
            playGentleTapHaptic()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            val dist = hypot(event.x - lastBodyCenterX, event.y - lastBodyCenterY)
            if (dist <= lastBodyRadius * 1.45f) {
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
                    phase = Phase.HOLDING
                    phaseElapsedSec = 0f
                }
            }
            Phase.HOLDING -> {
                if (phaseElapsedSec >= holdDurationSec) {
                    startledFromProgress = 1f
                    phase = Phase.EXITING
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
        phase = Phase.DONE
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
                    // Brief flinch & pop outward slightly before darting away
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

        val radius = (minOf(width, height) * 0.33f).coerceIn(24f * density, 38f * density)
        val breath = sin(totalElapsedSec * if (style == PeekStyle.SHADE_SLEEPY) 1.55f else 2.25f)
        val isStartled = phase == Phase.STARTLED

        val scaleX = if (isStartled) {
            val flinch = sin((phaseElapsedSec * 36f).coerceAtMost(12f)) * 0.08f
            0.94f + flinch
        } else if (style == PeekStyle.SHADE_SLEEPY) {
            1.08f + breath * 0.03f
        } else {
            1.0f + breath * 0.028f
        }

        val scaleY = if (isStartled) {
            1.08f
        } else if (style == PeekStyle.SHADE_SLEEPY) {
            0.90f - breath * 0.025f
        } else {
            1.0f - breath * 0.028f
        }

        // Half-body protrusion: Lumi hides behind the screen edge and peeks ~56% of its face out
        val hiddenOffset = -radius * 1.08f
        val peekedOffset = radius * (if (style == PeekStyle.SHADE_SLEEPY) 0.44f else 0.56f)
        val edgeDist = hiddenOffset + (peekedOffset - hiddenOffset) * slide

        val shakeX = if (isStartled && phaseElapsedSec < 0.16f) {
            sin(phaseElapsedSec * 92f) * 3.8f * density
        } else {
            0f
        }
        val bobY = if (isStartled) {
            -sin((phaseElapsedSec / STARTLED_DURATION_SEC).coerceIn(0f, 1f) * PI.toFloat()) * 7f * density
        } else {
            sin(totalElapsedSec * 1.9f) * 2.6f * density
        }

        val cx = when (edge) {
            PeekEdge.LEFT -> edgeDist + shakeX
            PeekEdge.RIGHT -> width - edgeDist + shakeX
        }
        val cy = height * 0.52f + bobY

        lastBodyCenterX = cx
        lastBodyCenterY = cy
        lastBodyRadius = radius

        val lookDir = if (edge == PeekEdge.LEFT) 1f else -1f
        val tiltDeg = when {
            isStartled -> -lookDir * 14f
            style == PeekStyle.SHADE_SLEEPY -> lookDir * (6f + sin(totalElapsedSec * 1.1f) * 2.2f)
            else -> lookDir * (10f + sin(totalElapsedSec * 1.4f) * 4.5f)
        }

        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(tiltDeg)
        canvas.scale(scaleX, scaleY)

        // 1. Soft atmospheric halo behind Lumi
        val haloR = radius * 1.62f
        paint.style = Paint.Style.FILL
        paint.shader = RadialGradient(
            0f,
            0f,
            haloR,
            intArrayOf(
                ColorUtils.setAlphaComponent(haloGlowColor, 128),
                ColorUtils.setAlphaComponent(haloGlowColor, 38),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(0f, 0f, haloR, paint)

        // 2. Translucent jelly body
        paint.shader = RadialGradient(
            -radius * 0.24f * lookDir,
            -radius * 0.28f,
            radius * 1.32f,
            intArrayOf(
                Color.argb(244, 255, 255, 255),
                ColorUtils.setAlphaComponent(bodyCoreColor, 236),
                ColorUtils.setAlphaComponent(bodyEdgeColor, 224)
            ),
            floatArrayOf(0f, 0.50f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(0f, 0f, radius, paint)
        paint.shader = null

        // 3. Subtle luminous inner core for evolved stages
        if (snapshot.growthStage != GrowthStage.SPROUT) {
            paint.color = ColorUtils.setAlphaComponent(Color.WHITE, 96)
            canvas.drawCircle(0f, radius * 0.04f, radius * 0.42f, paint)
        }

        // 4. Delicate glass rim highlight
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.25f * density
        paint.color = Color.argb(135, 255, 255, 255)
        canvas.drawCircle(0f, 0f, radius - 0.8f * density, paint)

        // 5. Top specular gloss crescent
        paint.style = Paint.Style.FILL
        paint.color = Color.argb(145, 255, 255, 255)
        ovalRect.set(
            -radius * 0.44f,
            -radius * 0.72f,
            radius * 0.24f,
            -radius * 0.36f
        )
        canvas.drawOval(ovalRect, paint)

        // 6. Face shifted slightly toward the visible screen side
        val faceShiftX = lookDir * radius * 0.16f
        val curiousSweepX = if (style == PeekStyle.CURIOUS_EDGE && !isStartled) {
            sin(totalElapsedSec * 1.75f) * radius * 0.08f
        } else {
            0f
        }
        val curiousSweepY = if (style == PeekStyle.CURIOUS_EDGE && !isStartled) {
            cos(totalElapsedSec * 1.15f) * radius * 0.06f
        } else {
            0f
        }

        val eyeSpacing = radius * 0.31f
        val eyeY = -radius * 0.02f + curiousSweepY
        val leftEyeX = faceShiftX - eyeSpacing + curiousSweepX
        val rightEyeX = faceShiftX + eyeSpacing + curiousSweepX

        // Soft cheek blush
        paint.color = ColorUtils.setAlphaComponent(cheekBlushColor, if (isStartled) 132 else 95)
        canvas.drawOval(
            leftEyeX - radius * 0.18f,
            eyeY + radius * 0.14f,
            leftEyeX + radius * 0.14f,
            eyeY + radius * 0.32f,
            paint
        )
        canvas.drawOval(
            rightEyeX - radius * 0.14f,
            eyeY + radius * 0.14f,
            rightEyeX + radius * 0.18f,
            eyeY + radius * 0.32f,
            paint
        )

        // Periodic natural blink while curious
        val blinkCycle = totalElapsedSec % 3.1f
        val isBlinking = style == PeekStyle.CURIOUS_EDGE && !isStartled && blinkCycle in 2.86f..2.98f

        when {
            style == PeekStyle.SHADE_SLEEPY && !isStartled -> {
                // Peaceful closed sleeping eye arcs
                eyeStrokePaint.strokeWidth = 2.0f * density
                drawSleepyEyeArc(canvas, leftEyeX, eyeY + radius * 0.03f, radius * 0.13f)
                drawSleepyEyeArc(canvas, rightEyeX, eyeY + radius * 0.03f, radius * 0.13f)
            }
            isBlinking -> {
                eyeStrokePaint.strokeWidth = 1.9f * density
                canvas.drawLine(
                    leftEyeX - radius * 0.11f,
                    eyeY,
                    leftEyeX + radius * 0.11f,
                    eyeY,
                    eyeStrokePaint
                )
                canvas.drawLine(
                    rightEyeX - radius * 0.11f,
                    eyeY,
                    rightEyeX + radius * 0.11f,
                    eyeY,
                    eyeStrokePaint
                )
            }
            else -> {
                val eyeR = radius * if (isStartled) 0.135f else 0.112f
                canvas.drawCircle(leftEyeX, eyeY, eyeR, eyePaint)
                canvas.drawCircle(rightEyeX, eyeY, eyeR, eyePaint)
                // Tiny starlight eye catchlights
                paint.color = Color.argb(235, 255, 255, 255)
                val glintR = eyeR * 0.38f
                canvas.drawCircle(leftEyeX - eyeR * 0.28f, eyeY - eyeR * 0.30f, glintR, paint)
                canvas.drawCircle(rightEyeX - eyeR * 0.28f, eyeY - eyeR * 0.30f, glintR, paint)
            }
        }

        // Startled little sparkle droplets bursting gently around Lumi when poked
        if (isStartled) {
            val burst = (phaseElapsedSec / STARTLED_DURATION_SEC).coerceIn(0f, 1f)
            val alpha = ((1f - burst) * 215).toInt().coerceIn(0, 255)
            sparklePaint.color = ColorUtils.setAlphaComponent(Color.WHITE, alpha)
            for (i in 0 until 3) {
                val angle = (-0.75f + i * 0.72f) + if (edge == PeekEdge.RIGHT) PI.toFloat() else 0f
                val dist = radius * (1.05f + burst * 0.55f)
                val sx = cos(angle) * dist
                val sy = sin(angle) * dist
                canvas.drawCircle(sx, sy, (2.4f - burst * 1.2f) * density, sparklePaint)
            }
        }

        canvas.restore()
    }

    private fun drawSleepyEyeArc(canvas: Canvas, cx: Float, cy: Float, halfW: Float) {
        arcPath.reset()
        arcPath.moveTo(cx - halfW, cy - halfW * 0.12f)
        arcPath.quadTo(cx, cy + halfW * 0.52f, cx + halfW, cy - halfW * 0.12f)
        canvas.drawPath(arcPath, eyeStrokePaint)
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

    private fun resolveAuraPalette(aura: AuraColor): IntArray {
        return when (aura) {
            AuraColor.MOONBEAM -> intArrayOf(
                Color.rgb(184, 224, 255),
                Color.rgb(112, 174, 245),
                Color.rgb(142, 204, 255),
                Color.rgb(255, 174, 198)
            )
            AuraColor.SKY_CYAN -> intArrayOf(
                Color.rgb(174, 242, 248),
                Color.rgb(88, 198, 224),
                Color.rgb(122, 226, 244),
                Color.rgb(255, 182, 200)
            )
            AuraColor.PEACH_GLOW -> intArrayOf(
                Color.rgb(255, 214, 196),
                Color.rgb(245, 152, 134),
                Color.rgb(255, 196, 172),
                Color.rgb(255, 146, 168)
            )
            AuraColor.LAVENDER -> intArrayOf(
                Color.rgb(220, 204, 255),
                Color.rgb(158, 134, 236),
                Color.rgb(196, 174, 255),
                Color.rgb(255, 172, 212)
            )
            AuraColor.MINT_DEW -> intArrayOf(
                Color.rgb(188, 248, 222),
                Color.rgb(102, 208, 174),
                Color.rgb(142, 236, 204),
                Color.rgb(255, 186, 196)
            )
        }
    }

    companion object {
        private const val ENTER_DURATION_SEC = 0.28f
        private const val STARTLED_DURATION_SEC = 0.34f
        private const val EXIT_DURATION_SEC = 0.28f
    }
}
