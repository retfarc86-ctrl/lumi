package com.example.ui.creature

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import com.example.data.KeepsakeKind
import java.util.Calendar
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Deterministic visual parameters derived solely from a fragment's [seed] and [collectedMillis].
 * Guarantees every fragment—even consecutive drops of the same [KeepsakeKind]—has its own
 * recognizable tilt, scale, aspect proportion, subtle color refraction, and micro-mote constellation.
 */
data class KeepsakeVisualSpec(
    val tiltDeg: Float,
    val scaleJitter: Float,
    val aspectJitter: Float,
    val hueShift: Float,
    val facetSkew: Float,
    val moteCount: Int,
    val moteAngles: List<Float>,
    val moteDistances: List<Float>,
    val moteSizes: List<Float>,
    val phaseOffset: Float
)

fun buildKeepsakeVisualSpec(seed: Long): KeepsakeVisualSpec {
    val rng = Random(seed.coerceIn(0L, 999_999L) * 31_337L + 17L)
    val tiltDeg = (rng.nextFloat() * 44f) - 22f
    val scaleJitter = 0.86f + rng.nextFloat() * 0.28f
    val aspectJitter = 0.90f + rng.nextFloat() * 0.20f
    val hueShift = (rng.nextFloat() * 0.22f) - 0.11f
    val facetSkew = (rng.nextFloat() * 0.28f) - 0.14f
    val moteCount = 2 + rng.nextInt(4) // 2..5 internal/orbiting micro-motes
    val moteAngles = List(moteCount) { idx ->
        val sector = (2f * PI.toFloat() / moteCount) * idx
        sector + (rng.nextFloat() - 0.5f) * 0.95f
    }
    val moteDistances = List(moteCount) { 0.34f + rng.nextFloat() * 0.86f }
    val moteSizes = List(moteCount) { 0.065f + rng.nextFloat() * 0.075f }
    val phaseOffset = rng.nextFloat() * 6.283f
    return KeepsakeVisualSpec(
        tiltDeg = tiltDeg,
        scaleJitter = scaleJitter,
        aspectJitter = aspectJitter,
        hueShift = hueShift,
        facetSkew = facetSkew,
        moteCount = moteCount,
        moteAngles = moteAngles,
        moteDistances = moteDistances,
        moteSizes = moteSizes,
        phaseOffset = phaseOffset
    )
}

private enum class LockedCrystalSeason {
    SPRING_SAKURA,
    SUMMER_FIREFLY,
    AUTUMN_LEAF,
    WINTER_SNOW
}

/**
 * Resolves the locked season strictly from the fragment's own [collectedMillis] month—
 * never from the current wall-clock month when opening the shelf.
 */
private fun resolveLockedSeason(collectedMillis: Long): LockedCrystalSeason {
    val cal = Calendar.getInstance().apply { timeInMillis = collectedMillis }
    return when (cal.get(Calendar.MONTH)) {
        in 2..4 -> LockedCrystalSeason.SPRING_SAKURA   // Mar - May
        in 5..7 -> LockedCrystalSeason.SUMMER_FIREFLY  // Jun - Aug
        in 8..10 -> LockedCrystalSeason.AUTUMN_LEAF    // Sep - Nov
        else -> LockedCrystalSeason.WINTER_SNOW        // Dec - Feb
    }
}

private fun shiftSubtleColor(color: Color, shift: Float): Color {
    val s = shift.coerceIn(-0.14f, 0.14f)
    val r = (color.red + s * 0.55f).coerceIn(0f, 1f)
    val g = (color.green + s * 0.25f - kotlin.math.abs(s) * 0.10f).coerceIn(0f, 1f)
    val b = (color.blue - s * 0.50f).coerceIn(0f, 1f)
    return Color(r, g, b, color.alpha)
}

internal data class KeepsakeColorPalette(
    val core: Color,
    val mid: Color,
    val rim: Color,
    val halo: Color
)

/**
 * Resolves the exact palette for a keepsake fragment, locking [KeepsakeKind.SEASON_CRYSTAL]
 * to the month in [collectedMillis] and applying the deterministic [seed]-based hue shift.
 */
internal fun resolveKeepsakeColorPalette(
    kind: KeepsakeKind,
    seed: Long,
    collectedMillis: Long
): KeepsakeColorPalette {
    val spec = buildKeepsakeVisualSpec(seed)
    return paletteForKeepsake(kind, collectedMillis, spec.hueShift)
}

