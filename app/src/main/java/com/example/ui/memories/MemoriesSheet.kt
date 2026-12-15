package com.example.ui.memories

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Eco
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.LocalFlorist
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AuraColor
import com.example.data.CompanionProfile
import com.example.data.DailyRhythmStats
import com.example.data.GrowthStage
import com.example.data.LightCharm
import com.example.data.LumiGesture
import com.example.data.MemoryCategory
import com.example.data.MemoryEntry
import com.example.data.UiState
import com.example.data.WeatherAmbiencePreference
import com.example.ui.theme.FrostedGlassSurface
import com.example.ui.theme.LocalSanctuaryAtmosphere
import com.example.ui.theme.SmoothGlassProgressBar
import com.example.ui.theme.SoftCoralSecondary
import com.example.ui.theme.lumiPressScale
import com.google.firebase.Timestamp
import java.text.SimpleDateFormat
import java.util.Locale

private enum class MemoriesTab(@StringRes val labelRes: Int) {
    GROWTH_STYLE(R.string.tab_growth_style),
    MEMORIES(R.string.tab_memories),
    SETTINGS(R.string.tab_settings)
}

@Composable
fun MemoriesPanel(
    profile: CompanionProfile,
    memoriesState: UiState<List<MemoryEntry>>,
    userEmail: String?,
    onUpdateProfile: (String, AuraColor) -> Unit,
    onAddNote: (String) -> Unit,
    onDeleteMemory: (String) -> Unit,
    onSignOut: () -> Unit,
    onClose: (() -> Unit)?,
    modifier: Modifier = Modifier,
    lastQuietImpression: String? = null,
    soundEnabled: Boolean = true,
    hapticsEnabled: Boolean = true,
    onToggleSound: () -> Unit = {},
    onToggleHaptics: () -> Unit = {},
    onSelectCharm: (LightCharm) -> Unit = {},
    onOpenLiveWallpaperSetup: () -> Unit = {},
    onPreviewGesture: (LumiGesture) -> Unit = {},
    weatherPreference: WeatherAmbiencePreference = WeatherAmbiencePreference.AUTO,
    onSelectWeather: (WeatherAmbiencePreference) -> Unit = {},
    dailyRhythmStats: DailyRhythmStats = DailyRhythmStats()
) {
    val atmo = LocalSanctuaryAtmosphere.current
    var selectedTab by rememberSaveable { mutableStateOf(MemoriesTab.GROWTH_STYLE) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var noteInput by remember { mutableStateOf("") }
    val dateFormatter = remember { SimpleDateFormat("M/d HH:mm", Locale.JAPAN) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(atmo.sheetBackdrop)
            .statusBarsPadding()
    ) {
        // Header Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 16.dp, top = 12.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = stringResource(R.string.memories_title),
                style = MaterialTheme.typography.titleLarge,
                color = atmo.textPrimary
            )
            if (onClose != null) {
                FrostedGlassSurface(
                    shape = CircleShape,
                    onClick = onClose,
                    pressedScale = 0.90f,
                    modifier = Modifier
                        .size(44.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("close_memories_button")
                ) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.cd_close_panel),
                            tint = atmo.textSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }

        // 3-Tab Spring Segmented Switcher
        MemoriesSegmentedTabs(
            selectedTab = selectedTab,
            onSelectTab = { selectedTab = it },
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp)
        )

        Spacer(Modifier.height(4.dp))

        // Tab Content with Smooth Directional Slide + Fade
        AnimatedContent(
            targetState = selectedTab,
            transitionSpec = {
                val forward = targetState.ordinal >= initialState.ordinal
                val enterSlide = slideInHorizontally(
                    animationSpec = tween(260),
                    initialOffsetX = { if (forward) it / 6 else -it / 6 }
                ) + fadeIn(tween(240))
                val exitSlide = slideOutHorizontally(
                    animationSpec = tween(220),
                    targetOffsetX = { if (forward) -it / 6 else it / 6 }
                ) + fadeOut(tween(180))
                enterSlide togetherWith exitSlide
            },
            label = "memoriesTabTransition",
            modifier = Modifier.weight(1f)
        ) { tab ->
            when (tab) {
                MemoriesTab.GROWTH_STYLE -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 112.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        item {
                            GrowthChronicleCard(
                                profile = profile,
                                onPreviewGesture = onPreviewGesture
                            )
                        }
                        item {
                            CompanionProfileCard(
                                profile = profile,
                                onOpenRename = { showRenameDialog = true },
                                onSelectAura = { aura -> onUpdateProfile(profile.name, aura) },
                                onSelectCharm = onSelectCharm
                            )
                        }
                    }
                }

                MemoriesTab.MEMORIES -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 112.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        if (!lastQuietImpression.isNullOrBlank()) {
                            item {
                                QuietImpressionCard(impression = lastQuietImpression)
                            }
                        }

                        item {
                            MemoryNoteComposerCard(
                                noteInput = noteInput,
                                onNoteChange = { if (it.length <= 140) noteInput = it },
                                onSubmit = {
                                    val trimmed = noteInput.trim()
                                    if (trimmed.isNotEmpty()) {
                                        onAddNote(trimmed)
                                        noteInput = ""
                                    }
                                }
                            )
                        }

                        when (memoriesState) {
                            is UiState.Loading -> {
                                item {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 28.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        CircularProgressIndicator(
                                            color = atmo.accent,
                                            modifier = Modifier.size(28.dp)
                                        )
                                    }
                                }
                            }

                            is UiState.Error -> {
                                item {
                                    FrostedGlassSurface(
                                        tintOverride = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f),
                                        shape = RoundedCornerShape(20.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = memoriesState.message,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onErrorContainer,
                                            modifier = Modifier.padding(16.dp)
                                        )
                                    }
                                }
                            }

                            is UiState.Success -> {
                                val sorted = memoriesState.data.sortedByDescending {
                                    it.createdAt ?: Timestamp(0, 0)
                                }
                                if (sorted.isEmpty()) {
                                    item {
                                        FrostedGlassSurface(
                                            shape = RoundedCornerShape(22.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 26.dp, horizontal = 20.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.AutoAwesome,
                                                    contentDescription = null,
                                                    tint = atmo.accent.copy(alpha = 0.7f),
                                                    modifier = Modifier.size(26.dp)
                                                )
                                                Spacer(Modifier.height(8.dp))
                                                Text(
                                                    text = stringResource(R.string.memory_empty_state),
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = atmo.textSecondary
                                                )
                                            }
                                        }
                                    }
                                } else {
                                    items(sorted, key = { it.id.ifBlank { it.message + it.hashCode() } }) { entry ->
                                        MemoryEntryRow(
                                            entry = entry,
                                            dateFormatter = dateFormatter,
                                            onDelete = {
                                                if (entry.id.isNotBlank()) onDeleteMemory(entry.id)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                MemoriesTab.SETTINGS -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 112.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        item {
                            SeasonalWeatherSettingsCard(
                                weatherPreference = weatherPreference,
                                onSelectWeather = onSelectWeather
                            )
                        }
                        item {
                            DailyRhythmStatsCard(stats = dailyRhythmStats)
                        }
                        item {
                            AmbientPresenceCard(
                                soundEnabled = soundEnabled,
                                hapticsEnabled = hapticsEnabled,
                                onToggleSound = onToggleSound,
                                onToggleHaptics = onToggleHaptics,
                                onOpenLiveWallpaperSetup = onOpenLiveWallpaperSetup
                            )
                        }
                        item {
                            CloudAccountCard(
                                userEmail = userEmail,
                                onSignOut = onSignOut
                            )
                        }
                    }
                }
            }
        }
    }

    if (showRenameDialog) {
        RenameCompanionDialog(
            currentName = profile.name,
            onDismiss = { showRenameDialog = false },
            onConfirm = { newName ->
                showRenameDialog = false
                onUpdateProfile(newName, profile.resolvedAura())
            }
        )
    }
}

