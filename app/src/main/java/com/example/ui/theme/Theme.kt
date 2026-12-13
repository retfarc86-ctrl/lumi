package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LumiLightColorScheme = lightColorScheme(
    primary = OrbBluePrimary,
    onPrimary = Color.White,
    primaryContainer = OrbBlueContainer,
    onPrimaryContainer = OnOrbBlueContainer,
    secondary = SoftCoralSecondary,
    onSecondary = Color.White,
    secondaryContainer = SoftCoralContainer,
    onSecondaryContainer = OnSoftCoralContainer,
    tertiary = PeriwinkleTertiary,
    onTertiary = Color.White,
    tertiaryContainer = PeriwinkleContainer,
    onTertiaryContainer = OnPeriwinkleContainer,
    background = PureCanvas,
    onBackground = InkPrimary,
    surface = SoftPorcelain,
    onSurface = InkPrimary,
    surfaceVariant = CloudSurface,
    onSurfaceVariant = InkSecondary,
    surfaceContainerLowest = PureCanvas,
    surfaceContainerLow = SoftPorcelain,
    surfaceContainer = CloudSurface,
    surfaceContainerHigh = MistPillSurface,
    surfaceContainerHighest = HairlineMist,
    outline = HairlineMist,
    outlineVariant = HairlineMist.copy(alpha = 0.7f),
    error = SoftRoseError,
    onError = Color.White,
    errorContainer = SoftErrorContainer,
    onErrorContainer = OnSoftErrorContainer
)

private val LumiShapes = Shapes(
    small = RoundedCornerShape(16.dp),
    medium = RoundedCornerShape(22.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp)
)

@Composable
fun LumiTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = LumiLightColorScheme,
        typography = LumiTypography,
        shapes = LumiShapes,
        content = content
    )
}