private fun paletteForKeepsake(
    kind: KeepsakeKind,
    collectedMillis: Long,
    hueShift: Float
): KeepsakeColorPalette {
    val base = when (kind) {
        KeepsakeKind.DAWN_DEW -> KeepsakeColorPalette(
            core = Color(0xFFFFFFFF),
            mid = Color(0xFFA9ECFF),
            rim = Color(0xFF69C6FF),
            halo = Color(0xFF8BE2FF)
        )
        KeepsakeKind.NOON_PRISM -> KeepsakeColorPalette(
            core = Color(0xFFFFFFFF),
            mid = Color(0xFFC2F5FF),
            rim = Color(0xFF7AD8FF),
            halo = Color(0xFFA2EAFF)
        )
        KeepsakeKind.DUSK_PETAL -> KeepsakeColorPalette(
            core = Color(0xFFFFF8F2),
            mid = Color(0xFFFFB5B8),
            rim = Color(0xFFFF8F7A),
            halo = Color(0xFFFFA59A)
        )
        KeepsakeKind.MIDNIGHT_STAR -> KeepsakeColorPalette(
            core = Color(0xFFFFFFFF),
            mid = Color(0xFFBCC4FF),
            rim = Color(0xFF7B88FF),
            halo = Color(0xFF9EA8FF)
        )
        KeepsakeKind.CHARGE_AMBER -> KeepsakeColorPalette(
            core = Color(0xFFFFFDF0),
            mid = Color(0xFFFFD87D),
            rim = Color(0xFFFF9F4D),
            halo = Color(0xFFFFBF66)
        )
        KeepsakeKind.LAMP_EMBER -> KeepsakeColorPalette(
            core = Color(0xFFFFFBF0),
            mid = Color(0xFFFFC98B),
            rim = Color(0xFFFF8E5A),
            halo = Color(0xFFFFB174)
        )
        KeepsakeKind.SEASON_CRYSTAL -> when (resolveLockedSeason(collectedMillis)) {
            LockedCrystalSeason.SPRING_SAKURA -> KeepsakeColorPalette(
                core = Color(0xFFFFFAFC),
                mid = Color(0xFFFFC2D8),
                rim = Color(0xFFFF8FB8),
                halo = Color(0xFFFFAECB)
            )
            LockedCrystalSeason.SUMMER_FIREFLY -> KeepsakeColorPalette(
                core = Color(0xFFFFFEE8),
                mid = Color(0xFFDFF994),
                rim = Color(0xFF7CE8A4),
                halo = Color(0xFFC6F48A)
            )
            LockedCrystalSeason.AUTUMN_LEAF -> KeepsakeColorPalette(
                core = Color(0xFFFFF7EC),
                mid = Color(0xFFFFB47B),
                rim = Color(0xFFE86F51),
                halo = Color(0xFFFF9668)
            )
            LockedCrystalSeason.WINTER_SNOW -> KeepsakeColorPalette(
                core = Color(0xFFFFFFFF),
                mid = Color(0xFFC9ECFF),
                rim = Color(0xFF83C7FF),
                halo = Color(0xFFACE0FF)
            )
        }
    }
    return KeepsakeColorPalette(
        core = base.core,
        mid = shiftSubtleColor(base.mid, hueShift),
        rim = shiftSubtleColor(base.rim, hueShift * 1.15f),
        halo = shiftSubtleColor(base.halo, hueShift * 0.9f)
    )
}

/**
 * Procedurally renders a single luminous keepsake light fragment (sea-glass / dew crystal aesthetic)
 * with organic breathing shimmer, seed-locked individuality, and month-locked seasonal form.
 */
