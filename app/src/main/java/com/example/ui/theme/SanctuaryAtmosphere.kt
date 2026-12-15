package com.example.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Color as AndroidColor
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.example.data.AuraColor
import com.example.data.TimeOfDayPhase

@Immutable
data class SanctuaryAtmosphere(
    val isDark: Boolean,
    val glassFill: Color,
    val glassFillElevated: Color,
    val glassSubtleFill: Color,
    val sheetBackdrop: Color,
    val specularTop: Color,
    val borderTop: Color,
    val borderBottom: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val accent: Color,
    val accentContainer: Color,
    val onAccent: Color,
    val divider: Color
)

private val DefaultDayAtmosphere = SanctuaryAtmosphere(
    isDark = false,
    glassFill = Color(0xD4FFFFFF),
    glassFillElevated = Color(0xEBFFFFFF),
    glassSubtleFill = Color(0x9EEAF1FB),
    sheetBackdrop = Color(0xE8F6F9FE),
    specularTop = Color(0x88FFFFFF),
    borderTop = Color(0xE0FFFFFF),
    borderBottom = Color(0x4D94ACC9),
    textPrimary = InkPrimary,
    textSecondary = InkSecondary,
    textMuted = InkMuted,
    accent = OrbBluePrimary,
    accentContainer = Color(0x242B7FFF),
    onAccent = Color.White,
    divider = Color(0x337A90B0)
)

val LocalSanctuaryAtmosphere = staticCompositionLocalOf { DefaultDayAtmosphere }

