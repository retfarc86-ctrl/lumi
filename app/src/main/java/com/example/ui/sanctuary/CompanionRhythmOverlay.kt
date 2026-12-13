package com.example.ui.sanctuary

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.AuraColor
import com.example.data.BreathingGuideUiState
import com.example.data.BreathingPattern
import com.example.data.CompanionRhythmTab
import com.example.data.FocusPreset
import com.example.data.FocusTimerUiState
import com.example.data.TimeOfDayPhase
import com.example.ui.creature.resolveTimeInkPigments
import com.example.ui.theme.FrostedGlassSurface
import com.example.ui.theme.LocalSanctuaryAtmosphere
import com.example.ui.theme.lumiPressScale
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

/**
 * Companion Rhythm Overlay ("よりそいモード"):
 * Hosts three serene tools layered transparently over Lumi's living stage without blocking
 * center-stage touch interaction with Lumi:
 * 1. Watercolor Ink-Dissolve Clock
 * 2. Focus Companion Timer (with ink-dissolving digits & Lumi progress halo)
 * 3. Guided Deep Breathing (4-2-6 / 4-7-8 synced with Lumi's breathing body & rings)
 */
@Composable
fun CompanionRhythmOverlay(
    companionName: String,
    auraColor: AuraColor,
    timePhase: TimeOfDayPhase,
    isCharging: Boolean,
    batteryPercent: Int,
    selectedTab: CompanionRhythmTab,
    focusState: FocusTimerUiState,
    breathingState: BreathingGuideUiState,
    onSelectTab: (CompanionRhythmTab) -> Unit,
    onEmitInkPulse: (Float, Float, Boolean, Boolean) -> Unit,
    onSelectFocusPreset: (FocusPreset) -> Unit,
    onToggleFocusTimer: () -> Unit,
    onResetFocusTimer: () -> Unit,
    onSelectBreathingPattern: (BreathingPattern) -> Unit,
    onToggleBreathingGuide: () -> Unit,
    onExitRhythmMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    val atmo = LocalSanctuaryAtmosphere.current
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(selectedTab) {
        while (true) {
            nowMillis = System.currentTimeMillis()
            delay(1_000L)
        }
    }

    val hmFormatter = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val secFormatter = remember { SimpleDateFormat("ss", Locale.getDefault()) }
    val dateFormatter = remember { SimpleDateFormat("M月d日 (E)", Locale.JAPAN) }
    val dateObj = remember(nowMillis) { Date(nowMillis) }

    val (primaryInk, secondaryInk) = remember(
        timePhase,
        selectedTab,
        focusState.isRunning,
        focusState.progressFraction,
        auraColor
    ) {
        resolveTimeInkPigments(
            timePhase = timePhase,
            isNapping = false,
            isFocusRunning = selectedTab == CompanionRhythmTab.FOCUS && focusState.isRunning,
            focusProgress = focusState.progressFraction,
            auraColor = auraColor
        )
    }

    val pulseTransition = rememberInfiniteTransition(label = "rhythmDot")
    val dotScale by pulseTransition.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.24f,
        animationSpec = infiniteRepeatable(
            animation = tween(2200),
            repeatMode = RepeatMode.Reverse
        ),
        label = "rhythmDotScale"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("companion_rhythm_overlay")
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 12.dp)
    ) {
        // ---- TOP: Tab Switcher + Exit Pill + Ink-Dissolve Display ----
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .widthIn(max = 460.dp)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                RhythmTabSwitcher(
                    selectedTab = selectedTab,
                    onSelectTab = onSelectTab,
                    modifier = Modifier.weight(1f)
                )
                FrostedGlassSurface(
                    shape = RoundedCornerShape(50),
                    onClick = onExitRhythmMode,
                    pressedScale = 0.92f,
                    modifier = Modifier
                        .height(48.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("rhythm_exit_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.rhythm_exit_action),
                            tint = atmo.textPrimary,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.rhythm_exit_action),
                            style = MaterialTheme.typography.labelMedium,
                            color = atmo.textPrimary,
                            maxLines = 1
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            when (selectedTab) {
                CompanionRhythmTab.CLOCK -> {
                    val hmText = hmFormatter.format(dateObj)
                    val secText = secFormatter.format(dateObj)
                    InkDissolveTimeDisplay(
                        mainText = hmText,
                        secondaryText = secText,
                        primaryInk = primaryInk,
                        secondaryInk = secondaryInk,
                        onDigitDissolved = { normX, isMajor ->
                            onEmitInkPulse(normX, 0.24f, isMajor, false)
                        },
                        onTapSplash = {
                            onEmitInkPulse(0.50f, 0.24f, true, true)
                        },
                        testTag = "ink_clock_display"
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = dateFormatter.format(dateObj),
                            style = MaterialTheme.typography.bodyMedium,
                            color = atmo.textSecondary.copy(alpha = 0.90f)
                        )
                        if (isCharging) {
                            ChargingPill(batteryPercent = batteryPercent)
                        }
                    }
                }

                CompanionRhythmTab.FOCUS -> {
                    val mins = (focusState.remainingSeconds / 60).coerceAtLeast(0)
                    val secs = (focusState.remainingSeconds % 60).coerceAtLeast(0)
                    val timerText = String.format(Locale.US, "%02d:%02d", mins, secs)
                    InkDissolveTimeDisplay(
                        mainText = timerText,
                        secondaryText = null,
                        primaryInk = primaryInk,
                        secondaryInk = secondaryInk,
                        onDigitDissolved = { normX, isMajor ->
                            onEmitInkPulse(normX, 0.24f, isMajor, false)
                        },
                        onTapSplash = {
                            onEmitInkPulse(0.50f, 0.24f, true, true)
                        },
                        testTag = "ink_focus_timer_display"
                    )
                    Spacer(Modifier.height(6.dp))
                    if (focusState.completedCelebration) {
                        FrostedGlassSurface(
                            shape = RoundedCornerShape(50),
                            tintOverride = atmo.accentContainer,
                            borderAccent = atmo.accent.copy(alpha = 0.55f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    tint = atmo.accent,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.focus_completed_title),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = atmo.textPrimary
                                )
                            }
                        }
                    } else {
                        Text(
                            text = stringResource(
                                if (focusState.preset.isBreak) R.string.focus_break_hint
                                else R.string.focus_running_hint
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = atmo.textSecondary.copy(alpha = 0.88f),
                            textAlign = TextAlign.Center
                        )
                    }
                }

                CompanionRhythmTab.BREATHE -> {
                    BreathingTopCue(breathingState = breathingState)
                }
            }
        }

        // ---- BOTTOM: Contextual Rhythm Controls (keeps center Lumi stage open for touch) ----
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .widthIn(max = 460.dp)
                .fillMaxWidth()
                .padding(bottom = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            when (selectedTab) {
                CompanionRhythmTab.CLOCK -> {
                    FrostedGlassSurface(
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .graphicsLayer {
                                            scaleX = dotScale
                                            scaleY = dotScale
                                        }
                                        .clip(CircleShape)
                                        .background(auraColor.haloGlow.copy(alpha = 0.85f))
                                )
                                Text(
                                    text = companionName,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = atmo.textPrimary
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = stringResource(R.string.clock_ink_hint),
                                style = MaterialTheme.typography.labelSmall,
                                color = atmo.textSecondary,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }

                CompanionRhythmTab.FOCUS -> {
                    FocusBottomControls(
                        focusState = focusState,
                        onSelectPreset = onSelectFocusPreset,
                        onToggleTimer = onToggleFocusTimer,
                        onResetTimer = onResetFocusTimer
                    )
                }

                CompanionRhythmTab.BREATHE -> {
                    BreathingBottomControls(
                        breathingState = breathingState,
                        onSelectPattern = onSelectBreathingPattern,
                        onToggleGuide = onToggleBreathingGuide
                    )
                }
            }
        }
    }
}