fun DrawScope.drawKeepsakeFragment(
    kind: KeepsakeKind,
    seed: Long,
    collectedMillis: Long,
    center: Offset,
    baseRadius: Float,
    timeSec: Float,
    glowBoost: Float = 0f,
    restingOnFloor: Boolean = false
) {
    if (baseRadius <= 0.5f) return
    val spec = buildKeepsakeVisualSpec(seed)
    val palette = resolveKeepsakeColorPalette(kind, seed, collectedMillis)
    val breath = 0.5f + 0.5f * sin(timeSec * 1.65f + spec.phaseOffset)
    val r = baseRadius * spec.scaleJitter * (1f + glowBoost * 0.14f)

    // Soft radial aura behind the fragment (amplified when tapped on the shelf)
    val haloRadius = r * (if (restingOnFloor) 2.65f else 2.25f) * (1f + glowBoost * 0.65f)
    val haloAlpha = ((if (restingOnFloor) 0.30f else 0.24f) + breath * 0.12f + glowBoost * 0.42f)
        .coerceIn(0f, 0.85f)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                palette.core.copy(alpha = (haloAlpha * 0.85f).coerceIn(0f, 0.85f)),
                palette.halo.copy(alpha = haloAlpha),
                palette.rim.copy(alpha = haloAlpha * 0.28f),
                Color.Transparent
            ),
            center = center,
            radius = haloRadius
        ),
        radius = haloRadius,
        center = center
    )

    // Extra soft expanding ring pulse on tap bloom
    if (glowBoost > 0.02f) {
        val ringProgress = (1f - glowBoost).coerceIn(0f, 1f)
        val ringRadius = r * (1.15f + ringProgress * 1.85f)
        drawCircle(
            color = palette.core.copy(alpha = glowBoost * 0.55f),
            radius = ringRadius,
            center = center,
            style = Stroke(width = (1.6f * (0.5f + glowBoost)).coerceAtLeast(0.8f))
        )
    }

    // Gentle grounding reflection ellipse when resting on the terrarium floor
    if (restingOnFloor) {
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    palette.halo.copy(alpha = 0.24f + breath * 0.08f),
                    Color.Transparent
                ),
                center = Offset(center.x, center.y + r * 0.72f),
                radius = r * 1.65f
            ),
            radius = r * 1.65f,
            center = Offset(center.x, center.y + r * 0.72f)
        )
    }

    val floatY = if (restingOnFloor) {
        sin(timeSec * 1.4f + spec.phaseOffset) * r * 0.06f
    } else {
        sin(timeSec * 1.15f + spec.phaseOffset) * r * 0.08f
    }
    val drawCenter = Offset(center.x, center.y + floatY)

    withTransform({
        translate(left = drawCenter.x, top = drawCenter.y)
        rotate(degrees = spec.tiltDeg + sin(timeSec * 0.7f + spec.phaseOffset) * 2.2f, pivot = Offset.Zero)
        scale(scaleX = spec.aspectJitter, scaleY = 2f - spec.aspectJitter, pivot = Offset.Zero)
    }) {
        when (kind) {
            KeepsakeKind.DAWN_DEW -> drawDewCrystal(r, spec.facetSkew, palette, glowBoost)
            KeepsakeKind.NOON_PRISM -> drawPrismCrystal(r, spec.facetSkew, palette, glowBoost)
            KeepsakeKind.DUSK_PETAL -> drawDuskPetal(r, spec.facetSkew, palette, glowBoost)
            KeepsakeKind.MIDNIGHT_STAR -> drawStarShard(r, spec.facetSkew, palette, glowBoost)
            KeepsakeKind.CHARGE_AMBER -> drawAmberDrop(r, spec.facetSkew, palette, glowBoost)
            KeepsakeKind.LAMP_EMBER -> drawLampEmber(r, spec.facetSkew, palette, glowBoost)
            KeepsakeKind.SEASON_CRYSTAL -> when (resolveLockedSeason(collectedMillis)) {
                LockedCrystalSeason.SPRING_SAKURA -> drawSakuraCrystal(r, spec.facetSkew, palette, glowBoost)
                LockedCrystalSeason.SUMMER_FIREFLY -> drawFireflyOrb(r, spec.facetSkew, palette, glowBoost)
                LockedCrystalSeason.AUTUMN_LEAF -> drawAutumnLeafCrystal(r, spec.facetSkew, palette, glowBoost)
                LockedCrystalSeason.WINTER_SNOW -> drawSnowflakeCrystal(r, spec.facetSkew, palette, glowBoost)
            }
        }
    }

    // Seed-unique constellation of tiny luminous micro-motes around/inside the crystal
    for (i in 0 until spec.moteCount) {
        val angle = spec.moteAngles[i] + sin(timeSec * 0.85f + i * 1.3f + spec.phaseOffset) * 0.14f
        val dist = r * spec.moteDistances[i] * (1f + glowBoost * 0.30f)
        val mx = drawCenter.x + cos(angle) * dist
        val my = drawCenter.y + sin(angle) * dist
        val twinkle = 0.45f + 0.55f * sin(timeSec * 2.4f + i * 1.9f + spec.phaseOffset)
        val moteR = (r * spec.moteSizes[i] * (0.85f + twinkle * 0.35f)).coerceAtLeast(1.1f)
        drawCircle(
            color = palette.core.copy(alpha = (0.38f + twinkle * 0.44f + glowBoost * 0.22f).coerceIn(0f, 0.98f)),
            radius = moteR,
            center = Offset(mx, my)
        )
    }
}

