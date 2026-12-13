package com.example.ui.sanctuary

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.BubbleChart
import androidx.compose.material.icons.rounded.Eco
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LocalFlorist
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.AuraColor
import com.example.data.CompanionMood
import com.example.data.CompanionProfile
import com.example.data.GrowthStage
import com.example.data.LumiGesture
import com.example.data.LumiMindUiState
import com.example.data.PlayToy
import com.example.data.SanctuaryMode
import com.example.data.TimeOfDayPhase
import com.example.data.TimeOfDayPreference
import com.example.data.TreatItem
import com.example.data.VoiceEmotion
import com.example.data.WeatherAmbience
import com.example.data.WeatherAmbiencePreference
import com.example.ui.theme.FrostedGlassSurface
import com.example.ui.theme.LocalSanctuaryAtmosphere
import com.example.ui.theme.OrbBluePrimary
import com.example.ui.theme.SmoothGlassProgressBar
import com.example.ui.theme.SoftCoralSecondary
import com.example.ui.theme.lumiPressScale
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

@Composable
fun TopSanctuaryHud(
    profile: CompanionProfile,
    mood: CompanionMood,
    timePreference: TimeOfDayPreference,
    resolvedPhase: TimeOfDayPhase,
    onCycleTimePreference: () -> Unit,
    onProfileTap: () -> Unit,
    modifier: Modifier = Modifier,
    isCharging: Boolean = false,
    soundEnabled: Boolean = true,
    onToggleSound: () -> Unit = {},
    weatherPreference: WeatherAmbiencePreference = WeatherAmbiencePreference.AUTO,
    resolvedWeather: WeatherAmbience = WeatherAmbience.CLEAR,
    onSelectWeather: (WeatherAmbiencePreference) -> Unit = {}
) {
    val atmo = LocalSanctuaryAtmosphere.current
    val effFullness = profile.effectiveFullness()
    val effHappiness = profile.effectiveHappiness()
    val aura = profile.resolvedAura()
    val stage = profile.growthStage()
    val timeToggleCd = stringResource(R.string.cd_time_of_day)
    val soundToggleCd = stringResource(R.string.cd_sound_toggle)
    val weatherToggleCd = stringResource(R.string.cd_weather_toggle)
    val expandHudCd = stringResource(R.string.cd_expand_hud)

    var expanded by remember { mutableStateOf(false) }
    var weatherTrayOpen by remember { mutableStateOf(false) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "hudChevron"
    )

    val phaseIcon = when (resolvedPhase) {
        TimeOfDayPhase.MORNING -> Icons.Rounded.WbTwilight
        TimeOfDayPhase.DAY -> Icons.Rounded.WbSunny
        TimeOfDayPhase.DUSK -> Icons.Rounded.WbTwilight
        TimeOfDayPhase.NIGHT -> Icons.Rounded.NightsStay
    }

    val weatherIcon = weatherIconFor(resolvedWeather)

    val fullnessColor = if (atmo.isDark) Color(0xFF74B8FF) else OrbBluePrimary
    val happinessColor = if (atmo.isDark) Color(0xFFFF9BB5) else SoftCoralSecondary

    FrostedGlassSurface(
        modifier = modifier
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .widthIn(max = 500.dp)
            .fillMaxWidth()
            .testTag("top_sanctuary_hud"),
        shape = RoundedCornerShape(26.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 9.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val expandInteraction = remember { MutableInteractionSource() }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .weight(1f)
                        .lumiPressScale(expandInteraction, pressedScale = 0.97f)
                        .clip(RoundedCornerShape(16.dp))
                        .semantics { contentDescription = expandHudCd }
                        .clickable(
                            interactionSource = expandInteraction,
                            indication = ripple(bounded = true),
                            onClick = { expanded = !expanded }
                        )
                        .padding(vertical = 4.dp, horizontal = 2.dp)
                ) {
                    // Luminous orb indicator
                    Box(
                        modifier = Modifier
                            .size(13.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(Color.White, aura.bodyCore, aura.haloGlow)
                                )
                            )
                    )
                    Spacer(Modifier.width(9.dp))
                    Text(
                        text = profile.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = atmo.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.width(7.dp))
                    // Subtle mood + charging pill
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(
                                if (isCharging) Color(0xFFFFD866).copy(alpha = if (atmo.isDark) 0.24f else 0.36f)
                                else atmo.accentContainer
                            )
                            .padding(horizontal = 8.dp, vertical = 2.5.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (isCharging) {
                                Icon(
                                    imageVector = Icons.Rounded.Bolt,
                                    contentDescription = stringResource(R.string.charging_badge),
                                    tint = if (atmo.isDark) Color(0xFFFFDE7A) else Color(0xFFB57C00),
                                    modifier = Modifier.size(11.dp)
                                )
                                Spacer(Modifier.width(2.dp))
                            }
                            Text(
                                text = stringResource(mood.labelRes),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isCharging) {
                                    if (atmo.isDark) Color(0xFFFFE599) else Color(0xFF8C6000)
                                } else {
                                    atmo.accent
                                },
                                maxLines = 1
                            )
                        }
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.stat_bond_level, profile.bondLevel.toInt()),
                        style = MaterialTheme.typography.labelMedium,
                        color = atmo.textSecondary,
                        maxLines = 1
                    )
                    Spacer(Modifier.width(2.dp))
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = null,
                        tint = atmo.textMuted,
                        modifier = Modifier
                            .size(16.dp)
                            .graphicsLayer { rotationZ = chevronRotation }
                    )
                }

                Spacer(Modifier.width(4.dp))

                // Minimal quiet icon controls
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HudMiniIconButton(
                        icon = if (soundEnabled) Icons.AutoMirrored.Rounded.VolumeUp
                        else Icons.AutoMirrored.Rounded.VolumeOff,
                        active = soundEnabled,
                        contentDesc = soundToggleCd,
                        testTag = "hud_sound_toggle",
                        onClick = onToggleSound
                    )
                    HudMiniIconButton(
                        icon = weatherIcon,
                        active = weatherTrayOpen || resolvedWeather != WeatherAmbience.CLEAR,
                        contentDesc = weatherToggleCd,
                        testTag = "weather_toggle_button",
                        onClick = { weatherTrayOpen = !weatherTrayOpen }
                    )
                    HudMiniIconButton(
                        icon = phaseIcon,
                        active = true,
                        label = stringResource(timePreference.labelRes),
                        contentDesc = timeToggleCd,
                        testTag = "time_phase_toggle",
                        onClick = onCycleTimePreference
                    )
                }
            }

            // Collapsible seasonal weather ambience pill tray
            AnimatedVisibility(
                visible = weatherTrayOpen,
                enter = fadeIn(tween(180)) + expandVertically(tween(220)),
                exit = fadeOut(tween(140)) + shrinkVertically(tween(180))
            ) {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 2.dp)
                        .testTag("weather_picker_tray"),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(WeatherAmbiencePreference.entries) { pref ->
                        val selected = pref == weatherPreference
                        val pillIcon = weatherPrefIconFor(pref)
                        val pillInteraction = remember { MutableInteractionSource() }
                        Box(
                            modifier = Modifier
                                .lumiPressScale(pillInteraction, pressedScale = 0.93f)
                                .clip(RoundedCornerShape(50))
                                .background(if (selected) atmo.accentContainer else atmo.glassSubtleFill)
                                .then(
                                    if (selected) Modifier.border(1.dp, atmo.accent.copy(alpha = 0.65f), RoundedCornerShape(50))
                                    else Modifier
                                )
                                .testTag("weather_pill_${pref.name.lowercase()}")
                                .clickable(
                                    interactionSource = pillInteraction,
                                    indication = ripple(bounded = true),
                                    onClick = {
                                        onSelectWeather(pref)
                                        weatherTrayOpen = false
                                    }
                                )
                                .padding(horizontal = 10.dp, vertical = 7.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = pillIcon,
                                    contentDescription = null,
                                    tint = if (selected) atmo.accent else atmo.textSecondary,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = stringResource(pref.labelRes),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                    ),
                                    color = if (selected) atmo.accent else atmo.textPrimary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            // Collapsed state: ultra-slim dual luminous micro-bars so Lumi keeps maximum stage space
            AnimatedVisibility(
                visible = !expanded,
                enter = fadeIn(tween(180)) + expandVertically(tween(220)),
                exit = fadeOut(tween(150)) + shrinkVertically(tween(200))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, bottom = 1.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SmoothGlassProgressBar(
                        progress = effFullness / 100f,
                        color = fullnessColor,
                        height = 3.5.dp,
                        modifier = Modifier.weight(1f)
                    )
                    SmoothGlassProgressBar(
                        progress = effHappiness / 100f,
                        color = happinessColor,
                        height = 3.5.dp,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Expanded state: detailed care percentages + stage info + quick shortcut to Growth/Memories
            AnimatedVisibility(
                visible = expanded,
                enter = fadeIn(tween(220)) + expandVertically(
                    animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy)
                ),
                exit = fadeOut(tween(160)) + shrinkVertically(tween(200))
            ) {
                Column(modifier = Modifier.padding(top = 10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        MiniStatusMeter(
                            label = stringResource(R.string.stat_fullness),
                            value = effFullness,
                            accentColor = fullnessColor,
                            icon = Icons.Rounded.Restaurant,
                            modifier = Modifier.weight(1f)
                        )
                        MiniStatusMeter(
                            label = stringResource(R.string.stat_happiness),
                            value = effHappiness,
                            accentColor = happinessColor,
                            icon = Icons.Rounded.Favorite,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Spacer(Modifier.height(10.dp))

                    val profileShortcutInteraction = remember { MutableInteractionSource() }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .lumiPressScale(profileShortcutInteraction, pressedScale = 0.98f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(atmo.glassSubtleFill)
                            .clickable(
                                interactionSource = profileShortcutInteraction,
                                indication = ripple(bounded = true),
                                onClick = {
                                    expanded = false
                                    onProfileTap()
                                }
                            )
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = atmo.accent,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "${stringResource(R.string.growth_stage_badge, stage.stageNumber)} ・ ${stringResource(stage.labelRes)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = atmo.textPrimary
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = stringResource(R.string.hud_open_chronicle),
                                style = MaterialTheme.typography.labelSmall,
                                color = atmo.accent
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = null,
                                tint = atmo.accent,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

internal fun weatherIconFor(weather: WeatherAmbience): ImageVector = when (weather) {
    WeatherAmbience.CLEAR -> Icons.Rounded.WbSunny
    WeatherAmbience.GENTLE_RAIN -> Icons.Rounded.WaterDrop
    WeatherAmbience.SAKURA -> Icons.Rounded.LocalFlorist
    WeatherAmbience.FIREFLY_BREEZE -> Icons.Rounded.AutoAwesome
    WeatherAmbience.AUTUMN_LEAVES -> Icons.Rounded.Eco
    WeatherAmbience.WINTER_SNOW -> Icons.Rounded.AcUnit
}

internal fun weatherPrefIconFor(pref: WeatherAmbiencePreference): ImageVector = when (pref) {
    WeatherAmbiencePreference.AUTO -> Icons.Rounded.AutoAwesome
    WeatherAmbiencePreference.CLEAR -> Icons.Rounded.WbSunny
    WeatherAmbiencePreference.GENTLE_RAIN -> Icons.Rounded.WaterDrop
    WeatherAmbiencePreference.SAKURA -> Icons.Rounded.LocalFlorist
    WeatherAmbiencePreference.FIREFLY_BREEZE -> Icons.Rounded.AutoAwesome
    WeatherAmbiencePreference.AUTUMN_LEAVES -> Icons.Rounded.Eco
    WeatherAmbiencePreference.WINTER_SNOW -> Icons.Rounded.AcUnit
}

@Composable
private fun HudMiniIconButton(
    icon: ImageVector,
    active: Boolean,
    contentDesc: String,
    testTag: String,
    onClick: () -> Unit,
    label: String? = null
) {
    val atmo = LocalSanctuaryAtmosphere.current
    val interaction = remember { MutableInteractionSource() }
    val shape = if (label != null) RoundedCornerShape(50) else CircleShape

    Box(
        modifier = Modifier
            .testTag(testTag)
            .semantics { contentDescription = contentDesc }
            .lumiPressScale(interaction, pressedScale = 0.90f)
            .minimumInteractiveComponentSize()
            .clip(shape)
            .background(atmo.glassSubtleFill)
            .clickable(
                interactionSource = interaction,
                indication = ripple(bounded = true),
                onClick = onClick
            )
            .padding(
                horizontal = if (label != null) 9.dp else 8.dp,
                vertical = 7.dp
            ),
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (active) atmo.accent else atmo.textMuted,
                modifier = Modifier.size(15.dp)
            )
            if (label != null) {
                Spacer(Modifier.width(4.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = atmo.textSecondary,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun MiniStatusMeter(
    label: String,
    value: Int,
    accentColor: Color,
    icon: ImageVector,
    modifier: Modifier = Modifier
) {
    val atmo = LocalSanctuaryAtmosphere.current
    Column(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(13.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = atmo.textSecondary
                )
            }
            Text(
                text = "$value%",
                style = MaterialTheme.typography.labelMedium,
                color = atmo.textPrimary
            )
        }
        Spacer(Modifier.height(5.dp))
        SmoothGlassProgressBar(
            progress = value / 100f,
            color = accentColor,
            height = 6.dp
        )
    }
}

@Composable
fun NapLampControls(
    visible: Boolean,
    isNapping: Boolean,
    mindState: LumiMindUiState,
    onToggleNap: () -> Unit,
    onSenseMind: () -> Unit,
    onDismissMindError: () -> Unit,
    modifier: Modifier = Modifier,
    onEnterDeskMode: () -> Unit = {},
    isListeningVoice: Boolean = false,
    voicePartialText: String = "",
    voiceReactionWhisper: String? = null,
    voiceEmotion: VoiceEmotion? = null,
    onToggleVoiceTalk: () -> Unit = {}
) {
    val atmo = LocalSanctuaryAtmosphere.current
    val senseCd = stringResource(R.string.cd_sense_mind)
    val deskCd = stringResource(R.string.cd_desk_mode)
    val voiceCd = stringResource(R.string.cd_voice_talk)
    val isThinking = mindState is LumiMindUiState.Thinking

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(240)) + slideInVertically { it / 2 },
        exit = fadeOut(tween(180)) + slideOutVertically { it / 2 },
        modifier = modifier
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 2.dp)
        ) {
            // Contextual floating voice listening bubble
            AnimatedVisibility(
                visible = isListeningVoice,
                enter = fadeIn(tween(200)) + slideInVertically { it / 3 },
                exit = fadeOut(tween(160)) + slideOutVertically { it / 3 }
            ) {
                val pulseTransition = rememberInfiniteTransition(label = "voiceListeningDot")
                val dotAlpha by pulseTransition.animateFloat(
                    initialValue = 0.35f,
                    targetValue = 1.0f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 620),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "voiceDotAlpha"
                )
                FrostedGlassSurface(
                    elevated = true,
                    shape = RoundedCornerShape(22.dp),
                    borderAccent = atmo.accent,
                    modifier = Modifier
                        .padding(bottom = 10.dp)
                        .widthIn(max = 360.dp)
                        .testTag("voice_listening_bubble")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 15.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(SoftCoralSecondary.copy(alpha = dotAlpha))
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = voicePartialText.ifBlank { stringResource(R.string.voice_listening_hint) },
                            style = MaterialTheme.typography.bodySmall,
                            color = atmo.textPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Contextual voice emotion whisper banner
            AnimatedVisibility(
                visible = !isListeningVoice && !voiceReactionWhisper.isNullOrBlank(),
                enter = fadeIn(tween(240)) + slideInVertically { it / 3 },
                exit = fadeOut(tween(200)) + slideOutVertically { it / 3 }
            ) {
                val whisperText = voiceReactionWhisper ?: ""
                val whisperAccent = voiceEmotion?.accentColor ?: atmo.accent
                FrostedGlassSurface(
                    elevated = true,
                    shape = RoundedCornerShape(22.dp),
                    borderAccent = whisperAccent,
                    modifier = Modifier
                        .padding(bottom = 10.dp)
                        .widthIn(max = 360.dp)
                        .testTag("voice_whisper_banner")
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 15.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.Start
                    ) {
                        if (voiceEmotion != null) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(whisperAccent)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = stringResource(voiceEmotion.labelRes),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = whisperAccent
                                )
                            }
                            Spacer(Modifier.height(3.dp))
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = whisperAccent,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(7.dp))
                            Text(
                                text = whisperText,
                                style = MaterialTheme.typography.bodySmall,
                                color = atmo.textPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Mind error retry banner
            if (mindState is LumiMindUiState.Error) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.92f),
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .padding(bottom = 10.dp)
                        .widthIn(max = 400.dp)
                        .testTag("mind_error_banner")
                        .clickable(onClick = onSenseMind)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = mindState.message,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.action_retry),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = {
                                    onDismissMindError()
                                    onSenseMind()
                                })
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            // Quiet single-row thumb cluster (Hero Voice Pill + 3 Frosted Orb Actions — zero horizontal scroll)
            val voiceFill by animateColorAsState(
                targetValue = if (isListeningVoice) atmo.accent else atmo.glassFillElevated,
                animationSpec = tween(260),
                label = "voiceHeroFill"
            )
            val voiceContent by animateColorAsState(
                targetValue = if (isListeningVoice) atmo.onAccent else atmo.textPrimary,
                animationSpec = tween(260),
                label = "voiceHeroContent"
            )

            Row(
                modifier = Modifier.widthIn(max = 420.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Hero Voice Talk Pill
                FrostedGlassSurface(
                    shape = RoundedCornerShape(50),
                    tintOverride = voiceFill,
                    borderAccent = if (isListeningVoice) atmo.accent else atmo.accent.copy(alpha = 0.55f),
                    borderWidth = if (isListeningVoice) 1.5.dp else 1.dp,
                    onClick = onToggleVoiceTalk,
                    pressedScale = 0.93f,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("voice_talk_button")
                        .semantics { contentDescription = voiceCd }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxHeight()
                            .padding(horizontal = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = if (isListeningVoice) Icons.Rounded.GraphicEq else Icons.Rounded.Mic,
                            contentDescription = null,
                            tint = if (isListeningVoice) atmo.onAccent else atmo.accent,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(7.dp))
                        Text(
                            text = stringResource(
                                if (isListeningVoice) R.string.voice_listening_label else R.string.voice_talk_action
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            color = voiceContent,
                            maxLines = 1
                        )
                    }
                }

                // Compact Glass Orb: Nap Lamp
                GlassActionOrb(
                    icon = if (isNapping) Icons.Rounded.WbSunny else Icons.Rounded.Bedtime,
                    label = stringResource(if (isNapping) R.string.action_wake_short else R.string.action_nap_short),
                    contentDesc = stringResource(if (isNapping) R.string.nap_lamp_wake else R.string.nap_lamp_start),
                    active = isNapping,
                    testTag = "nap_lamp_button",
                    onClick = onToggleNap
                )

                // Compact Glass Orb: Sense Inner Mind
                GlassActionOrb(
                    icon = Icons.Rounded.Psychology,
                    label = stringResource(R.string.action_mind_short),
                    contentDesc = senseCd,
                    active = isThinking,
                    loading = isThinking,
                    enabled = !isThinking,
                    testTag = "sense_mind_button",
                    onClick = onSenseMind
                )

                // Compact Glass Orb: Ambient Desk Clock
                GlassActionOrb(
                    icon = Icons.Rounded.Schedule,
                    label = stringResource(R.string.action_desk_short),
                    contentDesc = deskCd,
                    active = false,
                    testTag = "desk_mode_button",
                    onClick = onEnterDeskMode
                )
            }

            // Quiet hint only when napping so awake home screen stays spacious and pure
            AnimatedVisibility(
                visible = isNapping,
                enter = fadeIn(tween(240)),
                exit = fadeOut(tween(180))
            ) {
                Text(
                    text = stringResource(R.string.hint_nap_active),
                    style = MaterialTheme.typography.labelSmall,
                    color = atmo.textSecondary.copy(alpha = 0.85f),
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun GlassActionOrb(
    icon: ImageVector,
    label: String,
    contentDesc: String,
    active: Boolean,
    testTag: String,
    onClick: () -> Unit,
    loading: Boolean = false,
    enabled: Boolean = true
) {
    val atmo = LocalSanctuaryAtmosphere.current
    val fill by animateColorAsState(
        targetValue = if (active) atmo.accent else atmo.glassFill,
        animationSpec = tween(250),
        label = "orbFill"
    )
    val iconTint by animateColorAsState(
        targetValue = if (active) atmo.onAccent else atmo.accent,
        animationSpec = tween(250),
        label = "orbTint"
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(top = 2.dp)
    ) {
        FrostedGlassSurface(
            shape = CircleShape,
            tintOverride = fill,
            borderAccent = if (active) atmo.accent else null,
            onClick = onClick,
            enabled = enabled,
            pressedScale = 0.90f,
            modifier = Modifier
                .size(48.dp)
                .testTag(testTag)
                .semantics { contentDescription = contentDesc }
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                if (loading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = iconTint
                    )
                } else {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(3.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = atmo.textSecondary,
            maxLines = 1
        )
    }
}

@Composable
fun FeedTreatTray(
    visible: Boolean,
    favoriteTreat: TreatItem?,
    onSelectTreat: (TreatItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val atmo = LocalSanctuaryAtmosphere.current
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(240)) + slideInVertically { it / 2 },
        exit = fadeOut(tween(180)) + slideOutVertically { it / 2 },
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = stringResource(R.string.hint_feed),
                style = MaterialTheme.typography.labelSmall,
                color = atmo.textSecondary
            )
            Spacer(Modifier.height(10.dp))
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(TreatItem.entries) { treat ->
                    TreatCard(
                        treat = treat,
                        isFavorite = treat == favoriteTreat,
                        onClick = { onSelectTreat(treat) }
                    )
                }
            }
        }
    }
}

@Composable
private fun TreatCard(
    treat: TreatItem,
    isFavorite: Boolean,
    onClick: () -> Unit
) {
    val atmo = LocalSanctuaryAtmosphere.current
    FrostedGlassSurface(
        elevated = true,
        shape = RoundedCornerShape(22.dp),
        borderAccent = if (isFavorite) SoftCoralSecondary else null,
        borderWidth = if (isFavorite) 1.5.dp else 1.dp,
        onClick = onClick,
        pressedScale = 0.92f,
        modifier = Modifier
            .width(114.dp)
            .testTag("treat_card_${treat.name.lowercase()}")
            .minimumInteractiveComponentSize()
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            if (isFavorite) {
                Icon(
                    imageVector = Icons.Rounded.Favorite,
                    contentDescription = stringResource(R.string.favorite_treat_label),
                    tint = SoftCoralSecondary,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(13.dp)
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier.size(42.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(
                                        treat.accentColor.copy(alpha = 0.35f),
                                        Color.Transparent
                                    )
                                )
                            )
                    )
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(Color.White, treat.primaryColor, treat.accentColor)
                                )
                            )
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(treat.nameRes),
                    style = MaterialTheme.typography.labelSmall,
                    color = atmo.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "+${treat.fullnessGain}",
                    style = MaterialTheme.typography.labelMedium,
                    color = atmo.accent
                )
            }
        }
    }
}

@Composable
fun PlayToyBar(
    visible: Boolean,
    selectedToy: PlayToy,
    onSelectToy: (PlayToy) -> Unit,
    modifier: Modifier = Modifier
) {
    val atmo = LocalSanctuaryAtmosphere.current
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(240)) + slideInVertically { it / 2 },
        exit = fadeOut(tween(180)) + slideOutVertically { it / 2 },
        modifier = modifier
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
        ) {
            val hintRes = when (selectedToy) {
                PlayToy.LIGHT_BALL -> R.string.hint_play_ball
                PlayToy.BUBBLES -> R.string.hint_play_bubbles
                PlayToy.FIREFLY_CHASE -> R.string.hint_play_firefly
            }
            Text(
                text = stringResource(hintRes),
                style = MaterialTheme.typography.labelSmall,
                color = atmo.textSecondary
            )
            Spacer(Modifier.height(10.dp))

            val toys = PlayToy.entries
            val selectedIndex = toys.indexOf(selectedToy).coerceAtLeast(0)

            FrostedGlassSurface(
                elevated = true,
                shape = RoundedCornerShape(50),
                modifier = Modifier
                    .widthIn(max = 390.dp)
                    .fillMaxWidth()
            ) {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(5.dp)
                ) {
                    val itemWidth = maxWidth / toys.size
                    val indicatorOffset by animateDpAsState(
                        targetValue = itemWidth * selectedIndex,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioLowBouncy,
                            stiffness = Spring.StiffnessMedium
                        ),
                        label = "toySlideOffset"
                    )

                    // Sliding active capsule
                    Box(
                        modifier = Modifier
                            .offset(x = indicatorOffset)
                            .width(itemWidth)
                            .height(44.dp)
                            .clip(RoundedCornerShape(50))
                            .background(atmo.accent)
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        toys.forEach { toy ->
                            val isSelected = toy == selectedToy
                            val contentColor by animateColorAsState(
                                targetValue = if (isSelected) atmo.onAccent else atmo.textSecondary,
                                animationSpec = tween(220),
                                label = "toyFg"
                            )
                            val toyIcon = when (toy) {
                                PlayToy.LIGHT_BALL -> Icons.Rounded.WbSunny
                                PlayToy.BUBBLES -> Icons.Rounded.BubbleChart
                                PlayToy.FIREFLY_CHASE -> Icons.Rounded.AutoAwesome
                            }
                            val interaction = remember { MutableInteractionSource() }
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp)
                                    .lumiPressScale(interaction, pressedScale = 0.95f)
                                    .clip(RoundedCornerShape(50))
                                    .testTag("toy_button_${toy.name.lowercase()}")
                                    .clickable(
                                        interactionSource = interaction,
                                        indication = null,
                                        onClick = { onSelectToy(toy) }
                                    ),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = toyIcon,
                                    contentDescription = null,
                                    tint = contentColor,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = stringResource(toy.labelRes),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = contentColor,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FloatingSanctuaryDock(
    activeMode: SanctuaryMode,
    onSelectMode: (SanctuaryMode) -> Unit,
    modifier: Modifier = Modifier,
    cravedMode: SanctuaryMode? = null
) {
    val atmo = LocalSanctuaryAtmosphere.current
    val modes = remember {
        listOf(
            SanctuaryMode.HOME,
            SanctuaryMode.FEED,
            SanctuaryMode.PLAY,
            SanctuaryMode.MEMORIES
        )
    }
    val selectedIndex = modes.indexOf(activeMode).coerceAtLeast(0)

    FrostedGlassSurface(
        elevated = true,
        shape = RoundedCornerShape(32.dp),
        modifier = modifier
            .navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 12.dp)
            .widthIn(max = 450.dp)
            .fillMaxWidth()
            .testTag("sanctuary_dock")
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 7.dp, vertical = 6.dp)
        ) {
            val slotWidth = maxWidth / modes.size
            val indicatorOffset by animateDpAsState(
                targetValue = slotWidth * selectedIndex,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioLowBouncy,
                    stiffness = Spring.StiffnessMediumLow
                ),
                label = "dockSlideOffset"
            )

            // Spring-sliding active pill behind icons
            Box(
                modifier = Modifier
                    .offset(x = indicatorOffset)
                    .width(slotWidth)
                    .height(52.dp)
                    .padding(horizontal = 2.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(atmo.accentContainer)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                DockItem(
                    mode = SanctuaryMode.HOME,
                    label = stringResource(R.string.nav_home),
                    selectedIcon = Icons.Rounded.Home,
                    unselectedIcon = Icons.Outlined.Home,
                    selected = activeMode == SanctuaryMode.HOME,
                    cravingPulse = cravedMode == SanctuaryMode.HOME,
                    onClick = { onSelectMode(SanctuaryMode.HOME) },
                    modifier = Modifier.weight(1f)
                )
                DockItem(
                    mode = SanctuaryMode.FEED,
                    label = stringResource(R.string.nav_feed),
                    selectedIcon = Icons.Rounded.Restaurant,
                    unselectedIcon = Icons.Outlined.Restaurant,
                    selected = activeMode == SanctuaryMode.FEED,
                    cravingPulse = cravedMode == SanctuaryMode.FEED,
                    onClick = { onSelectMode(SanctuaryMode.FEED) },
                    modifier = Modifier.weight(1f)
                )
                DockItem(
                    mode = SanctuaryMode.PLAY,
                    label = stringResource(R.string.nav_play),
                    selectedIcon = Icons.Rounded.SportsEsports,
                    unselectedIcon = Icons.Outlined.SportsEsports,
                    selected = activeMode == SanctuaryMode.PLAY,
                    cravingPulse = cravedMode == SanctuaryMode.PLAY,
                    onClick = { onSelectMode(SanctuaryMode.PLAY) },
                    modifier = Modifier.weight(1f)
                )
                DockItem(
                    mode = SanctuaryMode.MEMORIES,
                    label = stringResource(R.string.nav_memories),
                    selectedIcon = Icons.Rounded.AutoStories,
                    unselectedIcon = Icons.Outlined.AutoStories,
                    selected = activeMode == SanctuaryMode.MEMORIES,
                    cravingPulse = cravedMode == SanctuaryMode.MEMORIES,
                    onClick = { onSelectMode(SanctuaryMode.MEMORIES) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun DockItem(
    mode: SanctuaryMode,
    label: String,
    selectedIcon: ImageVector,
    unselectedIcon: ImageVector,
    selected: Boolean,
    cravingPulse: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val atmo = LocalSanctuaryAtmosphere.current
    val interaction = remember { MutableInteractionSource() }
    val pulseTransition = rememberInfiniteTransition(label = "cravingPulse")
    val glowAlpha by pulseTransition.animateFloat(
        initialValue = 0.16f,
        targetValue = 0.48f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200),
            repeatMode = RepeatMode.Reverse
        ),
        label = "cravingGlowAlpha"
    )
    val showCraving = cravingPulse && !selected
    val contentColor by animateColorAsState(
        targetValue = when {
            selected -> atmo.accent
            showCraving -> SoftCoralSecondary
            else -> atmo.textSecondary
        },
        animationSpec = tween(220),
        label = "dockIcon"
    )
    val iconScale by animateFloatAsState(
        targetValue = if (selected) 1.08f else 1.0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "dockIconScale"
    )

    Box(
        modifier = modifier
            .height(52.dp)
            .padding(horizontal = 2.dp)
            .lumiPressScale(interaction, pressedScale = 0.92f)
            .clip(RoundedCornerShape(24.dp))
            .then(
                if (showCraving) {
                    Modifier
                        .background(SoftCoralSecondary.copy(alpha = glowAlpha * 0.35f))
                        .border(
                            width = 1.2.dp,
                            color = SoftCoralSecondary.copy(alpha = glowAlpha),
                            shape = RoundedCornerShape(24.dp)
                        )
                } else {
                    Modifier
                }
            )
            .testTag("dock_tab_${mode.name.lowercase()}")
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        if (showCraving) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = 14.dp, top = 5.dp)
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(SoftCoralSecondary.copy(alpha = (glowAlpha * 2f).coerceIn(0.45f, 1f)))
            )
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = if (selected) selectedIcon else unselectedIcon,
                contentDescription = label,
                tint = contentColor,
                modifier = Modifier
                    .size(21.dp)
                    .graphicsLayer {
                        scaleX = iconScale
                        scaleY = iconScale
                    }
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                ),
                color = contentColor,
                maxLines = 1
            )
        }
    }
}

