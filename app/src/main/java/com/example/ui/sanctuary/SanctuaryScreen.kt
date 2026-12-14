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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.ambient.LumiLiveWallpaperService
import com.example.data.AuraColor
import com.example.data.CompanionRepository
import com.example.data.EpisodicEventKind
import com.example.data.PlayToy
import com.example.data.QuirkKind
import com.example.data.SanctuaryMode
import com.example.data.TerrariumSheet
import com.example.data.TimeOfDayPhase
import com.example.data.UiState
import com.example.data.WeatherAmbience
import com.example.data.signOutUser
import com.example.sensory.HapticCue
import com.example.sensory.SensoryFeedbackEngine
import com.example.sensory.SoundCue
import com.example.sensory.VoiceListenerController
import com.example.sensory.computeLunarPhase
import com.example.sensory.rememberDeviceEnvironmentState
import com.example.ui.creature.LivingCreatureCanvas
import com.example.ui.theme.OrbBluePrimary
import com.example.ui.theme.ProvideSanctuaryAtmosphere
import com.example.viewmodel.SanctuaryViewModel
import com.google.firebase.firestore.FirebaseFirestore
import java.util.Calendar
import kotlinx.coroutines.delay

@Composable
fun SanctuaryScreen(
    currentUserId: String,
    @Suppress("UNUSED_PARAMETER") userEmail: String?,
    onSignedOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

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
    val keepsakesState by viewModel.keepsakesState.collectAsStateWithLifecycle()
    val localKeepsakeTimestamps by viewModel.localKeepsakeTimestamps.collectAsStateWithLifecycle()
    val groundKeepsake by viewModel.groundKeepsake.collectAsStateWithLifecycle()
    val livingTint by viewModel.livingTint.collectAsStateWithLifecycle()
    val livingHabits by viewModel.livingHabits.collectAsStateWithLifecycle()
    val soundEnabled by viewModel.soundEnabled.collectAsStateWithLifecycle()
    val hapticsEnabled by viewModel.hapticsEnabled.collectAsStateWithLifecycle()
    val realWeatherEnabled by viewModel.realWeatherEnabled.collectAsStateWithLifecycle()
    val liveWeather by viewModel.liveWeather.collectAsStateWithLifecycle()
    val favoriteNook by viewModel.favoriteNook.collectAsStateWithLifecycle()
    val notificationPeekEnabled by viewModel.notificationPeekEnabled.collectAsStateWithLifecycle()
    val allowedPeekPackages by viewModel.allowedPeekPackages.collectAsStateWithLifecycle()
    val lampActive by viewModel.lampActive.collectAsStateWithLifecycle()
    val activeSheet by viewModel.activeSheet.collectAsStateWithLifecycle()
    val startupAbsenceMinutes by viewModel.startupAbsenceMinutes.collectAsStateWithLifecycle()
    val activeVoiceEmotion by viewModel.activeVoiceEmotion.collectAsStateWithLifecycle()
    val gestureEvent by viewModel.gestureEvent.collectAsStateWithLifecycle()
    val innerLifeState by viewModel.innerLifeState.collectAsStateWithLifecycle()

    var dockExpanded by remember { mutableStateOf(false) }

    // Sync real-world hour, season, and astronomical lunar phase automatically
    var currentHour by remember { mutableIntStateOf(Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) }
    var currentMonth by remember { mutableIntStateOf(Calendar.getInstance().get(Calendar.MONTH)) }
    var lunarPhase by remember { mutableStateOf(computeLunarPhase()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000L)
            val cal = Calendar.getInstance()
            currentHour = cal.get(Calendar.HOUR_OF_DAY)
            currentMonth = cal.get(Calendar.MONTH)
            lunarPhase = computeLunarPhase()
        }
    }

    val resolvedPhase = remember(currentHour) { TimeOfDayPhase.fromHour(currentHour) }
    val activeLiveWeather = if (realWeatherEnabled) liveWeather?.takeIf { it.isFresh() } else null
    val resolvedWeather = remember(currentMonth, activeLiveWeather) {
        activeLiveWeather?.condition?.toWeatherAmbience() ?: WeatherAmbience.fromMonth(currentMonth)
    }

    val deviceState by rememberDeviceEnvironmentState()
    val sensoryEngine = remember(context) { SensoryFeedbackEngine(context.applicationContext) }
    val voiceController = remember(context, viewModel, sensoryEngine) {
        VoiceListenerController(
            context = context,
            onResult = { spokenText ->
                sensoryEngine.playHaptic(HapticCue.PURR_TICK)
                viewModel.onSpokenToLumi(spokenText)
            },
            onError = {
                // Silent terrarium: no toast or system error banner on speech timeout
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

    // Record exact background/exit timestamp & refresh foreground weather/lunar state on resume
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    lunarPhase = computeLunarPhase()
                    viewModel.refreshRealWeatherIfNeeded(force = false)
                    viewModel.requestSubconsciousReflectionIfEligible(
                        reason = "resume_check",
                        isStartup = false
                    )
                }
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    viewModel.onSessionBackgrounded()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.onSessionBackgrounded()
        }
    }

    LaunchedEffect(activeSheet) {
        if (activeSheet != TerrariumSheet.NONE) {
            voiceController.cancelListening()
            dockExpanded = false
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            sensoryEngine.playHaptic(HapticCue.PURR_TICK)
            sensoryEngine.playSound(SoundCue.CURIOUS_NOTE)
            voiceController.startListening()
        }
    }

    val coarseLocationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.setRealWeatherEnabled(true)
        } else {
            viewModel.setRealWeatherEnabled(false)
        }
    }

    val onToggleRealWeather: () -> Unit = {
        if (realWeatherEnabled) {
            viewModel.setRealWeatherEnabled(false)
        } else {
            val hasCoarse = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_COARSE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
            if (hasCoarse) {
                viewModel.setRealWeatherEnabled(true)
            } else {
                coarseLocationPermissionLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
            }
        }
    }

    val onToggleVoiceListen: () -> Unit = {
        if (voiceListenState.isListening) {
            voiceController.cancelListening()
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

    // Keep screen softly awake while the quiet lamp is lit
    DisposableEffect(context, lampActive) {
        val window = (context as? Activity)?.window
        if (lampActive) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    BackHandler(enabled = activeSheet != TerrariumSheet.NONE) {
        if (activeSheet == TerrariumSheet.PEEK_SETTINGS) {
            viewModel.openSheet(TerrariumSheet.SETTINGS)
        } else {
            viewModel.closeSheet()
        }
    }

    BackHandler(enabled = activeSheet == TerrariumSheet.NONE && lampActive) {
        viewModel.setLampActive(false)
    }

    BackHandler(enabled = activeSheet == TerrariumSheet.NONE && !lampActive && dockExpanded) {
        dockExpanded = false
    }

    val openLiveWallpaperSetup: () -> Unit = {
        launchLumiLiveWallpaperPicker(context)
    }

    val performSignOut: () -> Unit = {
        signOutUser(
            credentialManager = credentialManager,
            scope = scope,
            onSignOutComplete = onSignedOut
        )
    }

    val activeAura = (companionState as? UiState.Success)?.data?.resolvedAura() ?: AuraColor.MOONBEAM

    ProvideSanctuaryAtmosphere(
        timePhase = resolvedPhase,
        isNapping = false,
        auraColor = activeAura
    ) {
        Box(modifier = modifier.fillMaxSize()) {
            when (val state = companionState) {
                is UiState.Loading -> {
                    // Pure quiet pulsing orb with zero loading copy
                    val pulse = rememberInfiniteTransition(label = "terrariumLoadingOrb")
                    val orbScale by pulse.animateFloat(
                        initialValue = 0.90f,
                        targetValue = 1.10f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(1600),
                            repeatMode = RepeatMode.Reverse
                        ),
                        label = "orbScale"
                    )
                    val haloAlpha by pulse.animateFloat(
                        initialValue = 0.14f,
                        targetValue = 0.36f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(1600),
                            repeatMode = RepeatMode.Reverse
                        ),
                        label = "haloAlpha"
                    )
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background
                    ) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier.size(92.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(88.dp)
                                        .graphicsLayer {
                                            scaleX = orbScale * 1.15f
                                            scaleY = orbScale * 1.15f
                                        }
                                        .clip(CircleShape)
                                        .background(
                                            Brush.radialGradient(
                                                colors = listOf(
                                                    OrbBluePrimary.copy(alpha = haloAlpha),
                                                    Color.Transparent
                                                )
                                            )
                                        )
                                )
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .graphicsLayer {
                                            scaleX = orbScale
                                            scaleY = orbScale
                                        }
                                        .clip(CircleShape)
                                        .background(
                                            Brush.radialGradient(
                                                colors = listOf(
                                                    Color.White,
                                                    Color(0xFF7EC2FF),
                                                    OrbBluePrimary
                                                )
                                            )
                                        )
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
                                .padding(32.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = stringResource(R.string.terrarium_error_load),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Spacer(Modifier.height(20.dp))
                            Box(
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("terrarium_retry_button")
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = ripple(bounded = false, radius = 36.dp),
                                        role = Role.Button,
                                        onClick = { viewModel.retryInitialSetup() }
                                    )
                                    .padding(horizontal = 20.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = stringResource(R.string.terrarium_retry),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = OrbBluePrimary
                                )
                            }
                        }
                    }
                }

                is UiState.Success -> {
                    val profile = state.data
                    val now = System.currentTimeMillis()
                    val mood = profile.deriveMood(SanctuaryMode.HOME)
                    val aura = profile.resolvedAura()
                    val equippedCharm = profile.resolvedCharm()
                    val favoriteTreat = profile.resolvedFavoriteTreat()

                    // Full-bleed living glass terrarium across all screen sizes
                    LivingCreatureCanvas(
                        auraColor = aura,
                        mood = mood,
                        timePhase = resolvedPhase,
                        isNapping = false,
                        activeMode = SanctuaryMode.HOME,
                        selectedToy = PlayToy.LIGHT_BALL,
                        pendingTreat = null,
                        onPetCompleted = { isHug -> viewModel.onPetSessionCompleted(isHug) },
                        onWakeFromNap = {},
                        onTreatConsumed = { viewModel.onTreatConsumed(it) },
                        onPlayAction = { viewModel.onPlayInteractionCompleted(it) },
                        affectionTrait = profile.affectionTrait,
                        curiosityTrait = profile.curiosityTrait,
                        calmTrait = profile.calmTrait,
                        favoriteTreat = favoriteTreat,
                        equippedCharm = equippedCharm,
                        deviceState = deviceState,
                        sensoryEngine = sensoryEngine,
                        isListeningVoice = voiceListenState.isListening,
                        voiceLevel = voiceListenState.voiceLevel,
                        growthStage = profile.growthStage(),
                        personality = profile.personalityArchetype(),
                        gestureEvent = gestureEvent,
                        activeVoiceEmotion = activeVoiceEmotion,
                        onDoubleTapGesture = { viewModel.triggerRandomUnlockedGesture() },
                        weatherAmbience = resolvedWeather,
                        lampActive = lampActive,
                        startupAbsenceMinutes = startupAbsenceMinutes,
                        fullness = profile.effectiveFullness(now),
                        onCanvasInteracted = {
                            if (dockExpanded) dockExpanded = false
                        },
                        onCancelVoiceListen = { voiceController.cancelListening() },
                        groundKeepsake = groundKeepsake,
                        onCollectKeepsake = { drop -> viewModel.collectGroundKeepsake(drop) },
                        livingTint = livingTint,
                        livingHabits = livingHabits,
                        liveWeather = activeLiveWeather,
                        lunarPhase = lunarPhase,
                        favoriteNook = favoriteNook,
                        onRecordTactileNook = { nx, ny, kind -> viewModel.recordTactileNook(nx, ny, kind) },
                        innerLifeState = innerLifeState,
                        onNotifyUserTouchPulse = { viewModel.onUserInteractionPulse() },
                        onNotifyGlassKnock = {
                            viewModel.onUserInteractionPulse(
                                eventKind = EpisodicEventKind.GLASS_KNOCK_RESPONDED,
                                summary = "ガラスをノックして呼んでくれた",
                                dClinginess = 0.04f,
                                dPlayfulness = 0.04f,
                                dAbsorption = -0.06f,
                                dReserve = -0.05f,
                                quirkHint = QuirkKind.EDGE_TAPPER,
                                quirkGain = 0.03f
                            )
                        },
                        onInitiativeBidTriggered = { kind -> viewModel.onInitiativeBidTriggered(kind) },
                        onInitiativeBidResolved = { kind, accepted -> viewModel.onInitiativeBidResolved(kind, accepted) },
                        onAmbientQuirkSignal = { kind, gain -> viewModel.onAmbientQuirkSignal(kind, gain) },
                        onConsumeMemoryEcho = { viewModel.consumeMemoryEcho() }
                    )

                    // Minimal bottom-right luminous dot trigger & floating line-art icons
                    AnimatedVisibility(
                        visible = activeSheet == TerrariumSheet.NONE,
                        enter = fadeIn(tween(240)),
                        exit = fadeOut(tween(180)),
                        modifier = Modifier.align(Alignment.BottomEnd)
                    ) {
                        TerrariumBottomRightToolDock(
                            expanded = dockExpanded,
                            onExpandedChange = { dockExpanded = it },
                            lampActive = lampActive,
                            isListeningVoice = voiceListenState.isListening,
                            onToggleLamp = {
                                sensoryEngine.playHaptic(HapticCue.PURR_TICK)
                                sensoryEngine.playSound(if (lampActive) SoundCue.WATER_DROP else SoundCue.WARM_CHORD)
                                viewModel.toggleLamp()
                            },
                            onToggleVoiceListen = onToggleVoiceListen,
                            onOpenKeepsakeShelf = { viewModel.openSheet(TerrariumSheet.KEEPSAKE_SHELF) },
                            onOpenSettings = { viewModel.openSheet(TerrariumSheet.SETTINGS) }
                        )
                    }

                    // Completely wordless keepsake shelf
                    AnimatedVisibility(
                        visible = activeSheet == TerrariumSheet.KEEPSAKE_SHELF,
                        enter = fadeIn(tween(260)),
                        exit = fadeOut(tween(200)),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        val keepsakesList = (keepsakesState as? UiState.Success)?.data ?: emptyList()
                        SilentKeepsakeShelfOverlay(
                            keepsakes = keepsakesList,
                            localTimestamps = localKeepsakeTimestamps,
                            onTapKeepsake = { entry ->
                                sensoryEngine.playHaptic(HapticCue.PURR_TICK)
                                sensoryEngine.playKeepsakeTone(entry.tonePitchIndex.toInt())
                            },
                            onClose = { viewModel.closeSheet() }
                        )
                    }

                    // Minimal card-less settings
                    AnimatedVisibility(
                        visible = activeSheet == TerrariumSheet.SETTINGS,
                        enter = fadeIn(tween(260)),
                        exit = fadeOut(tween(200)),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        QuietSettingsOverlay(
                            companionName = profile.name,
                            soundEnabled = soundEnabled,
                            hapticsEnabled = hapticsEnabled,
                            realWeatherEnabled = realWeatherEnabled,
                            onToggleSound = { viewModel.toggleSound() },
                            onToggleHaptics = { viewModel.toggleHaptics() },
                            onToggleRealWeather = onToggleRealWeather,
                            onOpenLiveWallpaperSetup = openLiveWallpaperSetup,
                            onOpenPeekSettings = { viewModel.openSheet(TerrariumSheet.PEEK_SETTINGS) },
                            onRenameCompanion = { newName ->
                                viewModel.updateCompanionProfile(newName, aura)
                            },
                            onSignOut = performSignOut,
                            onClose = { viewModel.closeSheet() }
                        )
                    }

                    // Quiet out-of-app peek settings sub-screen
                    AnimatedVisibility(
                        visible = activeSheet == TerrariumSheet.PEEK_SETTINGS,
                        enter = fadeIn(tween(240)),
                        exit = fadeOut(tween(180)),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        QuietPeekSettingsOverlay(
                            notificationPeekEnabled = notificationPeekEnabled,
                            allowedPeekPackages = allowedPeekPackages,
                            onToggleNotificationPeek = { viewModel.toggleNotificationPeek() },
                            onToggleAllowedPackage = { pkg -> viewModel.toggleAllowedPeekPackage(pkg) },
                            onBack = { viewModel.openSheet(TerrariumSheet.SETTINGS) },
                            onClose = { viewModel.closeSheet() }
                        )
                    }
                }
            }
        }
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