private fun DrawScope.drawDewCrystal(
    r: Float,
    skew: Float,
    palette: KeepsakeColorPalette,
    glowBoost: Float
) {
    val path = Path().apply {
        moveTo(r * skew * 0.35f, -r * 1.12f)
        cubicTo(r * 0.62f, -r * 0.45f, r * 0.92f, r * 0.25f, r * 0.42f, r * 0.82f)
        cubicTo(r * 0.12f, r * 1.06f, -r * 0.38f, r * 1.04f, -r * 0.62f, r * 0.72f)
        cubicTo(-r * 0.94f, r * 0.22f, -r * 0.58f, -r * 0.48f, r * skew * 0.35f, -r * 1.12f)
        close()
    }
    fillCrystalBody(path, r, palette, glowBoost)
    drawSpecularGlint(Offset(-r * 0.22f, -r * 0.18f), r * 0.22f, palette.core)
}

private fun DrawScope.drawPrismCrystal(
    r: Float,
    skew: Float,
    palette: KeepsakeColorPalette,
    glowBoost: Float
) {
    val path = Path().apply {
        moveTo(r * skew * 0.5f, -r * 1.18f)
        lineTo(r * (0.76f + skew * 0.25f), -r * 0.22f)
        lineTo(r * (0.48f - skew * 0.15f), r * 0.94f)
        lineTo(-r * (0.28f + skew * 0.20f), r * 1.06f)
        lineTo(-r * (0.82f - skew * 0.20f), r * 0.12f)
        lineTo(-r * (0.44f + skew * 0.15f), -r * 0.78f)
        close()
    }
    fillCrystalBody(path, r, palette, glowBoost)
    // Internal refraction facet line
    drawLine(
        color = palette.core.copy(alpha = 0.52f + glowBoost * 0.28f),
        start = Offset(r * skew * 0.5f, -r * 1.12f),
        end = Offset(-r * 0.18f, r * 0.92f),
        strokeWidth = (r * 0.065f).coerceAtLeast(1f),
        cap = StrokeCap.Round
    )
    drawLine(
        color = palette.core.copy(alpha = 0.32f),
        start = Offset(-r * 0.74f, r * 0.10f),
        end = Offset(r * 0.68f, -r * 0.20f),
        strokeWidth = (r * 0.048f).coerceAtLeast(0.8f),
        cap = StrokeCap.Round
    )
}

private fun DrawScope.drawDuskPetal(
    r: Float,
    skew: Float,
    palette: KeepsakeColorPalette,
    glowBoost: Float
) {
    val path = Path().apply {
        moveTo(0f, r * 0.98f)
        cubicTo(r * 0.98f, r * 0.60f, r * (1.06f + skew * 0.25f), -r * 0.45f, r * 0.22f, -r * 1.04f)
        quadraticTo(0f, -r * 0.66f, -r * 0.22f, -r * 1.02f)
        cubicTo(-r * (1.02f - skew * 0.25f), -r * 0.42f, -r * 0.92f, r * 0.62f, 0f, r * 0.98f)
        close()
    }
    fillCrystalBody(path, r, palette, glowBoost)
    drawLine(
        color = palette.core.copy(alpha = 0.45f),
        start = Offset(0f, r * 0.72f),
        end = Offset(r * skew * 0.2f, -r * 0.48f),
        strokeWidth = (r * 0.055f).coerceAtLeast(0.9f),
        cap = StrokeCap.Round
    )
}