@Composable
private fun MemoriesSegmentedTabs(
    selectedTab: MemoriesTab,
    onSelectTab: (MemoriesTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val atmo = LocalSanctuaryAtmosphere.current
    val tabs = MemoriesTab.entries
    val selectedIndex = tabs.indexOf(selectedTab).coerceAtLeast(0)

    FrostedGlassSurface(
        shape = RoundedCornerShape(22.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp)
        ) {
            val slotWidth = maxWidth / tabs.size
            val slideOffset by animateDpAsState(
                targetValue = slotWidth * selectedIndex,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioLowBouncy,
                    stiffness = Spring.StiffnessMedium
                ),
                label = "memoriesTabSlide"
            )

            Box(
                modifier = Modifier
                    .offset(x = slideOffset)
                    .width(slotWidth)
                    .height(40.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(atmo.accentContainer)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                tabs.forEach { tab ->
                    val isSelected = tab == selectedTab
                    val textColor by animateColorAsState(
                        targetValue = if (isSelected) atmo.accent else atmo.textSecondary,
                        animationSpec = tween(220),
                        label = "memoriesTabText"
                    )
                    val interaction = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .lumiPressScale(interaction, pressedScale = 0.95f)
                            .clip(RoundedCornerShape(18.dp))
                            .testTag("memories_tab_${tab.name.lowercase()}")
                            .clickable(
                                interactionSource = interaction,
                                indication = null,
                                onClick = { onSelectTab(tab) }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(tab.labelRes),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = textColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuietImpressionCard(impression: String) {
    val atmo = LocalSanctuaryAtmosphere.current
    FrostedGlassSurface(
        shape = RoundedCornerShape(22.dp),
        borderAccent = atmo.accent,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(atmo.accentContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = atmo.accent,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.mind_impression_title),
                    style = MaterialTheme.typography.labelSmall,
                    color = atmo.accent
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = impression,
                    style = MaterialTheme.typography.bodyMedium,
                    color = atmo.textPrimary
                )
            }
        }
    }
}

@Composable
private fun MemoryNoteComposerCard(
    noteInput: String,
    onNoteChange: (String) -> Unit,
    onSubmit: () -> Unit
) {
    val atmo = LocalSanctuaryAtmosphere.current
    val submitInteraction = remember { MutableInteractionSource() }
    val canSubmit = noteInput.trim().isNotEmpty()

    FrostedGlassSurface(
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.memory_log_title),
                style = MaterialTheme.typography.titleMedium,
                color = atmo.textPrimary
            )
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = noteInput,
                    onValueChange = onNoteChange,
                    placeholder = {
                        Text(
                            text = stringResource(R.string.memory_add_note_placeholder),
                            style = MaterialTheme.typography.bodyMedium,
                            color = atmo.textMuted
                        )
                    },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = atmo.textPrimary,
                        unfocusedTextColor = atmo.textPrimary,
                        focusedBorderColor = atmo.accent,
                        unfocusedBorderColor = atmo.divider,
                        cursorColor = atmo.accent,
                        focusedContainerColor = atmo.glassSubtleFill.copy(alpha = 0.55f),
                        unfocusedContainerColor = atmo.glassSubtleFill.copy(alpha = 0.42f)
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("memory_note_input"),
                    shape = RoundedCornerShape(16.dp)
                )
                IconButton(
                    onClick = onSubmit,
                    enabled = canSubmit,
                    interactionSource = submitInteraction,
                    modifier = Modifier
                        .size(48.dp)
                        .lumiPressScale(submitInteraction, pressedScale = 0.90f)
                        .clip(CircleShape)
                        .background(if (canSubmit) atmo.accent else atmo.glassSubtleFill)
                        .testTag("memory_note_submit")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = stringResource(R.string.memory_add_note_button),
                        tint = if (canSubmit) atmo.onAccent else atmo.textMuted,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun GrowthChronicleCard(
    profile: CompanionProfile,
    onPreviewGesture: (LumiGesture) -> Unit
) {
    val atmo = LocalSanctuaryAtmosphere.current
    val activeAura = profile.resolvedAura()
    val stage = profile.growthStage()
    val archetype = profile.personalityArchetype()
    val levelsLeft = profile.levelsUntilNextStage()
    val animatedStageProgress by animateFloatAsState(
        targetValue = profile.stageProgressFraction(),
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessLow),
        label = "stageRingProgress"
    )

    FrostedGlassSurface(
        shape = RoundedCornerShape(28.dp),
        borderAccent = activeAura.haloGlow,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("growth_chronicle_card")
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier.size(54.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            progress = { animatedStageProgress },
                            modifier = Modifier.fillMaxSize(),
                            color = atmo.accent,
                            trackColor = atmo.glassSubtleFill,
                            strokeWidth = 4.5.dp,
                            strokeCap = StrokeCap.Round
                        )
                        Text(
                            text = "S${stage.stageNumber}",
                            style = MaterialTheme.typography.labelMedium,
                            color = atmo.accent
                        )
                    }

                    Spacer(Modifier.width(12.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.growth_chronicle_title),
                            style = MaterialTheme.typography.labelSmall,
                            color = atmo.textSecondary
                        )
                        Spacer(Modifier.height(2.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = stringResource(stage.labelRes),
                                style = MaterialTheme.typography.titleLarge,
                                color = atmo.textPrimary
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.growth_stage_badge, stage.stageNumber),
                                style = MaterialTheme.typography.labelMedium,
                                color = atmo.accent
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(atmo.accentContainer)
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = stringResource(archetype.motifDescRes),
                        style = MaterialTheme.typography.labelSmall,
                        color = atmo.accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            Text(
                text = stringResource(stage.descRes),
                style = MaterialTheme.typography.bodyMedium,
                color = atmo.textSecondary
            )

            Spacer(Modifier.height(12.dp))

            // 4-stage visual progress track
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GrowthStage.entries.forEach { s ->
                    val reached = stage.stageNumber >= s.stageNumber
                    val isCurrent = stage == s
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(6.dp)
                            .clip(RoundedCornerShape(50))
                            .background(
                                when {
                                    isCurrent -> atmo.accent
                                    reached -> atmo.accent.copy(alpha = 0.52f)
                                    else -> atmo.glassSubtleFill
                                }
                            )
                    )
                }
            }

            Spacer(Modifier.height(7.dp))

            Text(
                text = if (levelsLeft != null) {
                    stringResource(R.string.growth_next_milestone, levelsLeft)
                } else {
                    stringResource(R.string.growth_max_stage)
                },
                style = MaterialTheme.typography.labelSmall,
                color = atmo.accent
            )

            Spacer(Modifier.height(16.dp))

            Text(
                text = stringResource(R.string.growth_gestures_title),
                style = MaterialTheme.typography.labelLarge,
                color = atmo.textSecondary
            )

            Spacer(Modifier.height(8.dp))

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(LumiGesture.entries) { gesture ->
                    val unlocked = profile.isGestureUnlocked(gesture)
                    FrostedGlassSurface(
                        shape = RoundedCornerShape(16.dp),
                        tintOverride = if (unlocked) atmo.accentContainer else atmo.glassSubtleFill.copy(alpha = 0.55f),
                        borderAccent = if (unlocked) atmo.accent else null,
                        onClick = { onPreviewGesture(gesture) },
                        pressedScale = 0.93f,
                        modifier = Modifier
                            .testTag("gesture_chip_${gesture.name.lowercase()}")
                            .minimumInteractiveComponentSize()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (unlocked) Icons.Rounded.AutoAwesome else Icons.Rounded.Lock,
                                contentDescription = null,
                                tint = if (unlocked) atmo.accent else atmo.textMuted,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = stringResource(gesture.labelRes),
                                style = MaterialTheme.typography.labelMedium,
                                color = if (unlocked) atmo.textPrimary else atmo.textMuted
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompanionProfileCard(
    profile: CompanionProfile,
    onOpenRename: () -> Unit,
    onSelectAura: (AuraColor) -> Unit,
    onSelectCharm: (LightCharm) -> Unit
) {
    val atmo = LocalSanctuaryAtmosphere.current
    val activeAura = profile.resolvedAura()
    val activeCharm = profile.resolvedCharm()
    val archetype = profile.personalityArchetype()
    val favoriteTreat = profile.resolvedFavoriteTreat()
    val usualVisitPhase = profile.resolvedUsualVisitPhase()

    FrostedGlassSurface(
        shape = RoundedCornerShape(28.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = profile.name,
                            style = MaterialTheme.typography.headlineMedium,
                            color = atmo.textPrimary
                        )
                        Spacer(Modifier.width(4.dp))
                        IconButton(
                            onClick = onOpenRename,
                            modifier = Modifier.testTag("rename_companion_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = stringResource(R.string.cd_edit_name),
                                tint = atmo.accent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Text(
                        text = "${stringResource(R.string.stat_days_together, profile.daysTogether())} ・ ${
                            stringResource(R.string.stat_bond_level, profile.bondLevel.toInt())
                        }",
                        style = MaterialTheme.typography.bodyMedium,
                        color = atmo.textSecondary
                    )
                }

                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(Color.White, activeAura.bodyCore, activeAura.haloGlow)
                            )
                        )
                )
            }

            Spacer(Modifier.height(10.dp))

            SmoothGlassProgressBar(
                progress = profile.levelProgressFraction(),
                color = atmo.accent,
                height = 7.dp
            )

            Spacer(Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.personality_section_title),
                    style = MaterialTheme.typography.labelLarge,
                    color = atmo.textSecondary
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(atmo.accentContainer)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = stringResource(archetype.labelRes),
                        style = MaterialTheme.typography.labelMedium,
                        color = atmo.accent
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                PersonalityTraitMeter(
                    label = stringResource(R.string.trait_affection),
                    value = profile.affectionTrait.toInt(),
                    color = SoftCoralSecondary,
                    modifier = Modifier.weight(1f)
                )
                PersonalityTraitMeter(
                    label = stringResource(R.string.trait_curiosity),
                    value = profile.curiosityTrait.toInt(),
                    color = atmo.accent,
                    modifier = Modifier.weight(1f)
                )
                PersonalityTraitMeter(
                    label = stringResource(R.string.trait_calm),
                    value = profile.calmTrait.toInt(),
                    color = activeAura.haloGlow,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.favorite_treat_label),
                    style = MaterialTheme.typography.labelSmall,
                    color = atmo.textSecondary
                )
                Text(
                    text = favoriteTreat?.let { stringResource(it.nameRes) }
                        ?: stringResource(R.string.favorite_treat_none),
                    style = MaterialTheme.typography.labelMedium,
                    color = atmo.textPrimary
                )
            }

            Spacer(Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.habit_visit_label),
                    style = MaterialTheme.typography.labelSmall,
                    color = atmo.textSecondary
                )
                Text(
                    text = usualVisitPhase?.let { stringResource(it.labelRes) }
                        ?: stringResource(R.string.habit_visit_learning),
                    style = MaterialTheme.typography.labelMedium,
                    color = atmo.textPrimary
                )
            }

            Spacer(Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CareStatBadge(
                    label = stringResource(R.string.profile_stats_pet),
                    count = profile.petCount,
                    modifier = Modifier.weight(1f)
                )
                CareStatBadge(
                    label = stringResource(R.string.profile_stats_feed),
                    count = profile.feedCount,
                    modifier = Modifier.weight(1f)
                )
                CareStatBadge(
                    label = stringResource(R.string.profile_stats_play),
                    count = profile.playCount,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(Modifier.height(18.dp))

            Text(
                text = stringResource(R.string.profile_aura_title),
                style = MaterialTheme.typography.labelLarge,
                color = atmo.textSecondary
            )
            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                AuraColor.entries.forEach { aura ->
                    val selected = aura == activeAura
                    val auraInteraction = remember { MutableInteractionSource() }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .lumiPressScale(auraInteraction, pressedScale = 0.88f)
                            .clip(CircleShape)
                            .testTag("aura_option_${aura.name.lowercase()}")
                            .minimumInteractiveComponentSize()
                            .clickable(
                                interactionSource = auraInteraction,
                                indication = null,
                                onClick = { onSelectAura(aura) }
                            )
                            .padding(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.radialGradient(
                                        colors = listOf(Color.White.copy(alpha = 0.7f), aura.bodyCore, aura.haloGlow)
                                    )
                                )
                                .then(
                                    if (selected) Modifier.border(2.5.dp, atmo.textPrimary, CircleShape)
                                    else Modifier.border(1.dp, atmo.borderTop, CircleShape)
                                )
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            Text(
                text = stringResource(R.string.charm_section_title),
                style = MaterialTheme.typography.labelLarge,
                color = atmo.textSecondary
            )
            Spacer(Modifier.height(8.dp))

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(LightCharm.entries) { charm ->
                    val unlocked = profile.isCharmUnlocked(charm)
                    val selected = charm == activeCharm
                    val charmIcon = when (charm) {
                        LightCharm.NONE -> Icons.Rounded.RadioButtonUnchecked
                        LightCharm.DEW_DROP -> Icons.Rounded.WaterDrop
                        LightCharm.STAR_CROWN -> Icons.Rounded.Star
                        LightCharm.CRESCENT_HALO -> Icons.Rounded.NightsStay
                        LightCharm.FIREFLY_RING -> Icons.Rounded.AutoAwesome
                    }
                    FrostedGlassSurface(
                        shape = RoundedCornerShape(16.dp),
                        tintOverride = when {
                            selected -> atmo.accentContainer
                            unlocked -> atmo.glassSubtleFill
                            else -> atmo.glassSubtleFill.copy(alpha = 0.45f)
                        },
                        borderAccent = if (selected) atmo.accent else null,
                        borderWidth = if (selected) 1.5.dp else 1.dp,
                        onClick = { onSelectCharm(charm) },
                        pressedScale = 0.93f,
                        modifier = Modifier
                            .testTag("charm_option_${charm.name.lowercase()}")
                            .minimumInteractiveComponentSize()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (unlocked) charmIcon else Icons.Rounded.Lock,
                                contentDescription = null,
                                tint = when {
                                    selected -> atmo.accent
                                    unlocked -> atmo.textSecondary
                                    else -> atmo.textMuted
                                },
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = stringResource(charm.labelRes),
                                style = MaterialTheme.typography.labelMedium,
                                color = when {
                                    selected -> atmo.accent
                                    unlocked -> atmo.textPrimary
                                    else -> atmo.textMuted
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SeasonalWeatherSettingsCard(
    weatherPreference: WeatherAmbiencePreference,
    onSelectWeather: (WeatherAmbiencePreference) -> Unit
) {
    val atmo = LocalSanctuaryAtmosphere.current
    FrostedGlassSurface(
        shape = RoundedCornerShape(26.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settings_weather_card")
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Text(
                text = stringResource(R.string.weather_section_title),
                style = MaterialTheme.typography.titleMedium,
                color = atmo.textPrimary
            )
            Spacer(Modifier.height(10.dp))
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(WeatherAmbiencePreference.entries) { pref ->
                    val selected = pref == weatherPreference
                    val icon = when (pref) {
                        WeatherAmbiencePreference.AUTO -> Icons.Rounded.AutoAwesome
                        WeatherAmbiencePreference.CLEAR -> Icons.Rounded.WbSunny
                        WeatherAmbiencePreference.GENTLE_RAIN -> Icons.Rounded.WaterDrop
                        WeatherAmbiencePreference.SAKURA -> Icons.Rounded.LocalFlorist
                        WeatherAmbiencePreference.FIREFLY_BREEZE -> Icons.Rounded.AutoAwesome
                        WeatherAmbiencePreference.AUTUMN_LEAVES -> Icons.Rounded.Eco
                        WeatherAmbiencePreference.WINTER_SNOW -> Icons.Rounded.AcUnit
                    }
                    FrostedGlassSurface(
                        shape = RoundedCornerShape(16.dp),
                        tintOverride = if (selected) atmo.accentContainer else atmo.glassSubtleFill,
                        borderAccent = if (selected) atmo.accent else null,
                        borderWidth = if (selected) 1.5.dp else 1.dp,
                        onClick = { onSelectWeather(pref) },
                        pressedScale = 0.93f,
                        modifier = Modifier
                            .testTag("settings_weather_${pref.name.lowercase()}")
                            .minimumInteractiveComponentSize()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = if (selected) atmo.accent else atmo.textSecondary,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = stringResource(pref.labelRes),
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) atmo.accent else atmo.textPrimary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DailyRhythmStatsCard(stats: DailyRhythmStats) {
    val atmo = LocalSanctuaryAtmosphere.current
    FrostedGlassSurface(
        shape = RoundedCornerShape(26.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settings_rhythm_stats_card")
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Text(
                text = stringResource(R.string.rhythm_stats_section_title),
                style = MaterialTheme.typography.titleMedium,
                color = atmo.textPrimary
            )
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(18.dp))
                        .background(atmo.glassSubtleFill)
                        .padding(horizontal = 12.dp, vertical = 12.dp)
                ) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Timer,
                                contentDescription = null,
                                tint = atmo.accent,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = stringResource(R.string.rhythm_stats_focus_label),
                                style = MaterialTheme.typography.labelSmall,
                                color = atmo.textSecondary
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = stringResource(
                                R.string.rhythm_stats_focus_value,
                                stats.todayFocusMinutes,
                                stats.todayFocusSessions
                            ),
                            style = MaterialTheme.typography.titleSmall,
                            color = atmo.textPrimary
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(18.dp))
                        .background(atmo.glassSubtleFill)
                        .padding(horizontal = 12.dp, vertical = 12.dp)
                ) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Air,
                                contentDescription = null,
                                tint = atmo.accent,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = stringResource(R.string.rhythm_stats_breathe_label),
                                style = MaterialTheme.typography.labelSmall,
                                color = atmo.textSecondary
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = stringResource(
                                R.string.rhythm_stats_breathe_value,
                                stats.todayBreathingSessions
                            ),
                            style = MaterialTheme.typography.titleSmall,
                            color = atmo.textPrimary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AmbientPresenceCard(
    soundEnabled: Boolean,
    hapticsEnabled: Boolean,
    onToggleSound: () -> Unit,
    onToggleHaptics: () -> Unit,
    onOpenLiveWallpaperSetup: () -> Unit
) {
    val atmo = LocalSanctuaryAtmosphere.current
    val wallpaperInteraction = remember { MutableInteractionSource() }

    FrostedGlassSurface(
        shape = RoundedCornerShape(26.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Text(
                text = stringResource(R.string.ambient_section_title),
                style = MaterialTheme.typography.titleMedium,
                color = atmo.textPrimary
            )
            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                        contentDescription = null,
                        tint = atmo.accent,
                        modifier = Modifier.size(19.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.pref_sound_label),
                        style = MaterialTheme.typography.bodyMedium,
                        color = atmo.textPrimary
                    )
                }
                Switch(
                    checked = soundEnabled,
                    onCheckedChange = { onToggleSound() },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = atmo.onAccent,
                        checkedTrackColor = atmo.accent,
                        uncheckedTrackColor = atmo.glassSubtleFill
                    ),
                    modifier = Modifier.testTag("pref_sound_switch")
                )
            }

            Spacer(Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Vibration,
                        contentDescription = null,
                        tint = atmo.accent,
                        modifier = Modifier.size(19.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.pref_haptics_label),
                        style = MaterialTheme.typography.bodyMedium,
                        color = atmo.textPrimary
                    )
                }
                Switch(
                    checked = hapticsEnabled,
                    onCheckedChange = { onToggleHaptics() },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = atmo.onAccent,
                        checkedTrackColor = atmo.accent,
                        uncheckedTrackColor = atmo.glassSubtleFill
                    ),
                    modifier = Modifier.testTag("pref_haptics_switch")
                )
            }

            Spacer(Modifier.height(14.dp))

            FilledTonalButton(
                onClick = onOpenLiveWallpaperSetup,
                interactionSource = wallpaperInteraction,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = atmo.accentContainer,
                    contentColor = atmo.accent
                ),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .lumiPressScale(wallpaperInteraction, pressedScale = 0.96f)
                    .testTag("live_wallpaper_setup_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Wallpaper,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.wallpaper_setup_button))
            }

            Spacer(Modifier.height(10.dp))

            Text(
                text = stringResource(R.string.wallpaper_setup_hint),
                style = MaterialTheme.typography.labelSmall,
                color = atmo.textSecondary
            )
        }
    }
}

@Composable
private fun CloudAccountCard(
    userEmail: String?,
    onSignOut: () -> Unit
) {
    val atmo = LocalSanctuaryAtmosphere.current
    val signOutInteraction = remember { MutableInteractionSource() }

    FrostedGlassSurface(
        shape = RoundedCornerShape(26.dp),
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Rounded.CloudDone,
                    contentDescription = null,
                    tint = atmo.accent,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        text = stringResource(R.string.account_sync_title),
                        style = MaterialTheme.typography.labelLarge,
                        color = atmo.textPrimary
                    )
                    if (!userEmail.isNullOrBlank()) {
                        Text(
                            text = userEmail,
                            style = MaterialTheme.typography.bodyMedium,
                            color = atmo.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            Spacer(Modifier.width(10.dp))
            FilledTonalButton(
                onClick = onSignOut,
                interactionSource = signOutInteraction,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = atmo.glassSubtleFill,
                    contentColor = atmo.textPrimary
                ),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .lumiPressScale(signOutInteraction, pressedScale = 0.94f)
                    .testTag("sign_out_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Logout,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.account_sign_out))
            }
        }
    }
}

@Composable
private fun PersonalityTraitMeter(
    label: String,
    value: Int,
    color: Color,
    modifier: Modifier = Modifier
) {
    val atmo = LocalSanctuaryAtmosphere.current
    Column(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = atmo.textSecondary
            )
            Text(
                text = value.toString(),
                style = MaterialTheme.typography.labelSmall,
                color = atmo.textPrimary
            )
        }
        Spacer(Modifier.height(5.dp))
        SmoothGlassProgressBar(
            progress = value / 100f,
            color = color,
            height = 5.dp
        )
    }
}