@Composable
private fun RhythmTabSwitcher(
    selectedTab: CompanionRhythmTab,
    onSelectTab: (CompanionRhythmTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val atmo = LocalSanctuaryAtmosphere.current
    val tabs = CompanionRhythmTab.entries

    FrostedGlassSurface(
        shape = RoundedCornerShape(50),
        modifier = modifier
            .height(48.dp)
            .testTag("rhythm_tab_switcher")
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(4.dp)
        ) {
            val tabWidth = maxWidth / tabs.size
            val indicatorOffset by animateDpAsState(
                targetValue = tabWidth * selectedTab.ordinal,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow
                ),
                label = "rhythmTabSlide"
            )
            Box(
                modifier = Modifier
                    .offset(x = indicatorOffset)
                    .width(tabWidth)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(50))
                    .background(atmo.accentContainer)
            )
            Row(modifier = Modifier.fillMaxSize()) {
                tabs.forEach { tab ->
                    val selected = tab == selectedTab
                    val interaction = remember { MutableInteractionSource() }
                    val icon = when (tab) {
                        CompanionRhythmTab.CLOCK -> Icons.Rounded.Schedule
                        CompanionRhythmTab.FOCUS -> Icons.Rounded.Timer
                        CompanionRhythmTab.BREATHE -> Icons.Rounded.Air
                    }
                    val tint by animateColorAsState(
                        targetValue = if (selected) atmo.accent else atmo.textSecondary,
                        animationSpec = tween(200),
                        label = "rhythmTabTint"
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .lumiPressScale(interaction, pressedScale = 0.94f)
                            .clip(RoundedCornerShape(50))
                            .testTag("rhythm_tab_${tab.name.lowercase()}")
                            .clickable(
                                interactionSource = interaction,
                                indication = null,
                                onClick = { onSelectTab(tab) }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = tint,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = stringResource(tab.labelRes),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                ),
                                color = tint,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Custom watercolor ink-dissolve time display.
 * Each individual digit watches its own character transition; when it changes, the outgoing
 * glyph blooms outward in 3 layered translucent pigment ghosts (bleeding like ink in water)
 * while emitting its normalized screen X position to LivingCreatureCanvas for background wash
 * accumulation and falling ink droplets.
 */
@Composable
private fun InkDissolveTimeDisplay(
    mainText: String,
    secondaryText: String?,
    primaryInk: Color,
    secondaryInk: Color,
    onDigitDissolved: (normX: Float, isMajor: Boolean) -> Unit,
    onTapSplash: () -> Unit,
    testTag: String
) {
    var tapSplashCounter by remember { mutableIntStateOf(0) }
    val tapInteraction = remember { MutableInteractionSource() }

    Row(
        modifier = Modifier
            .testTag(testTag)
            .lumiPressScale(tapInteraction, pressedScale = 0.97f)
            .clip(RoundedCornerShape(24.dp))
            .clickable(
                interactionSource = tapInteraction,
                indication = null,
                onClick = {
                    tapSplashCounter++
                    onTapSplash()
                }
            )
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.Center
    ) {
        val totalSlots = mainText.length + (secondaryText?.length ?: 0)
        mainText.forEachIndexed { idx, ch ->
            val normX = (0.28f + 0.44f * (idx.toFloat() / (totalSlots - 1).coerceAtLeast(1)))
            // In HH:mm (secondaryText != null) every main digit is a major minute/hour change.
            // In MM:SS (secondaryText == null) indices 0..1 are minutes (major), 3..4 are seconds.
            val isMajorSlot = secondaryText != null || idx <= 1
            InkDissolveCharSlot(
                char = ch,
                fontSize = 64.sp,
                primaryInk = primaryInk,
                secondaryInk = secondaryInk,
                splashTrigger = tapSplashCounter,
                onChanged = { onDigitDissolved(normX, isMajorSlot) }
            )
        }
        if (secondaryText != null) {
            Spacer(Modifier.width(6.dp))
            Row(
                modifier = Modifier.padding(bottom = 11.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                secondaryText.forEachIndexed { sIdx, ch ->
                    val slotIdx = mainText.length + sIdx
                    val normX = (0.28f + 0.44f * (slotIdx.toFloat() / (totalSlots - 1).coerceAtLeast(1)))
                    InkDissolveCharSlot(
                        char = ch,
                        fontSize = 24.sp,
                        primaryInk = secondaryInk,
                        secondaryInk = primaryInk,
                        splashTrigger = tapSplashCounter,
                        onChanged = { onDigitDissolved(normX, false) }
                    )
                }
            }
        }
    }
}

@Composable
private fun InkDissolveCharSlot(
    char: Char,
    fontSize: TextUnit,
    primaryInk: Color,
    secondaryInk: Color,
    splashTrigger: Int,
    onChanged: () -> Unit
) {
    val atmo = LocalSanctuaryAtmosphere.current
    var displayedChar by remember { mutableStateOf(char) }
    var outgoingChar by remember { mutableStateOf<Char?>(null) }
    val dissolveProgress = remember { Animatable(1f) }
    val tapPulse = remember { Animatable(1f) }

    LaunchedEffect(char) {
        if (char != displayedChar) {
            outgoingChar = displayedChar
            displayedChar = char
            if (char != ':') {
                onChanged()
            }
            dissolveProgress.snapTo(0f)
            dissolveProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 920, easing = FastOutSlowInEasing)
            )
            outgoingChar = null
        }
    }

    LaunchedEffect(splashTrigger) {
        if (splashTrigger > 0 && char != ':') {
            tapPulse.snapTo(0f)
            tapPulse.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 720, easing = FastOutSlowInEasing)
            )
        }
    }

    val p = dissolveProgress.value
    val tp = tapPulse.value
    val textStyle = MaterialTheme.typography.displayLarge.copy(
        fontSize = fontSize,
        fontWeight = FontWeight.Light,
        letterSpacing = 0.5.sp
    )

    Box(contentAlignment = Alignment.Center) {
        // Tap splash watercolor halo ghost
        if (tp < 0.99f && char != ':') {
            val ghostAlpha = (1f - tp) * 0.48f
            val ghostScale = 1f + tp * 0.36f
            Text(
                text = displayedChar.toString(),
                style = textStyle,
                color = primaryInk.copy(alpha = ghostAlpha),
                modifier = Modifier.graphicsLayer {
                    scaleX = ghostScale
                    scaleY = ghostScale
                    translationY = tp * 12f
                }
            )
        }

        // Dissolving outgoing digit bleeding like watercolor ink into water (3 layered pigment washes)
        val out = outgoingChar
        if (out != null && p < 0.99f) {
            val fade = (1f - p) * (1f - p * 0.4f)
            val mainScale = 1.0f + p * 0.40f
            // Outer pigment diffusion wash (secondary tint)
            Text(
                text = out.toString(),
                style = textStyle,
                color = secondaryInk.copy(alpha = fade * 0.42f),
                modifier = Modifier.graphicsLayer {
                    scaleX = mainScale * 1.12f
                    scaleY = mainScale * 1.16f
                    translationX = -p * 10f
                    translationY = p * 26f
                }
            )
            // Mid pigment bleed (primary tint)
            Text(
                text = out.toString(),
                style = textStyle,
                color = primaryInk.copy(alpha = fade * 0.56f),
                modifier = Modifier.graphicsLayer {
                    scaleX = mainScale * 1.06f
                    scaleY = mainScale * 1.08f
                    translationX = p * 9f
                    translationY = p * 18f
                }
            )
            // Core dissolving glyph softening downward
            Text(
                text = out.toString(),
                style = textStyle,
                color = atmo.textPrimary.copy(alpha = fade * 0.52f),
                modifier = Modifier.graphicsLayer {
                    scaleX = 1.0f + p * 0.22f
                    scaleY = 1.0f + p * 0.26f
                    translationY = p * 10f
                }
            )
        }

        // Incoming digit condensing cleanly into crisp luminous ink
        val inScale = if (outgoingChar != null) 0.86f + p * 0.14f else 1f
        val inAlpha = if (outgoingChar != null) (0.18f + p * 0.82f).coerceIn(0f, 1f) else 0.92f
        val inShiftY = if (outgoingChar != null) -(1f - p) * 9f else 0f
        Text(
            text = displayedChar.toString(),
            style = textStyle,
            color = atmo.textPrimary.copy(alpha = inAlpha),
            modifier = Modifier.graphicsLayer {
                scaleX = inScale
                scaleY = inScale
                translationY = inShiftY
            }
        )
    }
}

@Composable
private fun ChargingPill(batteryPercent: Int) {
    val atmo = LocalSanctuaryAtmosphere.current
    FrostedGlassSurface(
        shape = RoundedCornerShape(50),
        tintOverride = Color(0xFFFFD966).copy(alpha = if (atmo.isDark) 0.22f else 0.35f),
        borderAccent = Color(0xFFFFC933)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.Bolt,
                contentDescription = null,
                tint = if (atmo.isDark) Color(0xFFFFE58F) else Color(0xFFB57C00),
                modifier = Modifier.size(12.dp)
            )
            Text(
                text = "$batteryPercent%",
                style = MaterialTheme.typography.labelSmall,
                color = if (atmo.isDark) Color(0xFFFFE58F) else Color(0xFF8C6000)
            )
        }
    }
}