private fun DrawScope.drawStarShard(
    r: Float,
    skew: Float,
    palette: KeepsakeColorPalette,
    glowBoost: Float
) {
    val outerV = r * 1.18f
    val outerH = r * (0.98f + skew * 0.22f)
    val inner = r * 0.28f
    val path = Path().apply {
        moveTo(0f, -outerV)
        quadraticTo(inner * 0.55f, -inner * 0.55f, outerH, 0f)
        quadraticTo(inner * 0.55f, inner * 0.55f, 0f, outerV * 0.96f)
        quadraticTo(-inner * 0.55f, inner * 0.55f, -outerH, 0f)
        quadraticTo(-inner * 0.55f, -inner * 0.55f, 0f, -outerV)
        close()
    }
    fillCrystalBody(path, r, palette, glowBoost)
    drawCircle(
        color = palette.core.copy(alpha = (0.78f + glowBoost * 0.2f).coerceIn(0f, 1f)),
        radius = r * 0.22f,
        center = Offset.Zero
    )
}

private fun DrawScope.drawAmberDrop(
    r: Float,
    skew: Float,
    palette: KeepsakeColorPalette,
    glowBoost: Float
) {
    val path = Path().apply {
        moveTo(r * skew * 0.2f, -r * 1.02f)
        cubicTo(r * 0.88f, -r * 0.78f, r * 1.02f, r * 0.34f, r * 0.32f, r * 0.92f)
        cubicTo(-r * 0.22f, r * 1.10f, -r * 0.96f, r * 0.62f, -r * 0.88f, -r * 0.16f)
        cubicTo(-r * 0.82f, -r * 0.78f, -r * 0.32f, -r * 1.06f, r * skew * 0.2f, -r * 1.02f)
        close()
    }
    fillCrystalBody(path, r, palette, glowBoost)
    // Inner glowing amber core
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                palette.core.copy(alpha = 0.85f),
                palette.mid.copy(alpha = 0.25f),
                Color.Transparent
            ),
            center = Offset(-r * 0.10f, -r * 0.12f),
            radius = r * 0.56f
        ),
        radius = r * 0.56f,
        center = Offset(-r * 0.10f, -r * 0.12f)
    )
}

private fun DrawScope.drawLampEmber(
    r: Float,
    skew: Float,
    palette: KeepsakeColorPalette,
    glowBoost: Float
) {
    val path = Path().apply {
        moveTo(r * skew * 0.45f, -r * 1.18f)
        cubicTo(r * 0.48f, -r * 0.56f, r * 0.88f, r * 0.05f, r * 0.54f, r * 0.76f)
        cubicTo(r * 0.22f, r * 1.08f, -r * 0.32f, r * 1.06f, -r * 0.58f, r * 0.70f)
        cubicTo(-r * 0.90f, r * 0.08f, -r * 0.42f, -r * 0.52f, r * skew * 0.45f, -r * 1.18f)
        close()
    }
    fillCrystalBody(path, r, palette, glowBoost)
    // Warm inner flame wick glow
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.92f),
                palette.mid.copy(alpha = 0.55f),
                Color.Transparent
            ),
            center = Offset(0f, r * 0.18f),
            radius = r * 0.48f
        ),
        radius = r * 0.48f,
        center = Offset(0f, r * 0.18f)
    )
}

private fun DrawScope.drawSakuraCrystal(
    r: Float,
    skew: Float,
    palette: KeepsakeColorPalette,
    glowBoost: Float
) {
    // Delicate 5-petal luminous sakura silhouette
    for (i in 0 until 5) {
        val deg = i * 72f + skew * 28f
        withTransform({ rotate(degrees = deg, pivot = Offset.Zero) }) {
            val petal = Path().apply {
                moveTo(0f, 0f)
                cubicTo(r * 0.42f, -r * 0.24f, r * 0.48f, -r * 0.86f, r * 0.12f, -r * 1.02f)
                lineTo(0f, -r * 0.82f)
                lineTo(-r * 0.12f, -r * 1.02f)
                cubicTo(-r * 0.48f, -r * 0.86f, -r * 0.42f, -r * 0.24f, 0f, 0f)
                close()
            }
            drawPath(
                path = petal,
                brush = Brush.radialGradient(
                    colors = listOf(
                        palette.core.copy(alpha = 0.88f),
                        palette.mid.copy(alpha = 0.72f),
                        palette.rim.copy(alpha = 0.58f)
                    ),
                    center = Offset(0f, -r * 0.35f),
                    radius = r * 1.0f
                )
            )
        }
    }
    drawCircle(
        color = palette.core.copy(alpha = (0.86f + glowBoost * 0.14f).coerceIn(0f, 1f)),
        radius = r * 0.18f,
        center = Offset.Zero
    )
}

