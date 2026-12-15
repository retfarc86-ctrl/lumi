package com.example.ambient

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import androidx.compose.ui.graphics.toArgb
import com.example.data.AmbientSnapshot
import com.example.data.GrowthStage
import com.example.data.LightCharm
import com.example.data.PersonalityArchetype
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

enum class LumiCanvasFaceStyle {
    IDLE,
    SURPRISED,
    SLEEPY,
    HAPPY_PET
}

/**
 * Shared Android Canvas renderer for Lumi used by both LumiLiveWallpaperService and
 * LumiPeekOverlayView. Mirrors the exact bioluminescent multi-layer radial gradients,
 * subsurface glow, translucent rim sheen, pure-white glowing pill eyes (no dark pupils,
 * no mouth, no opaque cartoon outlines), evolution motifs, and LightCharm geometry
 * defined in CreatureDrawing.kt.
 */
class LumiCanvasRenderer {

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val tempRect = RectF()
    private val tempPath = Path()

    fun drawLumi(
        canvas: Canvas,
        snapshot: AmbientSnapshot,
        cx: Float,
        cy: Float,
        radius: Float,
        scaleX: Float,
        scaleY: Float,
        tiltDeg: Float,
        gazeX: Float,
        gazeY: Float,
        blinkProgress: Float,
        drowsyLidAmount: Float,
        faceStyle: LumiCanvasFaceStyle,
        timeSec: Float,
        softOuterBloomAlpha: Float = 0f,
        mannerAlphaScale: Float = 1f,
        charmScale: Float = 1f
    ) {
        if (radius <= 0.5f) return
        val aura = snapshot.auraColor
        val stage = snapshot.growthStage
        val personality = snapshot.personality

        val coreArgb = snapshot.dyedBodyCoreArgb ?: aura.bodyCore.toArgb()
        val edgeArgb = snapshot.dyedBodyEdgeArgb ?: aura.bodyEdge.toArgb()
        val haloArgb = snapshot.dyedHaloGlowArgb ?: aura.haloGlow.toArgb()
        val cheekArgb = snapshot.dyedCheekBlushArgb ?: aura.cheekBlush.toArgb()
        val eyeGlowArgb = aura.eyeGlow.toArgb()

        // Proportional stroke scale so thin lines stay gossamer-delicate at both wallpaper and peek sizes
        val strokeScale = (radius / 110f).coerceIn(0.45f, 1.35f)
        val clampedGazeX = gazeX.coerceIn(-1f, 1f)
        val clampedGazeY = gazeY.coerceIn(-1f, 1f)

        canvas.save()
        canvas.translate(cx, cy)

        // 0. Optional gentle ambient bloom radiating smoothly out into transparent space
        if (softOuterBloomAlpha > 0.005f) {
            val bloomR = radius * 1.92f
            fillPaint.shader = RadialGradient(
                0f, 0f, bloomR,
                intArrayOf(
                    withAlpha(haloArgb, softOuterBloomAlpha * mannerAlphaScale),
                    withAlpha(edgeArgb, softOuterBloomAlpha * 0.42f * mannerAlphaScale),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.56f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(0f, 0f, bloomR, fillPaint)
            fillPaint.shader = null
        }

        // 1. Behind-body Stage 3+/4 evolved personality motif & astral ring
        if (stage.stageNumber >= GrowthStage.RADIANT.stageNumber) {
            drawEvolutionBackdropMotif(
                canvas = canvas,
                radius = radius,
                edgeArgb = edgeArgb,
                haloArgb = haloArgb,
                cheekArgb = cheekArgb,
                stage = stage,
                personality = personality,
                timeSec = timeSec,
                strokeScale = strokeScale,
                alphaScale = mannerAlphaScale * charmScale
            )
        }

        canvas.save()
        canvas.rotate(tiltDeg)
        canvas.scale(scaleX, scaleY)

        // 2. Soft misty outer aura ring (matches CreatureDrawing.kt stops 0.64 / 0.84 / 1.0)
        val stageHaloScale = when (stage) {
            GrowthStage.SPROUT -> 1.0f
            GrowthStage.GLOW -> 1.05f
            GrowthStage.RADIANT -> 1.10f
            GrowthStage.ASTRAL -> 1.16f
        }
        val pulse = 1f + sin(timeSec * 2.0f) * 0.03f
        val haloR = radius * 1.24f * stageHaloScale * pulse
        fillPaint.shader = RadialGradient(
            0f, 0f, haloR,
            intArrayOf(
                withAlpha(haloArgb, 0.26f * mannerAlphaScale),
                withAlpha(edgeArgb, 0.15f * mannerAlphaScale),
                Color.TRANSPARENT
            ),
            floatArrayOf(0.64f, 0.84f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(0f, 0f, haloR, fillPaint)

        // 3. Main translucent luminous jelly-glass sphere (exact 5-stop gradient from CreatureDrawing.kt)
        fillPaint.shader = RadialGradient(
            clampedGazeX * radius * 0.08f,
            radius * 0.05f,
            radius,
            intArrayOf(
                coreArgb,
                withAlpha(coreArgb, 0.96f),
                withAlpha(edgeArgb, 0.92f),
                withAlpha(edgeArgb, 0.85f),
                withAlpha(haloArgb, 0.78f)
            ),
            floatArrayOf(0f, 0.56f, 0.82f, 0.96f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(0f, 0f, radius, fillPaint)

        // 4. Subsurface luminous core (always softly glowing, deepens with growth stage & personality)
        val corePulse = 0.88f + 0.12f * sin(timeSec * 2.4f)
        val coreRadius = radius * when (stage) {
            GrowthStage.SPROUT -> 0.36f
            GrowthStage.GLOW -> 0.44f
            GrowthStage.RADIANT -> 0.52f
            GrowthStage.ASTRAL -> 0.60f
        } * corePulse
        val coreCenterX = -clampedGazeX * radius * 0.08f
        val coreCenterY = radius * 0.22f
        val coreTint = when (personality) {
            PersonalityArchetype.AFFECTIONATE -> cheekArgb
            PersonalityArchetype.CURIOUS -> 0xFFFFE58F.toInt()
            PersonalityArchetype.SERENE -> 0xFFD5E4FF.toInt()
            PersonalityArchetype.HARMONIOUS -> 0xFFE3D7FF.toInt()
            PersonalityArchetype.SPROUTING -> Color.WHITE
        }
        val coreWhiteAlpha = when (stage) {
            GrowthStage.SPROUT -> 0.22f
            GrowthStage.GLOW -> 0.34f
            GrowthStage.RADIANT -> 0.42f
            GrowthStage.ASTRAL -> 0.50f
        }
        val coreTintAlpha = if (stage.stageNumber >= GrowthStage.GLOW.stageNumber) 0.24f else 0.14f
        fillPaint.shader = RadialGradient(
            coreCenterX, coreCenterY, coreRadius,
            intArrayOf(
                withAlpha(Color.WHITE, coreWhiteAlpha),
                withAlpha(coreTint, coreTintAlpha),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(coreCenterX, coreCenterY, coreRadius, fillPaint)

        // 5. Subtle lower bounce-light
        fillPaint.shader = RadialGradient(
            clampedGazeX * radius * 0.08f, radius * 0.68f, radius * 0.56f,
            intArrayOf(
                withAlpha(Color.WHITE, 0.22f),
                withAlpha(haloArgb, 0.12f),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(0f, 0f, radius * 0.96f, fillPaint)

        // 6. Soft diffused top dome highlight
        fillPaint.shader = RadialGradient(
            -radius * 0.28f, -radius * 0.36f, radius * 0.72f,
            intArrayOf(
                withAlpha(Color.WHITE, 0.34f),
                withAlpha(Color.WHITE, 0.07f),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(0f, 0f, radius, fillPaint)

        // 7. Delicate glossy jelly specular crescent + gem glint on upper-left dome
        tempPath.reset()
        tempPath.moveTo(-radius * 0.54f, -radius * 0.26f)
        tempPath.quadTo(
            -radius * 0.42f, -radius * 0.62f,
            -radius * 0.08f, -radius * 0.66f
        )
        strokePaint.shader = LinearGradient(
            -radius * 0.56f, 0f, -radius * 0.06f, 0f,
            intArrayOf(
                withAlpha(Color.WHITE, 0.08f),
                withAlpha(Color.WHITE, 0.48f),
                withAlpha(Color.WHITE, 0.12f)
            ),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        strokePaint.strokeWidth = radius * 0.064f
        canvas.drawPath(tempPath, strokePaint)
        strokePaint.shader = null

        fillPaint.shader = null
        fillPaint.color = withAlpha(Color.WHITE, 0.58f)
        canvas.drawCircle(-radius * 0.58f, -radius * 0.14f, radius * 0.035f, fillPaint)

        // 8. Soft translucent rim sheen (never a hard opaque outline)
        strokePaint.shader = LinearGradient(
            0f, -radius, 0f, radius,
            intArrayOf(
                withAlpha(Color.WHITE, if (stage.stageNumber >= 3) 0.66f else 0.54f),
                withAlpha(edgeArgb, 0.30f),
                withAlpha(Color.WHITE, 0.24f)
            ),
            null,
            Shader.TileMode.CLAMP
        )
        strokePaint.strokeWidth = (if (stage == GrowthStage.ASTRAL) 2.9f else 2.3f) * strokeScale
        canvas.drawCircle(0f, 0f, radius - strokePaint.strokeWidth * 0.5f, strokePaint)
        strokePaint.shader = null

        // 9. 3D-projected pure-white glowing pill eyes ONLY (no dark pupils, no cheeks, no mouth)
        drawFaceEyes(
            canvas = canvas,
            radius = radius,
            clampedGazeX = clampedGazeX,
            clampedGazeY = clampedGazeY,
            blinkProgress = blinkProgress,
            drowsyLidAmount = drowsyLidAmount,
            faceStyle = faceStyle,
            stage = stage,
            eyeGlowArgb = eyeGlowArgb,
            edgeArgb = edgeArgb
        )

        // 10. Equipped Light Charm (follows body tilt & squash, scaled subtly for peek size)
        if (snapshot.equippedCharm != LightCharm.NONE) {
            drawLightCharm(
                canvas = canvas,
                charm = snapshot.equippedCharm,
                radius = radius,
                haloArgb = haloArgb,
                timeSec = timeSec,
                strokeScale = strokeScale,
                charmScale = charmScale
            )
        }

        canvas.restore()

        // 11. Foreground orbiting sparkles for Stage 3+ & Stage 4 Astral constellation stars
        if (stage.stageNumber >= GrowthStage.RADIANT.stageNumber) {
            drawEvolutionForegroundMotif(
                canvas = canvas,
                radius = radius,
                edgeArgb = edgeArgb,
                cheekArgb = cheekArgb,
                stage = stage,
                personality = personality,
                timeSec = timeSec,
                alphaScale = mannerAlphaScale * charmScale
            )
        }

        canvas.restore()
    }

    private fun drawFaceEyes(
        canvas: Canvas,
        radius: Float,
        clampedGazeX: Float,
        clampedGazeY: Float,
        blinkProgress: Float,
        drowsyLidAmount: Float,
        faceStyle: LumiCanvasFaceStyle,
        stage: GrowthStage,
        eyeGlowArgb: Int,
        edgeArgb: Int
    ) {
        val faceX = clampedGazeX * radius * 0.34f
        val faceY = clampedGazeY * radius * 0.26f - radius * 0.12f
        val horizontalCompress = (1f - abs(clampedGazeX) * 0.20f).coerceIn(0.76f, 1f)
        val eyeSpacing = radius * 0.235f * horizontalCompress
        val eyeCurveTilt = clampedGazeX * -9f

        fillPaint.shader = null
        strokePaint.shader = null

        when (faceStyle) {
            LumiCanvasFaceStyle.HAPPY_PET -> {
                val arcW = radius * 0.24f * horizontalCompress
                val arcH = radius * 0.16f
                strokePaint.color = eyeGlowArgb
                strokePaint.strokeWidth = radius * 0.095f
                for (dir in listOf(-1f, 1f)) {
                    val ex = faceX + dir * eyeSpacing
                    val ey = faceY + dir * clampedGazeX * radius * 0.035f
                    tempPath.reset()
                    tempPath.moveTo(ex - arcW / 2f, ey + arcH * 0.3f)
                    tempPath.quadTo(ex, ey - arcH * 0.85f, ex + arcW / 2f, ey + arcH * 0.3f)
                    canvas.drawPath(tempPath, strokePaint)
                }
            }

            LumiCanvasFaceStyle.SLEEPY -> {
                val w = radius * 0.22f * horizontalCompress
                strokePaint.color = withAlpha(eyeGlowArgb, 0.92f)
                strokePaint.strokeWidth = radius * 0.085f
                for (dir in listOf(-1f, 1f)) {
                    val ex = faceX + dir * eyeSpacing
                    tempPath.reset()
                    tempPath.moveTo(ex - w / 2f, faceY + radius * 0.02f)
                    tempPath.quadTo(ex, faceY + radius * 0.12f, ex + w / 2f, faceY + radius * 0.02f)
                    canvas.drawPath(tempPath, strokePaint)
                }
            }

            LumiCanvasFaceStyle.IDLE, LumiCanvasFaceStyle.SURPRISED -> {
                val isSurprised = faceStyle == LumiCanvasFaceStyle.SURPRISED
                val basePillW = radius * if (isSurprised) 0.22f else 0.195f
                val basePillH = radius * if (isSurprised) 0.42f else 0.36f
                val combinedClosure = if (isSurprised) {
                    0f
                } else {
                    maxOf(blinkProgress, drowsyLidAmount * 0.62f).coerceIn(0f, 1f)
                }
                val openness = (1f - combinedClosure).coerceIn(0.08f, 1f)
                val pillH = basePillH * openness
                val glowPad = (radius * 0.032f).coerceAtLeast(1.6f)

                for (dir in listOf(-1f, 1f)) {
                    val ex = faceX + dir * eyeSpacing
                    val ey = faceY - dir * clampedGazeX * radius * 0.03f +
                        (if (isSurprised) 0f else drowsyLidAmount * radius * 0.035f)
                    val edgeProx = (abs(ex) / radius).coerceIn(0f, 0.85f)
                    val ew = basePillW * (1f - edgeProx * 0.24f)

                    canvas.save()
                    canvas.translate(ex, ey)
                    canvas.rotate(eyeCurveTilt)

                    // Soft white outer eye halo
                    fillPaint.color = withAlpha(eyeGlowArgb, 0.26f)
                    tempRect.set(
                        -ew / 2f - glowPad,
                        -pillH / 2f - glowPad,
                        ew / 2f + glowPad,
                        pillH / 2f + glowPad
                    )
                    canvas.drawRoundRect(tempRect, ew, ew, fillPaint)

                    // Pure-white glowing rounded pill eye
                    fillPaint.color = eyeGlowArgb
                    tempRect.set(-ew / 2f, -pillH / 2f, ew / 2f, pillH / 2f)
                    canvas.drawRoundRect(tempRect, ew / 2f, ew / 2f, fillPaint)

                    // Subtle crystalline catch-light glint (matches CreatureDrawing.kt)
                    if (openness > 0.45f) {
                        val glintAlpha = if (stage.stageNumber >= GrowthStage.GLOW.stageNumber) 0.34f else 0.20f
                        fillPaint.color = withAlpha(edgeArgb, glintAlpha)
                        canvas.drawCircle(
                            -ew * 0.14f + clampedGazeX * ew * 0.08f,
                            -pillH * 0.23f + clampedGazeY * pillH * 0.05f,
                            ew * 0.23f,
                            fillPaint
                        )
                    }

                    canvas.restore()
                }
            }
        }
    }

    private fun drawEvolutionBackdropMotif(
        canvas: Canvas,
        radius: Float,
        edgeArgb: Int,
        haloArgb: Int,
        cheekArgb: Int,
        stage: GrowthStage,
        personality: PersonalityArchetype,
        timeSec: Float,
        strokeScale: Float,
        alphaScale: Float
    ) {
        when (personality) {
            PersonalityArchetype.SERENE -> {
                val ringBreath = 1.24f + sin(timeSec * 1.4f) * 0.045f
                strokePaint.shader = SweepGradient(
                    0f, 0f,
                    intArrayOf(
                        Color.TRANSPARENT,
                        withAlpha(0xFF9FB8FF.toInt(), 0.36f * alphaScale),
                        withAlpha(Color.WHITE, 0.52f * alphaScale),
                        withAlpha(haloArgb, 0.28f * alphaScale),
                        Color.TRANSPARENT
                    ),
                    null
                )
                strokePaint.strokeWidth = 2.6f * strokeScale
                canvas.drawCircle(0f, 0f, radius * ringBreath, strokePaint)
                strokePaint.shader = null
            }

            PersonalityArchetype.HARMONIOUS, PersonalityArchetype.SPROUTING -> {
                canvas.save()
                canvas.rotate(timeSec * 14f)
                strokePaint.shader = SweepGradient(
                    0f, 0f,
                    intArrayOf(
                        withAlpha(edgeArgb, 0.34f * alphaScale),
                        withAlpha(0xFFC5B8FF.toInt(), 0.38f * alphaScale),
                        withAlpha(cheekArgb, 0.30f * alphaScale),
                        withAlpha(0xFF8BEFD5.toInt(), 0.30f * alphaScale),
                        withAlpha(edgeArgb, 0.34f * alphaScale)
                    ),
                    null
                )
                strokePaint.strokeWidth = 2.8f * strokeScale
                tempRect.set(-radius * 1.32f, -radius * 1.18f, radius * 1.32f, radius * 1.18f)
                canvas.drawOval(tempRect, strokePaint)
                strokePaint.shader = null
                canvas.restore()
            }

            PersonalityArchetype.AFFECTIONATE -> {
                val bloom = radius * (1.36f + sin(timeSec * 1.8f) * 0.04f)
                fillPaint.shader = RadialGradient(
                    0f, 0f, bloom,
                    intArrayOf(
                        Color.TRANSPARENT,
                        withAlpha(cheekArgb, 0.22f * alphaScale),
                        Color.TRANSPARENT
                    ),
                    floatArrayOf(0.68f, 0.86f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawCircle(0f, 0f, bloom, fillPaint)
                fillPaint.shader = null
            }

            PersonalityArchetype.CURIOUS -> {
                canvas.save()
                canvas.rotate(-18f)
                strokePaint.shader = null
                strokePaint.color = withAlpha(edgeArgb, 0.26f * alphaScale)
                strokePaint.strokeWidth = 1.8f * strokeScale
                tempRect.set(-radius * 1.38f, -radius * 0.56f, radius * 1.38f, radius * 0.56f)
                canvas.drawOval(tempRect, strokePaint)
                canvas.restore()
            }
        }

        // Stage 4 (Astral): delicate luminous outer constellation ring
        if (stage == GrowthStage.ASTRAL) {
            val outerR = radius * (1.42f + sin(timeSec * 1.5f) * 0.03f)
            strokePaint.shader = SweepGradient(
                0f, 0f,
                intArrayOf(
                    withAlpha(haloArgb, 0.30f * alphaScale),
                    withAlpha(Color.WHITE, 0.56f * alphaScale),
                    withAlpha(0xFFFFE599.toInt(), 0.36f * alphaScale),
                    withAlpha(edgeArgb, 0.28f * alphaScale),
                    withAlpha(haloArgb, 0.30f * alphaScale)
                ),
                null
            )
            strokePaint.strokeWidth = 2.0f * strokeScale
            canvas.drawCircle(0f, 0f, outerR, strokePaint)
            strokePaint.shader = null
        }
    }

    private fun drawEvolutionForegroundMotif(
        canvas: Canvas,
        radius: Float,
        edgeArgb: Int,
        cheekArgb: Int,
        stage: GrowthStage,
        personality: PersonalityArchetype,
        timeSec: Float,
        alphaScale: Float
    ) {
        fillPaint.shader = null
        val twoPi = 2f * PI.toFloat()

        when (personality) {
            PersonalityArchetype.CURIOUS -> {
                val tiltRad = -18f * (PI.toFloat() / 180f)
                for (i in 0 until 2) {
                    val angle = timeSec * 1.9f + i * PI.toFloat()
                    val rawX = cos(angle) * radius * 1.38f
                    val rawY = sin(angle) * radius * 0.56f
                    val rx = rawX * cos(tiltRad) - rawY * sin(tiltRad)
                    val ry = rawX * sin(tiltRad) + rawY * cos(tiltRad)
                    fillPaint.shader = RadialGradient(
                        rx, ry, radius * 0.17f,
                        intArrayOf(withAlpha(0xFFFFE58F.toInt(), 0.65f * alphaScale), Color.TRANSPARENT),
                        floatArrayOf(0f, 1f),
                        Shader.TileMode.CLAMP
                    )
                    canvas.drawCircle(rx, ry, radius * 0.17f, fillPaint)
                    fillPaint.shader = null
                    drawFourPointStar(canvas, rx, ry, radius * 0.09f, withAlpha(Color.WHITE, alphaScale))
                }
            }

            PersonalityArchetype.SERENE -> {
                val angle = timeSec * 0.55f - PI.toFloat() * 0.3f
                val px = cos(angle) * radius * 1.24f
                val py = sin(angle) * radius * 1.24f
                fillPaint.color = withAlpha(0xFFAEC5FF.toInt(), 0.44f * alphaScale)
                canvas.drawCircle(px, py, radius * 0.12f, fillPaint)
                fillPaint.color = withAlpha(Color.WHITE, 0.90f * alphaScale)
                canvas.drawCircle(px, py, radius * 0.052f, fillPaint)
            }

            PersonalityArchetype.AFFECTIONATE -> {
                for (i in 0 until 4) {
                    val angle = timeSec * 0.65f + i * (twoPi / 4f)
                    val orbitR = radius * (1.22f + sin(timeSec * 1.8f + i) * 0.08f)
                    val px = cos(angle) * orbitR
                    val py = sin(angle) * orbitR * 0.74f
                    val a = (0.42f + 0.34f * ((sin(timeSec * 2.2f + i) + 1f) * 0.5f)) * alphaScale
                    fillPaint.color = withAlpha(cheekArgb, a)
                    canvas.drawCircle(px, py, radius * 0.055f, fillPaint)
                    fillPaint.color = withAlpha(Color.WHITE, a * 0.75f)
                    canvas.drawCircle(px, py, radius * 0.024f, fillPaint)
                }
            }

            PersonalityArchetype.HARMONIOUS, PersonalityArchetype.SPROUTING -> {
                val prismColors = intArrayOf(edgeArgb, 0xFFC5B8FF.toInt(), cheekArgb)
                for (i in 0 until 3) {
                    val angle = timeSec * 0.85f + i * (twoPi / 3f)
                    val px = cos(angle) * radius * 1.28f
                    val py = sin(angle) * radius * 1.14f
                    fillPaint.color = withAlpha(prismColors[i], 0.52f * alphaScale)
                    canvas.drawCircle(px, py, radius * 0.09f, fillPaint)
                    fillPaint.color = withAlpha(Color.WHITE, 0.88f * alphaScale)
                    canvas.drawCircle(px, py, radius * 0.04f, fillPaint)
                }
            }
        }

        // Stage 4 Astral constellation stars
        if (stage == GrowthStage.ASTRAL) {
            for (i in 0 until 4) {
                val angle = -timeSec * 0.42f + i * (twoPi / 4f)
                val sx = cos(angle) * radius * 1.40f
                val sy = sin(angle) * radius * 1.40f
                val twinkle = (0.55f + 0.45f * ((sin(timeSec * 3.0f + i * 1.6f) + 1f) * 0.5f)) * alphaScale
                drawFourPointStar(
                    canvas = canvas,
                    cx = sx,
                    cy = sy,
                    size = radius * (0.06f + 0.028f * twinkle),
                    color = withAlpha(0xFFFFF1B8.toInt(), twinkle)
                )
            }
        }
    }

    private fun drawLightCharm(
        canvas: Canvas,
        charm: LightCharm,
        radius: Float,
        haloArgb: Int,
        timeSec: Float,
        strokeScale: Float,
        charmScale: Float
    ) {
        val bob = sin(timeSec * 2.5f) * (radius * 0.045f)
        fillPaint.shader = null
        strokePaint.shader = null

        when (charm) {
            LightCharm.NONE -> Unit

            LightCharm.DEW_DROP -> {
                val dx = radius * 0.05f
                val dy = -radius * 1.24f + bob
                val r = radius * 0.15f * charmScale
                tempPath.reset()
                tempPath.moveTo(dx, dy - r * 1.35f)
                tempPath.cubicTo(dx + r * 0.95f, dy - r * 0.1f, dx + r * 0.95f, dy + r * 1.05f, dx, dy + r * 1.05f)
                tempPath.cubicTo(dx - r * 0.95f, dy + r * 1.05f, dx - r * 0.95f, dy - r * 0.1f, dx, dy - r * 1.35f)
                tempPath.close()
                fillPaint.shader = LinearGradient(
                    dx, dy - r * 1.3f, dx, dy + r * 1.1f,
                    intArrayOf(Color.WHITE, 0xFFB5ECFF.toInt(), haloArgb),
                    null,
                    Shader.TileMode.CLAMP
                )
                canvas.drawPath(tempPath, fillPaint)
                fillPaint.shader = null
            }

            LightCharm.STAR_CROWN -> {
                val cy = -radius * 1.18f + bob
                drawFourPointStar(canvas, 0f, cy - radius * 0.07f, radius * 0.18f * charmScale, 0xFFFFC95C.toInt())
                drawFourPointStar(canvas, -radius * 0.29f, cy + radius * 0.05f, radius * 0.11f * charmScale, 0xFFFFE599.toInt())
                drawFourPointStar(canvas, radius * 0.29f, cy + radius * 0.05f, radius * 0.11f * charmScale, 0xFFFFE599.toInt())
            }

            LightCharm.CRESCENT_HALO -> {
                val hy = -radius * 1.23f + bob
                strokePaint.color = withAlpha(0xFFD5E1FF.toInt(), 0.78f)
                strokePaint.strokeWidth = 2.6f * strokeScale
                tempRect.set(
                    -radius * 0.44f * charmScale,
                    hy - radius * 0.09f * charmScale,
                    radius * 0.44f * charmScale,
                    hy + radius * 0.09f * charmScale
                )
                canvas.drawOval(tempRect, strokePaint)

                // Translucent crescent moon accent (drawn cleanly via path so no opaque cutout circle appears over transparent overlay)
                val mx = radius * 0.36f * charmScale
                val my = hy - radius * 0.08f * charmScale
                val mr = radius * 0.13f * charmScale
                tempPath.reset()
                tempPath.moveTo(mx, my - mr)
                tempPath.cubicTo(mx - mr * 0.92f, my - mr * 0.88f, mx - mr * 0.92f, my + mr * 0.88f, mx, my + mr)
                tempPath.cubicTo(mx - mr * 0.34f, my + mr * 0.60f, mx - mr * 0.34f, my - mr * 0.60f, mx, my - mr)
                tempPath.close()
                fillPaint.color = 0xFFA4BEFF.toInt()
                canvas.drawPath(tempPath, fillPaint)
            }

            LightCharm.FIREFLY_RING -> {
                val twoPi = 2f * PI.toFloat()
                for (i in 0 until 3) {
                    val angle = timeSec * 1.35f + i * (twoPi / 3f)
                    val ox = cos(angle) * radius * 1.28f
                    val oy = sin(angle) * radius * 0.42f - radius * 0.18f
                    val alpha = (0.48f + 0.52f * ((sin(angle) + 1f) * 0.5f)).coerceIn(0.35f, 1f)
                    fillPaint.color = withAlpha(0xFFFFDE7A.toInt(), 0.55f * alpha)
                    canvas.drawCircle(ox, oy, radius * 0.13f * charmScale, fillPaint)
                    fillPaint.color = withAlpha(Color.WHITE, 0.95f * alpha)
                    canvas.drawCircle(ox, oy, radius * 0.055f * charmScale, fillPaint)
                }
            }
        }
    }

    fun drawFourPointStar(canvas: Canvas, cx: Float, cy: Float, size: Float, color: Int) {
        val inner = size * 0.26f
        tempPath.reset()
        tempPath.moveTo(cx, cy - size)
        tempPath.lineTo(cx + inner, cy - inner)
        tempPath.lineTo(cx + size, cy)
        tempPath.lineTo(cx + inner, cy + inner)
        tempPath.lineTo(cx, cy + size)
        tempPath.lineTo(cx - inner, cy + inner)
        tempPath.lineTo(cx - size, cy)
        tempPath.lineTo(cx - inner, cy - inner)
        tempPath.close()
        fillPaint.shader = null
        fillPaint.color = color
        canvas.drawPath(tempPath, fillPaint)
    }

    private fun withAlpha(argb: Int, alphaFraction: Float): Int {
        val a = (alphaFraction.coerceIn(0f, 1f) * 255f).toInt()
        return (argb and 0x00FFFFFF) or (a shl 24)
    }
}
