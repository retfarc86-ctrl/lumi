package com.example.ui.sanctuary

import android.Manifest
import android.app.Activity
import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.ambient.LumiLiveWallpaperService
import com.example.data.CompanionMood
import com.example.data.CompanionRepository
import com.example.data.LumiMindUiState
import com.example.data.MindIntent
import com.example.data.SanctuaryMode
import com.example.data.UiState
import com.example.data.signOutUser
import com.example.sensory.HapticCue
import com.example.sensory.SensoryFeedbackEngine
import com.example.sensory.SoundCue
import com.example.sensory.VoiceListenerController
import com.example.sensory.rememberDeviceEnvironmentState
import com.example.ui.creature.LivingCreatureCanvas
import com.example.ui.memories.MemoriesPanel
import com.example.viewmodel.SanctuaryViewModel
import com.google.firebase.firestore.FirebaseFirestore
import java.util.Calendar
import kotlinx.coroutines.launch

@Composable
fun SanctuaryScreen(
    currentUserId: String,
    userEmail: String?,
    onSignedOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val snackbarHostState = remember { SnackbarHostState() }

    val viewModel: SanctuaryViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                SanctuaryViewModel(
                    appContext = app,
                    repository = CompanionRepository(db),
                    currentUserId = currentUserId
                )
            }
        }
    )

    val companionState by viewModel.companionState.collectAsStateWithLifecycle()
    val memoriesState by viewModel.memoriesState.collectAsStateWithLifecycle()
    val activeMode by viewModel.activeMode.collectAsStateWithLifecycle()
    val selectedToy by viewModel.selectedToy.collectAsStateWithLifecycle()
    val timePreference by viewModel.timePreference.collectAsStateWithLifecycle()
    val napModeActive by viewModel.napModeActive.collectAsStateWithLifecycle()
    val isDeskMode by viewModel.isDeskMode.collectAsStateWithLifecycle()
    val reunionEventId by viewModel.reunionEventId.collectAsStateWithLifecycle()
    val reunionIsLong by viewModel.reunionIsLong.collectAsStateWithLifecycle()
    val soundEnabled by viewModel.soundEnabled.collectAsStateWithLifecycle()
    val hapticsEnabled by viewModel.hapticsEnabled.collectAsStateWithLifecycle()
    val pendingTreat by viewModel.pendingTreat.collectAsStateWithLifecycle()
    val mindState by viewModel.mindState.collectAsStateWithLifecycle()
    val lastQuietImpression by viewModel.lastQuietImpression.collectAsStateWithLifecycle()
    val voiceReactionBanner by viewModel.voiceReactionBanner.collectAsStateWithLifecycle()

    val deviceState by rememberDeviceEnvironmentState()
    val sensoryEngine = remember(context) { SensoryFeedbackEngine(context.applicationContext) }
    val voiceController = remember(context, viewModel, sensoryEngine) {
        VoiceListenerController(
            context = context,
            onResult = { spokenText ->
                sensoryEngine.playHaptic(HapticCue.PURR_TICK)
                sensoryEngine.playSound(SoundCue.HAPPY_CHIME)
                viewModel.onSpokenToLumi(spokenText)
            },
            onError = { errorMsg ->
                viewModel.notifyVoiceMessage(errorMsg)
            }
        )
    }
    val voiceListenState by voiceController.state.collectAsStateWithLifecycle()

    DisposableEffect(sensoryEngine) {
        onDispose { sensoryEngine.release() }
    }

    DisposableEffect(voiceController) {
        onDispose { voiceController.release() }
    }

    LaunchedEffect(isDeskMode, activeMode) {
        if (isDeskMode || activeMode != SanctuaryMode.HOME) {
            voiceController.stopListening()
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            sensoryEngine.playHaptic(HapticCue.PURR_TICK)
            sensoryEngine.playSound(SoundCue.CURIOUS_NOTE)
            voiceController.startListening()
        } else {
            viewModel.notifyVoiceMessage(context.getString(R.string.voice_permission_denied))
        }
    }

    val onToggleVoiceTalk: () -> Unit = {
        if (voiceListenState.isListening) {
            voiceController.stopListening()
        } else {
            val hasPermission = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (hasPermission) {
                sensoryEngine.playHaptic(HapticCue.PURR_TICK)
                sensoryEngine.playSound(SoundCue.CURIOUS_NOTE)
                voiceController.startListening()
            } else {
                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    LaunchedEffect(soundEnabled, hapticsEnabled) {
        sensoryEngine.soundEnabled = soundEnabled
        sensoryEngine.hapticsEnabled = hapticsEnabled
    }

    LaunchedEffect(deviceState.isCharging, deviceState.batteryPercent) {
        viewModel.updateDevicePower(
            isCharging = deviceState.isCharging,
            batteryPercent = deviceState.batteryPercent
        )
    }

    DisposableEffect(context, isDeskMode) {
        val window = (context as? Activity)?.window
        if (isDeskMode) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    val resolvedPhase = remember(timePreference) {
        timePreference.resolvePhase(Calendar.getInstance().get(Calendar.HOUR_OF_DAY))
    }

    val cravedMode = remember(mindState) {
        when ((mindState as? LumiMindUiState.Active)?.thought?.intent) {
            MindIntent.CRAVE_TREAT -> SanctuaryMode.FEED
            MindIntent.INVITE_PLAY -> SanctuaryMode.PLAY
            else -> null
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.snackbarMessages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    BackHandler(enabled = isDeskMode) {
        viewModel.setDeskMode(false)
    }

    BackHandler(enabled = !isDeskMode && activeMode != SanctuaryMode.HOME) {
        viewModel.selectMode(SanctuaryMode.HOME)
    }

    val openLiveWallpaperSetup: () -> Unit = {
        val launched = launchLumiLiveWallpaperPicker(context)
        if (!launched) {
            scope.launch {
                snackbarHostState.showSnackbar("この端末ではライブ壁紙の直接起動に対応していません。")
            }
        }
    }

    val performSignOut: () -> Unit = {
        signOutUser(
            credentialManager = credentialManager,
            scope = scope,
            onSignOutComplete = onSignedOut
        )
    }

    Box(modifier = modifier.fillMaxSize()) {
        when (val state = companionState) {
            is UiState.Loading -> {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.height(14.dp))
                            Text(
                                text = "ルミのおへやを準備しています…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            is UiState.Error -> {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(28.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = stringResource(R.string.error_load_companion),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = state.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(18.dp))
                        Button(onClick = { viewModel.retryInitialSetup() }) {
                            Text(stringResource(R.string.action_retry))
                        }
                    }
                }
            }

            is UiState.Success -> {
                val profile = state.data
                val mood = if (napModeActive) CompanionMood.SLEEPY else profile.deriveMood(activeMode)
                val aura = profile.resolvedAura()
                val equippedCharm = profile.resolvedCharm()
                val favoriteTreat = profile.resolvedFavoriteTreat()

                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val isExpandedScreen = maxWidth >= 720.dp

                    if (isExpandedScreen && !isDeskMode) {
                        Row(modifier = Modifier.fillMaxSize()) {
                            Box(
                                modifier = Modifier
                                    .weight(1.25f)
                                    .fillMaxHeight()
                            ) {
                                LivingCreatureCanvas(
                                    auraColor = aura,
                                    mood = mood,
                                    timePhase = resolvedPhase,
                                    isNapping = napModeActive,
                                    activeMode = activeMode,
                                    selectedToy = selectedToy,
                                    pendingTreat = pendingTreat,
                                    onPetCompleted = { isHug -> viewModel.onPetSessionCompleted(isHug) },
                                    onWakeFromNap = { viewModel.wakeFromNap() },
                                    onTreatConsumed = { viewModel.onTreatConsumed(it) },
                                    onPlayAction = { viewModel.onPlayInteractionCompleted(it) },
                                    mindState = mindState,
                                    affectionTrait = profile.affectionTrait,
                                    curiosityTrait = profile.curiosityTrait,
                                    calmTrait = profile.calmTrait,
                                    favoriteTreat = favoriteTreat,
                                    onThoughtBubbleTapped = { viewModel.senseInnerMindNow() },
                                    equippedCharm = equippedCharm,
                                    deviceState = deviceState,
                                    reunionEventId = reunionEventId,
                                    reunionIsLong = reunionIsLong,
                                    isDeskMode = false,
                                    sensoryEngine = sensoryEngine,
                                    isListeningVoice = voiceListenState.isListening,
                                    voiceLevel = voiceListenState.voiceLevel
                                )

                                TopSanctuaryHud(
                                    profile = profile,
                                    mood = mood,
                                    timePreference = timePreference,
                                    resolvedPhase = resolvedPhase,
                                    onCycleTimePreference = { viewModel.cycleTimePreference() },
                                    onProfileTap = { viewModel.selectMode(SanctuaryMode.MEMORIES) },
                                    isCharging = deviceState.isCharging,
                                    soundEnabled = soundEnabled,
                                    onToggleSound = { viewModel.toggleSound() },
                                    modifier = Modifier.align(Alignment.TopCenter)
                                )

                                Column(
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .fillMaxWidth(),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    NapLampControls(
                                        visible = activeMode == SanctuaryMode.HOME,
                                        isNapping = napModeActive,
                                        mindState = mindState,
                                        onToggleNap = { viewModel.toggleNapMode() },
                                        onSenseMind = { viewModel.senseInnerMindNow() },
                                        onDismissMindError = { viewModel.dismissMindError() },
                                        onEnterDeskMode = { viewModel.setDeskMode(true) },
                                        isListeningVoice = voiceListenState.isListening,
                                        voicePartialText = voiceListenState.partialText,
                                        voiceReactionWhisper = voiceReactionBanner,
                                        onToggleVoiceTalk = onToggleVoiceTalk
                                    )
                                    FeedTreatTray(
                                        visible = activeMode == SanctuaryMode.FEED,
                                        favoriteTreat = favoriteTreat,
                                        onSelectTreat = { viewModel.launchTreat(it) }
                                    )
                                    PlayToyBar(
                                        visible = activeMode == SanctuaryMode.PLAY,
                                        selectedToy = selectedToy,
                                        onSelectToy = { viewModel.selectToy(it) }
                                    )
                                    FloatingSanctuaryDock(
                                        activeMode = activeMode,
                                        onSelectMode = { viewModel.selectMode(it) },
                                        cravedMode = cravedMode
                                    )
                                }
                            }

                            MemoriesPanel(
                                profile = profile,
                                memoriesState = memoriesState,
                                userEmail = userEmail,
                                onUpdateProfile = { name, color ->
                                    viewModel.updateCompanionProfile(name, color)
                                },
                                onAddNote = { viewModel.addUserMemoryNote(it) },
                                onDeleteMemory = { viewModel.deleteMemory(it) },
                                onSignOut = performSignOut,
                                onClose = null,
                                lastQuietImpression = lastQuietImpression,
                                soundEnabled = soundEnabled,
                                hapticsEnabled = hapticsEnabled,
                                onToggleSound = { viewModel.toggleSound() },
                                onToggleHaptics = { viewModel.toggleHaptics() },
                                onSelectCharm = { viewModel.selectCharm(it) },
                                onOpenLiveWallpaperSetup = openLiveWallpaperSetup,
                                modifier = Modifier
                                    .width(360.dp)
                                    .fillMaxHeight()
                            )
                        }
                    } else {
                        LivingCreatureCanvas(
                            auraColor = aura,
                            mood = mood,
                            timePhase = resolvedPhase,
                            isNapping = napModeActive,
                            activeMode = activeMode,
                            selectedToy = selectedToy,
                            pendingTreat = pendingTreat,
                            onPetCompleted = { isHug -> viewModel.onPetSessionCompleted(isHug) },
                            onWakeFromNap = { viewModel.wakeFromNap() },
                            onTreatConsumed = { viewModel.onTreatConsumed(it) },
                            onPlayAction = { viewModel.onPlayInteractionCompleted(it) },
                            mindState = mindState,
                            affectionTrait = profile.affectionTrait,
                            curiosityTrait = profile.curiosityTrait,
                            calmTrait = profile.calmTrait,
                            favoriteTreat = favoriteTreat,
                            onThoughtBubbleTapped = { viewModel.senseInnerMindNow() },
                            equippedCharm = equippedCharm,
                            deviceState = deviceState,
                            reunionEventId = reunionEventId,
                            reunionIsLong = reunionIsLong,
                            isDeskMode = isDeskMode,
                            sensoryEngine = sensoryEngine,
                            isListeningVoice = voiceListenState.isListening,
                            voiceLevel = voiceListenState.voiceLevel
                        )

                        AnimatedVisibility(
                            visible = !isDeskMode,
                            enter = fadeIn(),
                            exit = fadeOut(),
                            modifier = Modifier.align(Alignment.TopCenter)
                        ) {
                            TopSanctuaryHud(
                                profile = profile,
                                mood = mood,
                                timePreference = timePreference,
                                resolvedPhase = resolvedPhase,
                                onCycleTimePreference = { viewModel.cycleTimePreference() },
                                onProfileTap = { viewModel.selectMode(SanctuaryMode.MEMORIES) },
                                isCharging = deviceState.isCharging,
                                soundEnabled = soundEnabled,
                                onToggleSound = { viewModel.toggleSound() }
                            )
                        }

                        AnimatedVisibility(
                            visible = !isDeskMode,
                            enter = fadeIn(),
                            exit = fadeOut(),
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                NapLampControls(
                                    visible = activeMode == SanctuaryMode.HOME,
                                    isNapping = napModeActive,
                                    mindState = mindState,
                                    onToggleNap = { viewModel.toggleNapMode() },
                                    onSenseMind = { viewModel.senseInnerMindNow() },
                                    onDismissMindError = { viewModel.dismissMindError() },
                                    onEnterDeskMode = { viewModel.setDeskMode(true) },
                                    isListeningVoice = voiceListenState.isListening,
                                    voicePartialText = voiceListenState.partialText,
                                    voiceReactionWhisper = voiceReactionBanner,
                                    onToggleVoiceTalk = onToggleVoiceTalk
                                )
                                FeedTreatTray(
                                    visible = activeMode == SanctuaryMode.FEED,
                                    favoriteTreat = favoriteTreat,
                                    onSelectTreat = { viewModel.launchTreat(it) }
                                )
                                PlayToyBar(
                                    visible = activeMode == SanctuaryMode.PLAY,
                                    selectedToy = selectedToy,
                                    onSelectToy = { viewModel.selectToy(it) }
                                )
                                FloatingSanctuaryDock(
                                    activeMode = activeMode,
                                    onSelectMode = { viewModel.selectMode(it) },
                                    cravedMode = cravedMode
                                )
                            }
                        }

                        AnimatedVisibility(
                            visible = isDeskMode,
                            enter = fadeIn(),
                            exit = fadeOut(),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            AmbientDeskOverlay(
                                companionName = profile.name,
                                auraColor = aura,
                                isCharging = deviceState.isCharging,
                                batteryPercent = deviceState.batteryPercent,
                                onExitDeskMode = { viewModel.setDeskMode(false) }
                            )
                        }

                        AnimatedVisibility(
                            visible = !isDeskMode && activeMode == SanctuaryMode.MEMORIES,
                            enter = fadeIn() + slideInVertically { it / 4 },
                            exit = fadeOut() + slideOutVertically { it / 4 },
                            modifier = Modifier.fillMaxSize()
                        ) {
                            MemoriesPanel(
                                profile = profile,
                                memoriesState = memoriesState,
                                userEmail = userEmail,
                                onUpdateProfile = { name, color ->
                                    viewModel.updateCompanionProfile(name, color)
                                },
                                onAddNote = { viewModel.addUserMemoryNote(it) },
                                onDeleteMemory = { viewModel.deleteMemory(it) },
                                onSignOut = performSignOut,
                                onClose = { viewModel.selectMode(SanctuaryMode.HOME) },
                                lastQuietImpression = lastQuietImpression,
                                soundEnabled = soundEnabled,
                                hapticsEnabled = hapticsEnabled,
                                onToggleSound = { viewModel.toggleSound() },
                                onToggleHaptics = { viewModel.toggleHaptics() },
                                onSelectCharm = { viewModel.selectCharm(it) },
                                onOpenLiveWallpaperSetup = openLiveWallpaperSetup
                            )
                        }
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 96.dp, start = 16.dp, end = 16.dp)
        )
    }
}

private fun launchLumiLiveWallpaperPicker(context: Context): Boolean {
    val specificIntent = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).apply {
        putExtra(
            WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,
            ComponentName(context, LumiLiveWallpaperService::class.java)
        )
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    return runCatching {
        context.startActivity(specificIntent)
        true
    }.getOrElse {
        val fallbackIntent = Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching {
            context.startActivity(fallbackIntent)
            true
        }.getOrDefault(false)
    }
}