private fun DrawScope.drawFireflyOrb(
    r: Float,
    skew: Float,
    palette: KeepsakeColorPalette,
    glowBoost: Float
) {
    // Organic translucent dewdrop cradling a glowing summer firefly light
    val outerPath = Path().apply {
        moveTo(0f, -r * 0.96f)
        cubicTo(r * 0.86f, -r * 0.82f, r * (0.98f + skew * 0.2f), r * 0.42f, 0f, r * 0.98f)
        cubicTo(-r * (0.96f - skew * 0.2f), r * 0.42f, -r * 0.84f, -r * 0.80f, 0f, -r * 0.96f)
        close()
    }
    fillCrystalBody(outerPath, r, palette, glowBoost)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color.White,
                Color(0xFFEEFF9E).copy(alpha = 0.85f),
                Color.Transparent
            ),
            center = Offset(r * skew * 0.3f, r * 0.06f),
            radius = r * 0.54f
        ),
        radius = r * 0.54f,
        center = Offset(r * skew * 0.3f, r * 0.06f)
    )
}

private fun DrawScope.drawAutumnLeafCrystal(
    r: Float,
    skew: Float,
    palette: KeepsakeColorPalette,
    glowBoost: Float
) {
    val path = Path().apply {
        moveTo(0f, -r * 1.12f)
        cubicTo(r * 0.64f, -r * 0.62f, r * (0.88f + skew * 0.25f), r * 0.16f, 0f, r * 1.02f)
        cubicTo(-r * (0.86f - skew * 0.25f), r * 0.16f, -r * 0.62f, -r * 0.62f, 0f, -r * 1.12f)
        close()
    }
    fillCrystalBody(path, r, palette, glowBoost)
    drawLine(
        color = palette.core.copy(alpha = 0.62f),
        start = Offset(0f, -r * 0.78f),
        end = Offset(0f, r * 0.94f),
        strokeWidth = (r * 0.06f).coerceAtLeast(0.9f),
        cap = StrokeCap.Round
    )
    drawLine(
        color = palette.core.copy(alpha = 0.42f),
        start = Offset(0f, -r * 0.12f),
        end = Offset(r * 0.38f, -r * 0.38f),
        strokeWidth = (r * 0.045f).coerceAtLeast(0.75f),
        cap = StrokeCap.Round
    )
    drawLine(
        color = palette.core.copy(alpha = 0.42f),
        start = Offset(0f, r * 0.22f),
        end = Offset(-r * 0.36f, -r * 0.04f),
        strokeWidth = (r * 0.045f).coerceAtLeast(0.75f),
        cap = StrokeCap.Round
    )
}

private fun DrawScope.drawSnowflakeCrystal(
    r: Float,
    skew: Float,
    palette: KeepsakeColorPalette,
    glowBoost: Float
) {
    // Translucent hexagonal ice jewel + delicate 6-ray star arms
    val hex = Path().apply {
        for (i in 0 until 6) {
            val angle = (i * 60f - 90f) * PI.toFloat() / 180f
            val px = cos(angle) * r * 0.66f
            val py = sin(angle) * r * 0.66f
            if (i == 0) moveTo(px, py) else lineTo(px, py)
        }
        close()
    }
    fillCrystalBody(hex, r * 0.76f, palette, glowBoost)
    val armStroke = (r * 0.075f).coerceAtLeast(1.1f)
    for (i in 0 until 6) {
        val angle = (i * 60f - 90f + skew * 10f) * PI.toFloat() / 180f
        val end = Offset(cos(angle) * r * 1.06f, sin(angle) * r * 1.06f)
        drawLine(
            color = palette.core.copy(alpha = 0.78f + glowBoost * 0.18f),
            start = Offset.Zero,
            end = end,
            strokeWidth = armStroke,
            cap = StrokeCap.Round
        )
        drawCircle(
            color = palette.core.copy(alpha = 0.85f),
            radius = r * 0.09f,
            center = end
        )
    }
}