@Composable
private fun FocusBottomControls(
    focusState: FocusTimerUiState,
    onSelectPreset: (FocusPreset) -> Unit,
    onToggleTimer: () -> Unit,
    onResetTimer: () -> Unit
) {
    val atmo = LocalSanctuaryAtmosphere.current

    FrostedGlassSurface(
        elevated = true,
        shape = RoundedCornerShape(26.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Preset selector row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FocusPreset.entries.forEach { preset ->
                    val selected = focusState.preset == preset
                    val interaction = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .lumiPressScale(interaction, pressedScale = 0.94f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (selected) atmo.accentContainer else atmo.glassSubtleFill)
                            .testTag("focus_preset_${preset.name.lowercase()}")
                            .clickable(
                                interactionSource = interaction,
                                indication = null,
                                onClick = { onSelectPreset(preset) }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(preset.labelRes),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                            ),
                            color = if (selected) atmo.accent else atmo.textSecondary,
                            maxLines = 1
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            if (focusState.completedCelebration) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FrostedGlassSurface(
                        shape = RoundedCornerShape(50),
                        tintOverride = atmo.glassSubtleFill,
                        onClick = {
                            onSelectPreset(FocusPreset.BREAK_5)
                            onToggleTimer()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("focus_take_break_button")
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                text = stringResource(R.string.focus_completed_break_cta),
                                style = MaterialTheme.typography.labelLarge,
                                color = atmo.textPrimary
                            )
                        }
                    }
                    Button(
                        onClick = {
                            onSelectPreset(
                                if (focusState.preset.isBreak) FocusPreset.POMODORO_25
                                else focusState.preset
                            )
                            onToggleTimer()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = atmo.accent,
                            contentColor = atmo.onAccent
                        ),
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("focus_next_set_button")
                    ) {
                        Text(
                            text = stringResource(R.string.focus_completed_next_cta),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val primaryLabel = when {
                        focusState.isRunning -> stringResource(R.string.focus_pause)
                        focusState.progressFraction > 0f -> stringResource(R.string.focus_resume)
                        focusState.preset.isBreak -> stringResource(R.string.focus_break_start)
                        else -> stringResource(R.string.focus_start)
                    }
                    Button(
                        onClick = onToggleTimer,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = atmo.accent,
                            contentColor = atmo.onAccent
                        ),
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("focus_toggle_button")
                    ) {
                        Icon(
                            imageVector = if (focusState.isRunning) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(19.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = primaryLabel,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }

                    AnimatedVisibility(visible = focusState.progressFraction > 0f || focusState.isRunning) {
                        FrostedGlassSurface(
                            shape = CircleShape,
                            onClick = onResetTimer,
                            pressedScale = 0.90f,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("focus_reset_button")
                        ) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = stringResource(R.string.focus_reset),
                                    tint = atmo.textSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (focusState.todayFocusMinutes > 0 || focusState.todayFocusSessions > 0) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(
                        R.string.focus_today_summary,
                        focusState.todayFocusMinutes,
                        focusState.todayFocusSessions
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = atmo.textSecondary
                )
            }
        }
    }
}

@Composable
private fun BreathingTopCue(breathingState: BreathingGuideUiState) {
    val atmo = LocalSanctuaryAtmosphere.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .padding(top = 6.dp)
            .testTag("breathing_top_cue")
    ) {
        if (breathingState.isRunning) {
            AnimatedContent(
                targetState = breathingState.phase,
                transitionSpec = { fadeIn(tween(320)) togetherWith fadeOut(tween(240)) },
                label = "breathPhaseLabel"
            ) { phase ->
                Text(
                    text = stringResource(phase.labelRes),
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Light),
                    color = atmo.textPrimary
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = breathingState.phaseSecondsLeft.toString(),
                style = MaterialTheme.typography.displayMedium.copy(
                    fontSize = 46.sp,
                    fontWeight = FontWeight.Light
                ),
                color = atmo.accent
            )
            Spacer(Modifier.height(6.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                for (c in 1..breathingState.totalCycles) {
                    val active = c <= breathingState.currentCycle
                    Box(
                        modifier = Modifier
                            .size(if (c == breathingState.currentCycle) 9.dp else 7.dp)
                            .clip(CircleShape)
                            .background(
                                if (active) atmo.accent
                                else atmo.textMuted.copy(alpha = 0.35f)
                            )
                    )
                }
                Spacer(Modifier.width(4.dp))
                Text(
                    text = stringResource(
                        R.string.breathe_cycle_label,
                        breathingState.currentCycle,
                        breathingState.totalCycles
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = atmo.textSecondary
                )
            }
        } else if (breathingState.completedCelebration) {
            FrostedGlassSurface(
                shape = RoundedCornerShape(50),
                tintOverride = atmo.accentContainer,
                borderAccent = atmo.accent.copy(alpha = 0.55f)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = atmo.accent,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = stringResource(R.string.breathe_completed_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = atmo.textPrimary
                    )
                }
            }
        } else {
            Text(
                text = stringResource(breathingState.pattern.labelRes),
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Light),
                color = atmo.textPrimary
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.breathe_idle_hint),
                style = MaterialTheme.typography.bodySmall,
                color = atmo.textSecondary,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun BreathingBottomControls(
    breathingState: BreathingGuideUiState,
    onSelectPattern: (BreathingPattern) -> Unit,
    onToggleGuide: () -> Unit
) {
    val atmo = LocalSanctuaryAtmosphere.current

    FrostedGlassSurface(
        elevated = true,
        shape = RoundedCornerShape(26.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                BreathingPattern.entries.forEach { pattern ->
                    val selected = breathingState.pattern == pattern
                    val interaction = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .lumiPressScale(interaction, pressedScale = 0.95f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (selected) atmo.accentContainer else atmo.glassSubtleFill)
                            .testTag("breathe_pattern_${pattern.name.lowercase()}")
                            .clickable(
                                interactionSource = interaction,
                                indication = null,
                                onClick = { onSelectPattern(pattern) }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(pattern.labelRes),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                            ),
                            color = if (selected) atmo.accent else atmo.textSecondary,
                            maxLines = 1
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            Button(
                onClick = onToggleGuide,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (breathingState.isRunning) atmo.glassSubtleFill else atmo.accent,
                    contentColor = if (breathingState.isRunning) atmo.textPrimary else atmo.onAccent
                ),
                shape = RoundedCornerShape(50),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("breathe_toggle_button")
            ) {
                Icon(
                    imageVector = if (breathingState.isRunning) Icons.Rounded.Stop else Icons.Rounded.Air,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(7.dp))
                Text(
                    text = stringResource(
                        if (breathingState.isRunning) R.string.breathe_stop else R.string.breathe_start
                    ),
                    style = MaterialTheme.typography.labelLarge
                )
            }

            if (breathingState.todayBreathingSessions > 0) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.breathe_today_summary, breathingState.todayBreathingSessions),
                    style = MaterialTheme.typography.labelSmall,
                    color = atmo.textSecondary
                )
            }
        }
    }
}