@Composable
fun AmbientDeskOverlay(
    companionName: String,
    auraColor: AuraColor,
    isCharging: Boolean,
    batteryPercent: Int,
    onExitDeskMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    val atmo = LocalSanctuaryAtmosphere.current
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            nowMillis = System.currentTimeMillis()
            delay(5_000L)
        }
    }
    val timeFormatter = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val dateFormatter = remember { SimpleDateFormat("M月d日 (E)", Locale.JAPAN) }
    val dateObj = remember(nowMillis) { Date(nowMillis) }
    val interactionSource = remember { MutableInteractionSource() }
    val pulseTransition = rememberInfiniteTransition(label = "deskDot")
    val dotScale by pulseTransition.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.25f,
        animationSpec = infiniteRepeatable(
            animation = tween(2200),
            repeatMode = RepeatMode.Reverse
        ),
        label = "deskDotScale"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("ambient_desk_overlay")
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onExitDeskMode
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 30.dp)
    ) {
        Column(
            modifier = Modifier.align(Alignment.TopCenter),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = timeFormatter.format(dateObj),
                style = MaterialTheme.typography.displayLarge.copy(
                    fontSize = 68.sp,
                    fontWeight = FontWeight.Light,
                    letterSpacing = 2.5.sp
                ),
                color = atmo.textPrimary.copy(alpha = 0.88f)
            )
            Spacer(Modifier.height(4.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = dateFormatter.format(dateObj),
                    style = MaterialTheme.typography.bodyMedium,
                    color = atmo.textSecondary.copy(alpha = 0.85f)
                )
                if (isCharging) {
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
            }
        }

        Column(
            modifier = Modifier.align(Alignment.BottomCenter),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .graphicsLayer {
                        scaleX = dotScale
                        scaleY = dotScale
                    }
                    .clip(CircleShape)
                    .background(auraColor.haloGlow.copy(alpha = 0.72f))
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = "$companionName ・ ${stringResource(R.string.desk_mode_exit_hint)}",
                style = MaterialTheme.typography.labelSmall,
                color = atmo.textSecondary.copy(alpha = 0.72f)
            )
        }
    }
}

