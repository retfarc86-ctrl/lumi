package com.example.ambient

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.Handler
import android.os.Looper
import android.service.wallpaper.WallpaperService
import android.view.MotionEvent
import android.view.SurfaceHolder
import androidx.compose.ui.graphics.toArgb
import com.example.data.AmbientSnapshot
import com.example.data.AmbientSnapshotCache
import com.example.data.AuraColor
import com.example.data.LightCharm
import com.example.data.TimeOfDayPhase
import java.util.Calendar
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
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

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            setTouchEventsEnabled(true)
            snapshot = AmbientSnapshotCache.read(this@LumiLiveWallpaperService)
        }

        override fun onVisibilityChanged(visible: Boolean) {
            this.visible = visible
            handler.removeCallbacks(frameRunnable)
            if (visible) {
                snapshot = AmbientSnapshotCache.read(this@LumiLiveWallpaperService)
                lastFrameMs = System.currentTimeMillis()
                handler.post(frameRunnable)
            }
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            if (visible) {
                drawFrame()
            }
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            super.onSurfaceDestroyed(holder)
            visible = false
            handler.removeCallbacks(frameRunnable)
        }

        override fun onDestroy() {
            visible = false
            handler.removeCallbacks(frameRunnable)
            super.onDestroy()
        }

        override fun onTouchEvent(event: MotionEvent) {
            if (event.action == MotionEvent.ACTION_DOWN) {
                happyTimer = 1.45f
                rippleX = event.x
                rippleY = event.y
                rippleRadius = 24f
                rippleAlpha = 0.55f
            }
            super.onTouchEvent(event)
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
                    if (happyTimer > 0f) happyTimer = (happyTimer - dt).coerceAtLeast(0f)
                    if (rippleAlpha > 0f) {
                        rippleRadius += dt * 260f
                        rippleAlpha = (rippleAlpha - dt * 0.65f).coerceAtLeast(0f)
                    }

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

            // 1. Bright circadian porcelain backdrop (clean upper zone for lock-screen clock)
            val (topBg, midBg, botBg) = when (phase) {
                TimeOfDayPhase.MORNING -> Triple(0xFFF7FBFF.toInt(), 0xFFF0F7FF.toInt(), 0xFFE8F3FF.toInt())
                TimeOfDayPhase.DAY -> Triple(0xFFFFFFFF.toInt(), 0xFFFAFBFD.toInt(), 0xFFF4F8FE.toInt())
                TimeOfDayPhase.DUSK -> Triple(0xFFFFFBF6.toInt(), 0xFFFFF5EE.toInt(), 0xFFFDF0F4.toInt())
                TimeOfDayPhase.NIGHT -> Triple(0xFFEEF3FB.toInt(), 0xFFE7EEF9.toInt(), 0xFFDEE7F6.toInt())
            }
            fillPaint.shader = LinearGradient(
                0f, 0f, 0f, h,
                intArrayOf(topBg, midBg, botBg),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, w, h, fillPaint)

            // Position Lumi comfortably below the lock-screen clock (~57% height)
            val radius = (minDim * 0.21f).coerceIn(78f, 195f)
            val bobY = sin(timeSec * 1.35f) * (radius * 0.065f)
            val cx = w * 0.5f + sin(timeSec * 0.42f) * (radius * 0.08f)
            val cy = h * 0.57f + bobY
            val floorY = h * 0.75f

            val coreArgb = aura.bodyCore.toArgb()
            val edgeArgb = aura.bodyEdge.toArgb()
            val haloArgb = aura.haloGlow.toArgb()

            // Soft atmospheric bloom behind Lumi
            val bloomR = minDim * 0.58f
            fillPaint.shader = RadialGradient(
                cx, cy, bloomR,
                intArrayOf(withAlpha(haloArgb, 0.14f), withAlpha(edgeArgb, 0.04f), Color.TRANSPARENT),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx, cy, bloomR, fillPaint)

            // Subtle ambient motes
            fillPaint.shader = null
            motes.forEach { m ->
                val mx = ((m.nx + sin(timeSec * m.speed * 0.35f + m.phase) * 0.02f).coerceIn(0f, 1f)) * w
                val rawY = (m.ny - timeSec * m.speed * 0.01f) % 1f
                val my = (if (rawY < 0f) rawY + 1f else rawY) * h
                val twinkle = 0.16f + 0.32f * ((sin(timeSec * 1.5f + m.phase) + 1f) * 0.5f)
                fillPaint.color = withAlpha(haloArgb, twinkle)
                canvas.drawCircle(mx, my, m.radiusScale, fillPaint)
            }

            // Touch ripple feedback
            if (rippleAlpha > 0.01f) {
                strokePaint.shader = null
                strokePaint.color = withAlpha(haloArgb, rippleAlpha)
                strokePaint.strokeWidth = 3.5f
                canvas.drawCircle(rippleX, rippleY, rippleRadius, strokePaint)
            }

            // 2. Delicate floor shadow
            val shadowW = radius * 1.48f
            val shadowH = radius * 0.25f
            fillPaint.shader = RadialGradient(
                cx, floorY, shadowW * 0.58f,
                intArrayOf(withAlpha(coreArgb, 0.13f), Color.TRANSPARENT),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
            tempRect.set(cx - shadowW / 2f, floorY - shadowH / 2f, cx + shadowW / 2f, floorY + shadowH / 2f)
            canvas.drawOval(tempRect, fillPaint)

            // 3. Breathing translucent luminous sphere
            val breath = 1f + sin(timeSec * 1.85f) * 0.022f
            val scaleX = breath + if (happyTimer > 0f) sin(timeSec * 16f) * 0.04f else 0f
            val scaleY = (2f - breath) - if (happyTimer > 0f) sin(timeSec * 16f) * 0.04f else 0f

            // Slow peaceful gaze cycle
            val cycle = timeSec % 11f
            val gazeX = when {
                happyTimer > 0f -> 0f
                cycle < 4.5f -> 0f
                cycle < 7.5f -> 0.42f
                else -> -0.36f
            }
            val gazeY = if (cycle in 4.5f..9.5f) -0.18f else 0.02f

            canvas.save()
            canvas.translate(cx, cy)
            canvas.scale(scaleX, scaleY)

            // Misty outer halo
            val haloR = radius * 1.24f
            fillPaint.shader = RadialGradient(
                0f, 0f, haloR,
                intArrayOf(
                    withAlpha(haloArgb, 0.24f),
                    withAlpha(edgeArgb, 0.12f),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0.65f, 0.85f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(0f, 0f, haloR, fillPaint)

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

            // Soft top highlight
            fillPaint.shader = RadialGradient(
                -radius * 0.28f, -radius * 0.34f, radius * 0.72f,
                intArrayOf(withAlpha(Color.WHITE, 0.26f), withAlpha(Color.WHITE, 0.04f), Color.TRANSPARENT),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(0f, 0f, radius, fillPaint)

            // Rim sheen
            strokePaint.shader = LinearGradient(
                0f, -radius, 0f, radius,
                intArrayOf(withAlpha(Color.WHITE, 0.52f), withAlpha(edgeArgb, 0.32f), withAlpha(coreArgb, 0.25f)),
                null,
                Shader.TileMode.CLAMP
            )
            strokePaint.strokeWidth = 2.6f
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
                val openness = (1f - blinkAmt).coerceIn(0.08f, 1f)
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

            // 5. Equipped Light Charm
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

        private fun withAlpha(argb: Int, alphaFraction: Float): Int {
            val a = (alphaFraction.coerceIn(0f, 1f) * 255f).toInt()
            return (argb and 0x00FFFFFF) or (a shl 24)
        }
    }

    companion object {
        private const val FRAME_INTERVAL_MS = 33L // Smooth ~30fps when visible, zero work when hidden
    }
}
