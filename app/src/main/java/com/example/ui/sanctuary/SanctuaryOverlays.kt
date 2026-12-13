package com.example.ui.sanctuary

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.BubbleChart
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.AuraColor
import com.example.data.CompanionMood
import com.example.data.CompanionProfile
import com.example.data.LumiMindUiState
import com.example.data.PlayToy
import com.example.data.SanctuaryMode
import com.example.data.TimeOfDayPhase
import com.example.data.TimeOfDayPreference
import com.example.data.TreatItem
import com.example.ui.theme.OrbBluePrimary
import com.example.ui.theme.SoftCoralSecondary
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
    onToggleSound: () -> Unit = {}
) {
    val effFullness = profile.effectiveFullness()
    val effHappiness = profile.effectiveHappiness()
    val aura = profile.resolvedAura()
    val timeToggleCd = stringResource(R.string.cd_time_of_day)
    val soundToggleCd = stringResource(R.string.cd_sound_toggle)

    val phaseIcon = when (resolvedPhase) {
        TimeOfDayPhase.MORNING -> Icons.Rounded.WbTwilight
        TimeOfDayPhase.DAY -> Icons.Rounded.WbSunny
        TimeOfDayPhase.DUSK -> Icons.Rounded.WbTwilight
        TimeOfDayPhase.NIGHT -> Icons.Rounded.NightsStay
    }

    Surface(
        modifier = modifier
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .widthIn(max = 520.dp)
            .fillMaxWidth()
            .testTag("top_sanctuary_hud"),
        color = MaterialTheme.colorScheme.background.copy(alpha = 0.88f),
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(onClick = onProfileTap)
                        .padding(vertical = 4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(aura.bodyCore)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = profile.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        color = if (isCharging) Color(0xFFFFE599).copy(alpha = 0.45f)
                        else aura.bodyCore.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(50)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (isCharging) {
                                Icon(
                                    imageVector = Icons.Rounded.Bolt,
                                    contentDescription = stringResource(R.string.charging_badge),
                                    tint = Color(0xFFC58A00),
                                    modifier = Modifier.size(12.dp)
                                )
                                Spacer(Modifier.width(2.dp))
                            }
                            Text(
                                text = stringResource(mood.labelRes),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isCharging) Color(0xFF8C6200) else aura.bodyCore,
                                maxLines = 1
                            )
                        }
                    }
                }

                Spacer(Modifier.width(4.dp))

                // Quick subtle sound toggle
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = CircleShape,
                    modifier = Modifier
                        .testTag("hud_sound_toggle")
                        .semantics { contentDescription = soundToggleCd }
                        .clip(CircleShape)
                        .minimumInteractiveComponentSize()
                        .clickable(onClick = onToggleSound)
                ) {
                    Box(
                        modifier = Modifier.padding(7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (soundEnabled) Icons.AutoMirrored.Rounded.VolumeUp
                            else Icons.AutoMirrored.Rounded.VolumeOff,
                            contentDescription = null,
                            tint = if (soundEnabled) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }

                Spacer(Modifier.width(4.dp))

                // Time-of-day atmospheric switcher pill
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .testTag("time_phase_toggle")
                        .semantics { contentDescription = timeToggleCd }
                        .clip(RoundedCornerShape(50))
                        .minimumInteractiveComponentSize()
                        .clickable(onClick = onCycleTimePreference)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = phaseIcon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = stringResource(timePreference.labelRes),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(Modifier.width(4.dp))

                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(50)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(Modifier.width(3.dp))
                        Text(
                            text = stringResource(R.string.stat_bond_level, profile.bondLevel.toInt()),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                MiniStatusMeter(
                    label = stringResource(R.string.stat_fullness),
                    value = effFullness,
                    accentColor = OrbBluePrimary,
                    icon = Icons.Rounded.Restaurant,
                    modifier = Modifier.weight(1f)
                )
                MiniStatusMeter(
                    label = stringResource(R.string.stat_happiness),
                    value = effHappiness,
                    accentColor = SoftCoralSecondary,
                    icon = Icons.Rounded.Favorite,
                    modifier = Modifier.weight(1f)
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
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = "$value%",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Spacer(Modifier.height(4.dp))
        LinearProgressIndicator(
            progress = { (value / 100f).coerceIn(0f, 1f) },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(50)),
            color = accentColor,
            trackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f),
            strokeCap = StrokeCap.Round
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
    onToggleVoiceTalk: () -> Unit = {}
) {
    val senseCd = stringResource(R.string.cd_sense_mind)
    val deskCd = stringResource(R.string.cd_desk_mode)
    val voiceCd = stringResource(R.string.cd_voice_talk)
    val scrollState = rememberScrollState()

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + slideInVertically { it / 2 },
        exit = fadeOut() + slideOutVertically { it / 2 },
        modifier = modifier
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
        ) {
            if (isListeningVoice) {
                val pulseTransition = rememberInfiniteTransition(label = "voiceListeningDot")
                val dotAlpha by pulseTransition.animateFloat(
                    initialValue = 0.35f,
                    targetValue = 1.0f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 650),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "voiceDotAlpha"
                )
                Surface(
                    color = MaterialTheme.colorScheme.background.copy(alpha = 0.94f),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .padding(bottom = 8.dp)
                        .widthIn(max = 360.dp)
                        .testTag("voice_listening_bubble")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(SoftCoralSecondary.copy(alpha = dotAlpha))
                        )
                        Spacer(Modifier.width(9.dp))
                        Text(
                            text = voicePartialText.ifBlank { stringResource(R.string.voice_listening_hint) },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            } else if (!voiceReactionWhisper.isNullOrBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.background.copy(alpha = 0.92f),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                        .padding(bottom = 8.dp)
                        .widthIn(max = 360.dp)
                        .testTag("voice_whisper_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(7.dp))
                        Text(
                            text = voiceReactionWhisper,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (mindState is LumiMindUiState.Error) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.94f),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .padding(bottom = 8.dp)
                        .widthIn(max = 420.dp)
                        .testTag("mind_error_banner")
                        .clickable(onClick = onSenseMind)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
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

            val voiceBg by animateColorAsState(
                targetValue = if (isListeningVoice) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.background.copy(alpha = 0.92f),
                label = "voiceBg"
            )
            val voiceFg by animateColorAsState(
                targetValue = if (isListeningVoice) MaterialTheme.colorScheme.onPrimary
                else MaterialTheme.colorScheme.primary,
                label = "voiceFg"
            )
            val pillBg by animateColorAsState(
                targetValue = if (isNapping) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.background.copy(alpha = 0.90f),
                label = "napBg"
            )
            val pillFg by animateColorAsState(
                targetValue = if (isNapping) MaterialTheme.colorScheme.onPrimary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                label = "napFg"
            )
            val isThinking = mindState is LumiMindUiState.Thinking

            Row(
                modifier = Modifier
                    .horizontalScroll(scrollState)
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = voiceBg,
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(
                        1.dp,
                        if (isListeningVoice) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                    ),
                    modifier = Modifier
                        .testTag("voice_talk_button")
                        .semantics { contentDescription = voiceCd }
                        .clip(RoundedCornerShape(50))
                        .minimumInteractiveComponentSize()
                        .clickable(onClick = onToggleVoiceTalk)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (isListeningVoice) Icons.Rounded.GraphicEq else Icons.Rounded.Mic,
                            contentDescription = null,
                            tint = voiceFg,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = stringResource(
                                if (isListeningVoice) R.string.voice_listening_label else R.string.voice_talk_action
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            color = if (isListeningVoice) voiceFg else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                Surface(
                    color = pillBg,
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(
                        1.dp,
                        if (isNapping) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                    ),
                    modifier = Modifier
                        .testTag("nap_lamp_button")
                        .clip(RoundedCornerShape(50))
                        .minimumInteractiveComponentSize()
                        .clickable(onClick = onToggleNap)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (isNapping) Icons.Rounded.WbSunny else Icons.Rounded.Bedtime,
                            contentDescription = null,
                            tint = pillFg,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = stringResource(if (isNapping) R.string.nap_lamp_wake else R.string.nap_lamp_start),
                            style = MaterialTheme.typography.labelLarge,
                            color = pillFg
                        )
                    }
                }

                Surface(
                    color = if (isThinking) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.background.copy(alpha = 0.90f),
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(
                        1.dp,
                        if (isThinking) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                        else MaterialTheme.colorScheme.outline
                    ),
                    modifier = Modifier
                        .testTag("sense_mind_button")
                        .semantics { contentDescription = senseCd }
                        .clip(RoundedCornerShape(50))
                        .minimumInteractiveComponentSize()
                        .clickable(enabled = !isThinking, onClick = onSenseMind)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isThinking) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primary
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Psychology,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = stringResource(if (isThinking) R.string.mind_thinking_label else R.string.mind_sense_action),
                            style = MaterialTheme.typography.labelLarge,
                            color = if (isThinking) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Surface(
                    color = MaterialTheme.colorScheme.background.copy(alpha = 0.90f),
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                        .testTag("desk_mode_button")
                        .semantics { contentDescription = deskCd }
                        .clip(RoundedCornerShape(50))
                        .minimumInteractiveComponentSize()
                        .clickable(onClick = onEnterDeskMode)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = stringResource(R.string.desk_mode_enter),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(Modifier.height(6.dp))

            Text(
                text = stringResource(if (isNapping) R.string.hint_nap_active else R.string.hint_home),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
            )
        }
    }
}

@Composable
fun FeedTreatTray(
    visible: Boolean,
    favoriteTreat: TreatItem?,
    onSelectTreat: (TreatItem) -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + slideInVertically { it / 2 },
        exit = fadeOut() + slideOutVertically { it / 2 },
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = stringResource(R.string.hint_feed),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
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
    Surface(
        modifier = Modifier
            .width(116.dp)
            .testTag("treat_card_${treat.name.lowercase()}")
            .minimumInteractiveComponentSize()
            .clickable(onClick = onClick),
        color = MaterialTheme.colorScheme.background.copy(alpha = 0.94f),
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(
            width = if (isFavorite) 1.5.dp else 1.dp,
            color = if (isFavorite) SoftCoralSecondary.copy(alpha = 0.7f) else MaterialTheme.colorScheme.outline
        )
    ) {
        Box {
            if (isFavorite) {
                Icon(
                    imageVector = Icons.Rounded.Favorite,
                    contentDescription = stringResource(R.string.favorite_treat_label),
                    tint = SoftCoralSecondary,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(7.dp)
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
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(Color.White, treat.primaryColor, treat.accentColor)
                            )
                        )
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(treat.nameRes),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "+${treat.fullnessGain}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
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
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + slideInVertically { it / 2 },
        exit = fadeOut() + slideOutVertically { it / 2 },
        modifier = modifier
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            val hintRes = when (selectedToy) {
                PlayToy.LIGHT_BALL -> R.string.hint_play_ball
                PlayToy.BUBBLES -> R.string.hint_play_bubbles
                PlayToy.FIREFLY_CHASE -> R.string.hint_play_firefly
            }
            Text(
                text = stringResource(hintRes),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(10.dp))
            Surface(
                color = MaterialTheme.colorScheme.background.copy(alpha = 0.92f),
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Row(
                    modifier = Modifier.padding(5.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    PlayToy.entries.forEach { toy ->
                        val isSelected = toy == selectedToy
                        val bg by animateColorAsState(
                            targetValue = if (isSelected) MaterialTheme.colorScheme.primary
                            else Color.Transparent,
                            label = "toyBg"
                        )
                        val contentColor by animateColorAsState(
                            targetValue = if (isSelected) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            label = "toyFg"
                        )
                        val toyIcon = when (toy) {
                            PlayToy.LIGHT_BALL -> Icons.Rounded.WbSunny
                            PlayToy.BUBBLES -> Icons.Rounded.BubbleChart
                            PlayToy.FIREFLY_CHASE -> Icons.Rounded.AutoAwesome
                        }
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(bg)
                                .testTag("toy_button_${toy.name.lowercase()}")
                                .minimumInteractiveComponentSize()
                                .clickable { onSelectToy(toy) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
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
                                color = contentColor
                            )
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
    Surface(
        modifier = modifier
            .navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 14.dp)
            .widthIn(max = 460.dp)
            .fillMaxWidth()
            .testTag("sanctuary_dock"),
        color = MaterialTheme.colorScheme.background.copy(alpha = 0.94f),
        shape = RoundedCornerShape(30.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        tonalElevation = 4.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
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
    val pulseTransition = rememberInfiniteTransition(label = "cravingPulse")
    val glowAlpha by pulseTransition.animateFloat(
        initialValue = 0.14f,
        targetValue = 0.42f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200),
            repeatMode = RepeatMode.Reverse
        ),
        label = "cravingGlowAlpha"
    )
    val showCraving = cravingPulse && !selected
    val pillColor by animateColorAsState(
        targetValue = when {
            selected -> MaterialTheme.colorScheme.primaryContainer
            showCraving -> SoftCoralSecondary.copy(alpha = glowAlpha * 0.45f)
            else -> Color.Transparent
        },
        label = "dockPill"
    )
    val contentColor by animateColorAsState(
        targetValue = when {
            selected -> MaterialTheme.colorScheme.primary
            showCraving -> SoftCoralSecondary
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        },
        label = "dockIcon"
    )

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .background(pillColor)
            .then(
                if (showCraving) {
                    Modifier.border(
                        width = 1.2.dp,
                        color = SoftCoralSecondary.copy(alpha = glowAlpha),
                        shape = RoundedCornerShape(22.dp)
                    )
                } else {
                    Modifier
                }
            )
            .testTag("dock_tab_${mode.name.lowercase()}")
            .minimumInteractiveComponentSize()
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        if (showCraving) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = 14.dp, top = 2.dp)
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(SoftCoralSecondary.copy(alpha = (glowAlpha * 2f).coerceIn(0.4f, 1f)))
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
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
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
            .padding(horizontal = 24.dp, vertical = 28.dp)
    ) {
        Column(
            modifier = Modifier.align(Alignment.TopCenter),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = timeFormatter.format(dateObj),
                style = MaterialTheme.typography.displayLarge.copy(
                    fontSize = 62.sp,
                    fontWeight = FontWeight.Light,
                    letterSpacing = 2.sp
                ),
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.82f)
            )
            Spacer(Modifier.height(2.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = dateFormatter.format(dateObj),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
                )
                if (isCharging) {
                    Surface(
                        color = Color(0xFFFFE599).copy(alpha = 0.45f),
                        shape = RoundedCornerShape(50)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Bolt,
                                contentDescription = null,
                                tint = Color(0xFFC58A00),
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = "$batteryPercent%",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF8C6200)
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
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(auraColor.bodyCore.copy(alpha = 0.5f))
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "$companionName ・ ${stringResource(R.string.desk_mode_exit_hint)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.62f)
            )
        }
    }
}