private fun DrawScope.fillCrystalBody(
    path: Path,
    r: Float,
    palette: KeepsakeColorPalette,
    glowBoost: Float
) {
    drawPath(
        path = path,
        brush = Brush.radialGradient(
            colors = listOf(
                palette.core.copy(alpha = (0.90f + glowBoost * 0.10f).coerceIn(0f, 1f)),
                palette.mid.copy(alpha = (0.80f + glowBoost * 0.12f).coerceIn(0f, 0.96f)),
                palette.rim.copy(alpha = (0.72f + glowBoost * 0.15f).coerceIn(0f, 0.95f))
            ),
            center = Offset(-r * 0.22f, -r * 0.24f),
            radius = r * 1.38f
        )
    )
    drawPath(
        path = path,
        color = palette.core.copy(alpha = (0.58f + glowBoost * 0.30f).coerceIn(0f, 0.95f)),
        style = Stroke(width = (r * 0.075f).coerceAtLeast(1.0f))
    )
}

private fun DrawScope.drawSpecularGlint(center: Offset, radius: Float, color: Color) {
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(color.copy(alpha = 0.90f), Color.Transparent),
            center = center,
            radius = radius
        ),
        radius = radius,
        center = center
    )
}

/**
 * State for the luminous curved absorption arc when a floor keepsake is tapped
 * and glides softly into the bottom-right luminous dot.
 */
data class KeepsakePickupArcState(
    val kind: KeepsakeKind,
    val seed: Long,
    val collectedMillis: Long,
    val startPos: Offset,
    val elapsedSec: Float = 0f,
    val durationSec: Float = 0.78f
) {
    val progress: Float get() = (elapsedSec / durationSec).coerceIn(0f, 1f)
    val isFinished: Boolean get() = elapsedSec >= durationSec
}

fun DrawScope.drawKeepsakePickupArc(
    arc: KeepsakePickupArcState,
    targetPos: Offset,
    timeSec: Float
) {
    val p = arc.progress
    // Smooth cubic ease-in-out
    val eased = if (p < 0.5f) 4f * p * p * p else 1f - ((-2f * p + 2f) * (-2f * p + 2f) * (-2f * p + 2f)) / 2f
    val palette = resolveKeepsakeColorPalette(arc.kind, arc.seed, arc.collectedMillis)

    // High gentle arch curving over the middle of the terrarium toward bottom-right
    val control = Offset(
        x = (arc.startPos.x + targetPos.x) * 0.52f,
        y = kotlin.math.min(arc.startPos.y, targetPos.y) - size.height * 0.22f
    )

    fun quadBezier(t: Float): Offset {
        val inv = 1f - t
        return Offset(
            x = inv * inv * arc.startPos.x + 2f * inv * t * control.x + t * t * targetPos.x,
            y = inv * inv * arc.startPos.y + 2f * inv * t * control.y + t * t * targetPos.y
        )
    }

    // Soft stardust trail behind the flying fragment
    val trailSteps = 10
    for (i in 1..trailSteps) {
        val sampleT = (eased - i * 0.036f).coerceIn(0f, 1f)
        if (sampleT <= 0.001f) continue
        val pos = quadBezier(sampleT)
        val fade = ((1f - i.toFloat() / (trailSteps + 1)) * (1f - p * 0.45f)).coerceIn(0f, 1f)
        val dotR = (5.2f - i * 0.36f).coerceAtLeast(1.2f) * density * 0.55f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    palette.core.copy(alpha = fade * 0.85f),
                    palette.halo.copy(alpha = fade * 0.42f),
                    Color.Transparent
                ),
                center = pos,
                radius = dotR * 2.4f
            ),
            radius = dotR * 2.4f,
            center = pos
        )
    }

    // Shrinking luminous fragment flying along the curve
    val headPos = quadBezier(eased)
    val headScale = (1f - eased * 0.68f).coerceAtLeast(0.24f)
    val baseR = 16f * density * headScale
    drawKeepsakeFragment(
        kind = arc.kind,
        seed = arc.seed,
        collectedMillis = arc.collectedMillis,
        center = headPos,
        baseRadius = baseR,
        timeSec = timeSec,
        glowBoost = (1f - eased * 0.4f).coerceIn(0.3f, 1f),
        restingOnFloor = false
    )

    // Arrival shimmer pulse right on the bottom-right corner dot as the fragment lands
    if (p > 0.72f) {
        val arrive = ((p - 0.72f) / 0.28f).coerceIn(0f, 1f)
        val burstR = (10f + arrive * 26f) * density
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    palette.core.copy(alpha = (1f - arrive) * 0.65f),
                    palette.halo.copy(alpha = (1f - arrive) * 0.35f),
                    Color.Transparent
                ),
                center = targetPos,
                radius = burstR
            ),
            radius = burstR,
            center = targetPos
        )
    }
}