@Composable
fun ProvideSanctuaryAtmosphere(
    timePhase: TimeOfDayPhase,
    isNapping: Boolean,
    auraColor: AuraColor,
    splashSettledNonce: Int = 0,
    syncSystemBars: Boolean = true,
    content: @Composable () -> Unit
) {
    val isDark = isNapping || timePhase == TimeOfDayPhase.NIGHT
    val targetAccent = if (isDark) {
        lerp(auraColor.bodyCore, Color.White, 0.34f)
    } else {
        auraColor.bodyCore
    }

    val target = when {
        isNapping -> SanctuaryAtmosphere(
            isDark = true,
            glassFill = Color(0xAD18233C),
            glassFillElevated = Color(0xD91A2642),
            glassSubtleFill = Color(0x7A273659),
            sheetBackdrop = Color(0xE8131B2F),
            specularTop = Color(0x28B8D4FF),
            borderTop = Color(0x52B8D4FF),
            borderBottom = Color(0x26091020),
            textPrimary = Color(0xFFF1F5FF),
            textSecondary = Color(0xFFB5C4E0),
            textMuted = Color(0xFF7D90B5),
            accent = targetAccent,
            accentContainer = targetAccent.copy(alpha = 0.24f),
            onAccent = Color(0xFF0E172A),
            divider = Color(0x338FA8D6)
        )

        timePhase == TimeOfDayPhase.NIGHT -> SanctuaryAtmosphere(
            isDark = true,
            glassFill = Color(0xB31C2844),
            glassFillElevated = Color(0xDC1F2D4D),
            glassSubtleFill = Color(0x822C3D63),
            sheetBackdrop = Color(0xEA162038),
            specularTop = Color(0x2CC4DCFF),
            borderTop = Color(0x5CC8DEFF),
            borderBottom = Color(0x2B0A1122),
            textPrimary = Color(0xFFF4F7FF),
            textSecondary = Color(0xFFB8C7E4),
            textMuted = Color(0xFF8497BC),
            accent = targetAccent,
            accentContainer = targetAccent.copy(alpha = 0.25f),
            onAccent = Color(0xFF0E172A),
            divider = Color(0x3894AFDF)
        )

        timePhase == TimeOfDayPhase.DUSK -> SanctuaryAtmosphere(
            isDark = false,
            glassFill = Color(0xCCFFFBF8),
            glassFillElevated = Color(0xE8FFFCFA),
            glassSubtleFill = Color(0x99FAEAE8),
            sheetBackdrop = Color(0xEBFFF8F5),
            specularTop = Color(0x99FFFFFF),
            borderTop = Color(0xEBFFFFFF),
            borderBottom = Color(0x4DD99B95),
            textPrimary = Color(0xFF281F2B),
            textSecondary = Color(0xFF6F5D6B),
            textMuted = Color(0xFF9C8996),
            accent = targetAccent,
            accentContainer = targetAccent.copy(alpha = 0.16f),
            onAccent = Color.White,
            divider = Color(0x33C7948F)
        )

        timePhase == TimeOfDayPhase.MORNING -> SanctuaryAtmosphere(
            isDark = false,
            glassFill = Color(0xCCF7FBFF),
            glassFillElevated = Color(0xEBFAFDFF),
            glassSubtleFill = Color(0x99E4F0FC),
            sheetBackdrop = Color(0xEBF2F8FF),
            specularTop = Color(0x99FFFFFF),
            borderTop = Color(0xEBFFFFFF),
            borderBottom = Color(0x4D7FA8D4),
            textPrimary = InkPrimary,
            textSecondary = Color(0xFF556885),
            textMuted = Color(0xFF8396B2),
            accent = targetAccent,
            accentContainer = targetAccent.copy(alpha = 0.15f),
            onAccent = Color.White,
            divider = Color(0x33769AC2)
        )

        else -> DefaultDayAtmosphere.copy(
            accent = targetAccent,
            accentContainer = targetAccent.copy(alpha = 0.15f)
        )
    }

    val spec = tween<Color>(durationMillis = 520)
    val glassFill by animateColorAsState(target.glassFill, spec, label = "atmoGlassFill")
    val glassFillElevated by animateColorAsState(target.glassFillElevated, spec, label = "atmoGlassElevated")
    val glassSubtleFill by animateColorAsState(target.glassSubtleFill, spec, label = "atmoGlassSubtle")
    val sheetBackdrop by animateColorAsState(target.sheetBackdrop, spec, label = "atmoSheetBackdrop")
    val specularTop by animateColorAsState(target.specularTop, spec, label = "atmoSpecTop")
    val borderTop by animateColorAsState(target.borderTop, spec, label = "atmoBorderTop")
    val borderBottom by animateColorAsState(target.borderBottom, spec, label = "atmoBorderBottom")
    val textPrimary by animateColorAsState(target.textPrimary, spec, label = "atmoTextPrimary")
    val textSecondary by animateColorAsState(target.textSecondary, spec, label = "atmoTextSecondary")
    val textMuted by animateColorAsState(target.textMuted, spec, label = "atmoTextMuted")
    val accent by animateColorAsState(target.accent, spec, label = "atmoAccent")
    val accentContainer by animateColorAsState(target.accentContainer, spec, label = "atmoAccentContainer")
    val onAccent by animateColorAsState(target.onAccent, spec, label = "atmoOnAccent")
    val divider by animateColorAsState(target.divider, spec, label = "atmoDivider")

    if (syncSystemBars) {
        SystemBarAppearanceSync(
            isLightBackground = !isDark,
            reapplyNonce = splashSettledNonce
        )
    }

    val animatedAtmosphere = SanctuaryAtmosphere(
        isDark = isDark,
        glassFill = glassFill,
        glassFillElevated = glassFillElevated,
        glassSubtleFill = glassSubtleFill,
        sheetBackdrop = sheetBackdrop,
        specularTop = specularTop,
        borderTop = borderTop,
        borderBottom = borderBottom,
        textPrimary = textPrimary,
        textSecondary = textSecondary,
        textMuted = textMuted,
        accent = accent,
        accentContainer = accentContainer,
        onAccent = onAccent,
        divider = divider
    )

    CompositionLocalProvider(LocalSanctuaryAtmosphere provides animatedAtmosphere) {
        content()
    }
}

