package com.example.ui.auth

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import com.example.R
import com.example.data.AuraColor
import com.example.data.CompanionMood
import com.example.data.PlayToy
import com.example.data.SanctuaryMode
import com.example.data.TimeOfDayPhase
import com.example.data.onGoogleSignInClicked
import com.example.sensory.LunarPhaseInfo
import com.example.sensory.computeLunarPhase
import com.example.ui.creature.LivingCreatureCanvas
import com.example.ui.theme.LocalSanctuaryAtmosphere
import com.example.ui.theme.lumiPressScale

/**
 * Minimal, frameless sign-in space harmonized with Lumi's serene terrarium aesthetic:
 * - Zero white cards, zero pill hints, zero long descriptions, zero Material spinners.
 * - Live circadian sky + gently floating Lumi take center stage.
 * - Top whitespace holds ONLY the quiet Lumi wordmark; bottom whitespace holds ONLY
 *   a hairline translucent capsule button ("Googleでサインイン").
 * - Adapts text and hairline contrast automatically between daytime slate-navy and night moon-white.
 * - When authentication succeeds (showChrome = false), logo & button dissolve like mist over 550ms
 *   so Lumi seamlessly awakens into the main Sanctuary without a loading screen cut.
 */
@Composable
fun AuthScreen(
    timePhase: TimeOfDayPhase,
    lunarPhase: LunarPhaseInfo = remember { computeLunarPhase() },
    showChrome: Boolean = true,
    onAuthSuccess: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val atmo = LocalSanctuaryAtmosphere.current

    var isSigningIn by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var entranceVisible by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        entranceVisible = true
    }

    val layerAlpha by animateFloatAsState(
        targetValue = if (entranceVisible) 1f else 0f,
        animationSpec = tween(durationMillis = 480),
        label = "authLayerEntrance"
    )
    val chromeAlpha by animateFloatAsState(
        targetValue = if (showChrome && entranceVisible) 1f else 0f,
        animationSpec = tween(durationMillis = 550),
        label = "authChromeMistAlpha"
    )
    val buttonFadeAlpha by animateFloatAsState(
        targetValue = if (isSigningIn) 0.38f else 1f,
        animationSpec = tween(durationMillis = 320),
        label = "authButtonQuietAlpha"
    )

    // Soft rhythmic aura pulse behind Lumi while sign-in is in flight (zero spinner)
    val signingPulseTransition = rememberInfiniteTransition(label = "authSigningPulse")
    val signingPulse by signingPulseTransition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1250),
            repeatMode = RepeatMode.Reverse
        ),
        label = "authSigningGlow"
    )
    val signingGlowStrength by animateFloatAsState(
        targetValue = if (isSigningIn || !showChrome) 1f else 0f,
        animationSpec = tween(durationMillis = 420),
        label = "authSigningGlowActive"
    )

    val logoColor = atmo.textPrimary.copy(alpha = if (atmo.isDark) 0.94f else 0.86f)
    val buttonLabelColor = atmo.textPrimary.copy(alpha = if (atmo.isDark) 0.92f else 0.84f)
    val capsuleFillColor = if (atmo.isDark) {
        Color(0xFF1F2F52).copy(alpha = 0.26f)
    } else {
        Color.White.copy(alpha = 0.30f)
    }
    val capsuleStrokeColor = atmo.textPrimary.copy(alpha = if (atmo.isDark) 0.28f else 0.20f)
    val capsuleShape = RoundedCornerShape(50)

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer { alpha = layerAlpha }
    ) {
        LivingCreatureCanvas(
            auraColor = AuraColor.MOONBEAM,
            mood = if (isSigningIn || !showChrome) CompanionMood.BLISSFUL else CompanionMood.CALM,
            timePhase = timePhase,
            isNapping = false,
            activeMode = SanctuaryMode.HOME,
            selectedToy = PlayToy.LIGHT_BALL,
            pendingTreat = null,
            onPetCompleted = {},
            onWakeFromNap = {},
            onTreatConsumed = {},
            onPlayAction = {},
            previewOnly = true,
            lunarPhase = lunarPhase,
            modifier = Modifier.fillMaxSize()
        )

        // Subtle luminous breathing halo when signing in or awakening into Sanctuary
        if (signingGlowStrength > 0.01f) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                if (size.width <= 1f || size.height <= 1f) return@Canvas
                val center = Offset(size.width * 0.5f, size.height * 0.50f)
                val pulseRadius = (size.minDimension * (0.34f + 0.07f * signingPulse)).coerceAtLeast(1f)
                val alpha = (0.14f + 0.14f * signingPulse) * signingGlowStrength
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            AuraColor.MOONBEAM.haloGlow.copy(alpha = alpha),
                            Color.Transparent
                        ),
                        center = center,
                        radius = pulseRadius
                    ),
                    radius = pulseRadius,
                    center = center
                )
            }
        }

        // Top whitespace: minimal Lumi logo ONLY
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 56.dp, start = 24.dp, end = 24.dp)
                .graphicsLayer {
                    alpha = chromeAlpha
                    translationY = (1f - chromeAlpha) * -10f
                }
        ) {
            Text(
                text = stringResource(R.string.auth_title),
                style = MaterialTheme.typography.displaySmall.copy(
                    fontWeight = FontWeight.Light,
                    letterSpacing = 3.6.sp
                ),
                color = logoColor,
                textAlign = TextAlign.Center
            )
        }

        // Bottom whitespace: hairline translucent capsule button ONLY (zero white card, zero spinner)
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 32.dp, vertical = 44.dp)
                .graphicsLayer {
                    alpha = chromeAlpha
                    translationY = (1f - chromeAlpha) * 12f
                },
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            AnimatedVisibility(
                visible = errorMessage != null && showChrome,
                enter = fadeIn(tween(260)),
                exit = fadeOut(tween(220))
            ) {
                errorMessage?.let { msg ->
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.labelMedium,
                        color = atmo.textSecondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .widthIn(max = 320.dp)
                            .padding(bottom = 18.dp)
                    )
                }
            }

            val interactionSource = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .widthIn(min = 228.dp, max = 300.dp)
                    .height(52.dp)
                    .graphicsLayer { alpha = buttonFadeAlpha }
                    .lumiPressScale(interactionSource = interactionSource, pressedScale = 0.96f)
                    .clip(capsuleShape)
                    .background(capsuleFillColor, capsuleShape)
                    .border(BorderStroke(0.9.dp, capsuleStrokeColor), capsuleShape)
                    .testTag("google_sign_in_button")
                    .clickable(
                        interactionSource = interactionSource,
                        indication = ripple(
                            bounded = true,
                            color = atmo.textPrimary.copy(alpha = 0.16f)
                        ),
                        enabled = showChrome && !isSigningIn,
                        role = Role.Button,
                        onClick = {
                            isSigningIn = true
                            errorMessage = null
                            onGoogleSignInClicked(
                                context = context,
                                credentialManager = credentialManager,
                                onAuthSuccess = {
                                    isSigningIn = false
                                    onAuthSuccess()
                                },
                                onAuthError = { msg ->
                                    isSigningIn = false
                                    errorMessage = msg
                                },
                                scope = scope,
                                onAuthCancelled = {
                                    isSigningIn = false
                                }
                            )
                        }
                    )
                    .padding(horizontal = 30.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.auth_google_sign_in),
                    style = MaterialTheme.typography.bodyMedium.copy(
                        letterSpacing = 0.6.sp
                    ),
                    color = buttonLabelColor,
                    maxLines = 1
                )
            }

            Spacer(Modifier.height(4.dp))
        }
    }
}