@Composable
fun EvolutionCelebrationOverlay(
    stage: GrowthStage,
    companionName: String,
    auraColor: AuraColor,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val atmo = LocalSanctuaryAtmosphere.current
    val newlyUnlocked = remember(stage) {
        LumiGesture.entries.filter { it.requiredStage == stage }
    }
    val dismissInteraction = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = if (atmo.isDark) 0.42f else 0.18f))
            .navigationBarsPadding()
            .padding(horizontal = 22.dp, vertical = 28.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        FrostedGlassSurface(
            elevated = true,
            shape = RoundedCornerShape(30.dp),
            borderAccent = auraColor.haloGlow,
            borderWidth = 1.5.dp,
            modifier = Modifier
                .widthIn(max = 400.dp)
                .fillMaxWidth()
                .testTag("evolution_celebration_card")
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 22.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(atmo.accentContainer)
                        .padding(horizontal = 13.dp, vertical = 5.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = atmo.accent,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.growth_celebration_badge),
                            style = MaterialTheme.typography.labelMedium,
                            color = atmo.accent
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))

                Text(
                    text = "$companionName ・ ${stringResource(R.string.growth_stage_badge, stage.stageNumber)}「${stringResource(stage.labelRes)}」",
                    style = MaterialTheme.typography.titleLarge,
                    color = atmo.textPrimary,
                    textAlign = TextAlign.Center
                )

                Spacer(Modifier.height(8.dp))

                Text(
                    text = stringResource(stage.descRes),
                    style = MaterialTheme.typography.bodyMedium,
                    color = atmo.textSecondary,
                    textAlign = TextAlign.Center
                )

                if (newlyUnlocked.isNotEmpty()) {
                    Spacer(Modifier.height(14.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        newlyUnlocked.forEach { gesture ->
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(atmo.accentContainer)
                                    .padding(horizontal = 11.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    text = "+ ${stringResource(gesture.labelRes)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = atmo.accent
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(18.dp))

                Button(
                    onClick = onDismiss,
                    interactionSource = dismissInteraction,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = atmo.accent,
                        contentColor = atmo.onAccent
                    ),
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .lumiPressScale(dismissInteraction, pressedScale = 0.96f)
                        .testTag("evolution_celebration_dismiss")
                ) {
                    Text(
                        text = stringResource(R.string.growth_celebration_dismiss),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}