/**
 * Synchronizes Android status bar and navigation bar icon contrast with the active background
 * luminance. Re-applies on both SideEffect and LaunchedEffect (including after SplashScreen exit)
 * so system dark mode or splash teardown can never leave white icons on bright daytime skies.
 */
@Composable
fun SystemBarAppearanceSync(
    isLightBackground: Boolean,
    reapplyNonce: Int = 0
) {
    val view = LocalView.current
    if (view.isInEditMode) return

    LaunchedEffect(view, isLightBackground, reapplyNonce) {
        runCatching {
            val activity = view.context.findActivityOrNull() ?: return@runCatching
            if (activity.isFinishing || activity.isDestroyed) return@runCatching
            val window = activity.window ?: return@runCatching
            val componentActivity = activity as? ComponentActivity
            if (componentActivity != null) {
                val style = if (isLightBackground) {
                    SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                } else {
                    SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                }
                componentActivity.enableEdgeToEdge(
                    statusBarStyle = style,
                    navigationBarStyle = style
                )
            }
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.isAppearanceLightStatusBars = isLightBackground
            controller.isAppearanceLightNavigationBars = isLightBackground
        }
    }
}

tailrec fun Context?.findActivityOrNull(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivityOrNull()
    else -> null
}

/**
 * Tactile spring press-scale modifier so every interactive control feels soft,
 * alive, and responsive without introducing tap latency.
 */
fun Modifier.lumiPressScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.94f
): Modifier = composed {
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "lumiPressScale"
    )
    this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Frosted glass container that adapts automatically to the circadian atmosphere,
 * featuring a subtle top specular sheen and luminous vertical gradient hairline.
 */
@Composable
fun FrostedGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(26.dp),
    elevated: Boolean = false,
    tintOverride: Color? = null,
    borderAccent: Color? = null,
    borderWidth: Dp = 1.dp,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    pressedScale: Float = 0.95f,
    content: @Composable BoxScope.() -> Unit
) {
    val atmo = LocalSanctuaryAtmosphere.current
    val interactionSource = remember { MutableInteractionSource() }
    val fill = tintOverride ?: if (elevated) atmo.glassFillElevated else atmo.glassFill
    val borderBrush = if (borderAccent != null) {
        Brush.verticalGradient(
            colors = listOf(
                borderAccent.copy(alpha = if (atmo.isDark) 0.72f else 0.58f),
                borderAccent.copy(alpha = if (atmo.isDark) 0.25f else 0.20f)
            )
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(atmo.borderTop, atmo.borderBottom)
        )
    }

    val interactiveModifier = if (onClick != null) {
        Modifier
            .lumiPressScale(interactionSource = interactionSource, pressedScale = pressedScale)
            .clip(shape)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(
                    bounded = true,
                    color = if (atmo.isDark) Color.White else atmo.accent
                ),
                enabled = enabled,
                onClick = onClick
            )
    } else {
        Modifier.clip(shape)
    }

    Box(
        modifier = modifier
            .then(interactiveModifier)
            .background(fill, shape)
            .drawBehind {
                // Soft upper frosted specular sheen
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            atmo.specularTop.copy(alpha = if (atmo.isDark) 0.14f else 0.36f),
                            Color.Transparent
                        ),
                        startY = 0f,
                        endY = size.height * 0.55f
                    )
                )
            }
            .border(BorderStroke(borderWidth, borderBrush), shape),
        content = content
    )
}

/**
 * Smoothly interpolated rounded progress bar that fits the frosted sanctuary aesthetic.
 */
@Composable
fun SmoothGlassProgressBar(
    progress: Float,
    color: Color,
    modifier: Modifier = Modifier,
    height: Dp = 5.dp,
    trackColor: Color = LocalSanctuaryAtmosphere.current.glassSubtleFill
) {
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "smoothGlassProgress"
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(50))
            .background(trackColor)
    ) {
        if (animatedProgress > 0.005f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(animatedProgress)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(50))
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                color.copy(alpha = 0.78f),
                                color
                            )
                        )
                    )
            )
        }
    }
}