@Composable
private fun CareStatBadge(
    label: String,
    count: Long,
    modifier: Modifier = Modifier
) {
    val atmo = LocalSanctuaryAtmosphere.current
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(atmo.glassSubtleFill)
            .padding(vertical = 10.dp, horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.titleMedium,
                color = atmo.textPrimary
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = atmo.textSecondary,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun MemoryEntryRow(
    entry: MemoryEntry,
    dateFormatter: SimpleDateFormat,
    onDelete: () -> Unit
) {
    val atmo = LocalSanctuaryAtmosphere.current
    val category = entry.resolvedCategory()
    val icon: ImageVector = when (category) {
        MemoryCategory.MILESTONE -> Icons.Rounded.AutoAwesome
        MemoryCategory.FEED -> Icons.Rounded.Restaurant
        MemoryCategory.PLAY -> Icons.Rounded.SportsEsports
        MemoryCategory.PET -> Icons.Rounded.Favorite
        MemoryCategory.NOTE -> Icons.Rounded.EditNote
    }
    val tint = when (category) {
        MemoryCategory.MILESTONE -> atmo.accent
        MemoryCategory.FEED -> Color(0xFF9E8CFF)
        MemoryCategory.PLAY -> atmo.accent
        MemoryCategory.PET -> SoftCoralSecondary
        MemoryCategory.NOTE -> atmo.textSecondary
    }
    val formattedDate = (entry.createdAt ?: Timestamp.now()).toDate().let { dateFormatter.format(it) }

    FrostedGlassSurface(
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(tint.copy(alpha = if (atmo.isDark) 0.24f else 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.message,
                    style = MaterialTheme.typography.bodyLarge,
                    color = atmo.textPrimary
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = formattedDate,
                    style = MaterialTheme.typography.labelSmall,
                    color = atmo.textMuted
                )
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier.testTag("delete_memory_${entry.id}")
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = stringResource(R.string.memory_delete_cd),
                    tint = atmo.textMuted,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun RenameCompanionDialog(
    currentName: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    val atmo = LocalSanctuaryAtmosphere.current
    var nameInput by remember(currentName) { mutableStateOf(currentName) }
    val valid = nameInput.trim().length in 1..20

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = atmo.glassFillElevated,
        titleContentColor = atmo.textPrimary,
        textContentColor = atmo.textSecondary,
        title = { Text(stringResource(R.string.rename_dialog_title)) },
        text = {
            Column {
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { if (it.length <= 20) nameInput = it },
                    singleLine = true,
                    placeholder = {
                        Text(
                            text = stringResource(R.string.rename_dialog_hint),
                            color = atmo.textMuted
                        )
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = atmo.textPrimary,
                        unfocusedTextColor = atmo.textPrimary,
                        focusedBorderColor = atmo.accent,
                        unfocusedBorderColor = atmo.divider,
                        cursorColor = atmo.accent
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("rename_dialog_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { if (valid) onConfirm(nameInput.trim()) },
                enabled = valid,
                colors = ButtonDefaults.buttonColors(
                    containerColor = atmo.accent,
                    contentColor = atmo.onAccent
                ),
                modifier = Modifier.testTag("rename_dialog_save")
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = stringResource(R.string.action_cancel),
                    color = atmo.textSecondary
                )
            }
        }
    )
}
