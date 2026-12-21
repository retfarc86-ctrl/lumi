package com.example.ui.sanctuary

import android.Manifest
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
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.example.BuildConfig
import com.example.R
import com.example.ambient.LumiLiveWallpaperService
import com.example.data.AuraColor
import com.example.data.CompanionRepository
import com.example.data.CompanionStore
import com.example.data.DebugGuestCompanionRepository
import com.example.data.EpisodicEventKind
import com.example.data.IncensePhase
import com.example.data.IncenseTransitionEvent
import com.example.data.PlayToy
import com.example.data.QuirkKind
import com.example.data.SanctuaryMode
import com.example.data.TerrariumSheet
import com.example.data.TimeOfDayPhase
import com.example.data.UiState
import com.example.data.WeatherAmbience
import com.example.data.signOutUser
import com.example.sensory.HapticCue
import com.example.sensory.LumiAcousticProfile
import com.example.sensory.SensoryFeedbackEngine
import com.example.sensory.SoundCue
import com.example.sensory.VoiceListenerController
import com.example.sensory.computeLunarPhase
import com.example.sensory.rememberDeviceEnvironmentState
import com.example.ui.creature.CircadianSkyBackdrop
import com.example.ui.creature.LivingCreatureCanvas
import com.example.ui.creature.LumiTerrariumAppearance
import com.example.ui.creature.LumiTerrariumCallbacks
import com.example.ui.creature.LumiTerrariumEnvironment
import com.example.ui.creature.LumiTerrariumSession
import com.example.ui.theme.LocalSanctuaryAtmosphere
import com.example.ui.theme.ProvideSanctuaryAtmosphere
import com.example.ui.theme.findActivityOrNull
import com.example.viewmodel.SanctuaryViewModel
import com.google.firebase.firestore.FirebaseFirestore
import java.util.Calendar
import kotlinx.coroutines.delay

@Composable
fun SanctuaryScreen(
    currentUserId: String,
    @Suppress("UNUSED_PARAMETER") userEmail: String?,
    onSignedOut: () -> Unit,
    modifier: Modifier = Modifier,
    isDebugGuest: Boolean = false,
    splashSettledNonce: Int = 0,
    onContentReadyChanged: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val effectiveGuestMode = BuildConfig.DEBUG && isDebugGuest

    val viewModel: SanctuaryViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val repository: CompanionStore = if (effectiveGuestMode) {
                    DebugGuestCompanionRepository(guestUserId = currentUserId)
                } else {
                    val databaseId = app.getString(R.string.firestore_database_id)
                    val db = FirebaseFirestore.getInstance(databaseId)
                    CompanionRepository(db)
                }
                SanctuaryViewModel(
                    appContext = app,
                    repository = repository,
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
    val soundVolume by viewModel.soundVolume.collectAsStateWithLifecycle()
    val ambientSoundEnabled by viewModel.ambientSoundEnabled.collectAsStateWithLifecycle()
    val hapticsEnabled by viewModel.hapticsEnabled.collectAsStateWithLifecycle()
    val realWeatherEnabled by viewModel.realWeatherEnabled.collectAsStateWithLifecycle()
    val liveWeather by viewModel.liveWeather.collectAsStateWithLifecycle()
    val favoriteNook by viewModel.favoriteNook.collectAsStateWithLifecycle()
    val notificationPeekEnabled by viewModel.notificationPeekEnabled.collectAsStateWithLifecycle()
    val allowedPeekPackages by viewModel.allowedPeekPackages.collectAsStateWithLifecycle()
    val lampActive by viewModel.lampActive.collectAsStateWithLifecycle()
    val incenseState by viewModel.incenseState.collectAsStateWithLifecycle()
    val incenseEffectEvent by viewModel.incenseEffectEvent.collectAsStateWithLifecycle()
    val activeSheet by viewModel.activeSheet.collectAsStateWithLifecycle()
    val startupAbsenceMinutes by viewModel.startupAbsenceMinutes.collectAsStateWithLifecycle()
    val activeVoiceEmotion by viewModel.activeVoiceEmotion.collectAsStateWithLifecycle()
    val gestureEvent by viewModel.gestureEvent.collectAsStateWithLifecycle()
    val innerLifeState by viewModel.innerLifeState.collectAsStateWithLifecycle()
    val reunionEvent by viewModel.reunionEvent.collectAsStateWithLifecycle()
    val evolutionCelebrationStage by viewModel.evolutionCelebrationStage.collectAsStateWithLifecycle()

    var dockExpanded by remember { mutableStateOf(false) }
    var ringerCheckNonce by remember { mutableIntStateOf(0) }
    var lampIdleResetNonce by remember { mutableIntStateOf(0) }
    var lampSoftDimmed by remember { mutableStateOf(false) }
    var voiceMissedEventId by remember { mutableLongStateOf(0L) }
    val resetLampIdleIfActive = {
        if (incenseState.isBurning) {
            lampIdleResetNonce++
        }
    }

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
                // Silent terrarium: respond non-verbally via Lumi without toasts or error banners
                voiceMissedEventId = System.nanoTime()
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

    // Record exact background/exit timestamp & refresh foreground weather/lunar/ambient state on resume
    DisposableEffect(lifecycleOwner, viewModel, sensoryEngine) {
        sensoryEngine.setForegroundResumed(
            lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        )
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    ringerCheckNonce++
                    sensoryEngine.setForegroundResumed(true)
                    lunarPhase = computeLunarPhase()
                    viewModel.refreshRealWeatherIfNeeded(force = false)
                    viewModel.onSessionResumed()
                    resetLampIdleIfActive()
                    viewModel.requestSubconsciousReflectionIfEligible(
                        reason = "resume_check",
                        isStartup = false
                    )
                }
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    voiceController.cancelListening()
                    sensoryEngine.setForegroundResumed(false)
                    viewModel.onSessionBackgrounded()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            sensoryEngine.setForegroundResumed(false)
            viewModel.onSessionBackgrounded()
        }
    }

    LaunchedEffect(activeSheet) {
        if (activeSheet != TerrariumSheet.NONE) {
            voiceController.cancelListening()
            dockExpanded = false
            resetLampIdleIfActive()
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

    LaunchedEffect(
        soundEnabled,
        soundVolume,
        ambientSoundEnabled,
        hapticsEnabled,
        resolvedPhase,
        resolvedWeather,
        activeLiveWeather?.condition,
        lampActive,
        incenseState.isLampAtmosphereActive,
        voiceListenState.isListening,
        deviceState.isMusicActive,
        deviceState.isMannerMode,
        deviceState.hasExternalAudioOutput,
        deviceState.audioConnectedEventId,
        ringerCheckNonce
    ) {
        val lampAtmosphere = incenseState.isLampAtmosphereActive || lampActive
        sensoryEngine.soundEnabled = soundEnabled
        sensoryEngine.soundVolume = soundVolume
        sensoryEngine.ambientSoundEnabled = ambientSoundEnabled
        sensoryEngine.hapticsEnabled = hapticsEnabled
        sensoryEngine.quietEnvironment = (resolvedPhase == TimeOfDayPhase.NIGHT || lampAtmosphere)
        sensoryEngine.updateAmbientEnvironment(
            weatherAmbience = resolvedWeather,
            liveWeatherCondition = activeLiveWeather?.condition,
            timePhase = resolvedPhase,
            lampActive = lampAtmosphere,
            isVoiceListening = voiceListenState.isListening,
            isExternalMusicActive = deviceState.isMusicActive
        )
    }

    LaunchedEffect(incenseEffectEvent?.id) {
        val ev = incenseEffectEvent ?: return@LaunchedEffect
        when (ev.event) {
            IncenseTransitionEvent.PLANTED -> {
                sensoryEngine.playHaptic(HapticCue.PURR_TICK)
                sensoryEngine.playSound(SoundCue.INCENSE_PLANT)
            }
            IncenseTransitionEvent.IGNITED -> {
                sensoryEngine.playHaptic(HapticCue.HEARTBEAT)
                sensoryEngine.playSound(SoundCue.LAMP_IGNITE)
            }
            IncenseTransitionEvent.EXTINGUISHED -> {
                sensoryEngine.playHaptic(HapticCue.PURR_TICK)
                sensoryEngine.playSound(SoundCue.LAMP_EXTINGUISH)
            }
            IncenseTransitionEvent.COMPLETED -> {
                sensoryEngine.playHaptic(HapticCue.SLEEPY_BREATH)
                sensoryEngine.playSound(SoundCue.INCENSE_COMPLETE)
            }
            IncenseTransitionEvent.SWAPPED_KEEPSAKE -> {
                val swapped = ev.keepsake
                if (swapped != null) {
                    sensoryEngine.playKeepsakeTone(
                        kind = swapped.resolvedKind(),
                        pitchIndex = swapped.tonePitchIndex.toInt(),
                        seed = swapped.seed,
                        normX = 0.45f
                    )
                }
            }
            else -> Unit
        }
    }

    val successProfile = (companionState as? UiState.Success)?.data
    LaunchedEffect(successProfile, innerLifeState.mood, resolvedPhase) {
        val profile = successProfile ?: return@LaunchedEffect
        val innerMood = innerLifeState.mood
        sensoryEngine.acousticProfile = LumiAcousticProfile(
            growthStage = profile.growthStage(),
            personality = profile.personalityArchetype(),
            mood = profile.deriveMood(SanctuaryMode.HOME),
            socialPosture = innerMood.posture,
            serenity = innerMood.serenity,
            playfulness = innerMood.playfulness,
            clinginess = innerMood.clinginess,
            reserve = innerMood.reserve,
            timePhase = resolvedPhase
        )
    }

    LaunchedEffect(deviceState.isCharging, deviceState.batteryPercent) {
        viewModel.updateDevicePower(
            isCharging = deviceState.isCharging,
            batteryPercent = deviceState.batteryPercent
        )
    }

    // Keep screen softly awake while the incense burns, applying SOFT_DIM only (suppress AUTO_OFF during BURNING)
    LaunchedEffect(incenseState.phase, lampIdleResetNonce) {
        if (incenseState.phase != IncensePhase.BURNING) {
            lampSoftDimmed = false
            return@LaunchedEffect
        }
        lampSoftDimmed = false
        delay(LampSafetyPolicy.SOFT_DIM_IDLE_MS)
        val stage = LampSafetyPolicy.resolveStage(
            idleElapsedMillis = LampSafetyPolicy.SOFT_DIM_IDLE_MS,
            suppressAutoOff = true
        )
        lampSoftDimmed = (stage == LampIdleStage.SOFT_DIM)
    }

    val keepScreenAwake = incenseState.isSessionActive
    DisposableEffect(context, keepScreenAwake) {
        val window = context.findActivityOrNull()?.window
        if (keepScreenAwake) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            window?.attributes?.let { params ->
                if (params.screenBrightness != WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE) {
                    params.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                    window.attributes = params
                }
            }
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            window?.attributes?.let { params ->
                if (params.screenBrightness != WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE) {
                    params.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                    window.attributes = params
                }
            }
        }
    }

    LaunchedEffect(context, keepScreenAwake, lampSoftDimmed) {
        val window = context.findActivityOrNull()?.window ?: return@LaunchedEffect
        val targetBrightness = if (keepScreenAwake && lampSoftDimmed) {
            LampSafetyPolicy.DIM_SCREEN_BRIGHTNESS
        } else {
            WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        }
        val params = window.attributes
        if (params.screenBrightness != targetBrightness) {
            params.screenBrightness = targetBrightness
            window.attributes = params
        }
    }

    BackHandler(enabled = activeSheet != TerrariumSheet.NONE) {
        if (activeSheet == TerrariumSheet.PEEK_SETTINGS) {
            viewModel.openSheet(TerrariumSheet.SETTINGS)
        } else {
            viewModel.closeSheet()
        }
    }

    BackHandler(enabled = activeSheet == TerrariumSheet.NONE && dockExpanded) {
        dockExpanded = false
    }

    // Back only cancels PREPARING / AWAITING_IGNITION; BURNING passes through to normal app backgrounding.
    BackHandler(
        enabled = activeSheet == TerrariumSheet.NONE &&
            !dockExpanded &&
            (incenseState.phase == IncensePhase.PREPARING || incenseState.phase == IncensePhase.AWAITING_IGNITION)
    ) {
        viewModel.cancelIncenseIfPreBurn()
    }

    val openLiveWallpaperSetup: () -> Unit = {
        launchLumiLiveWallpaperPicker(context)
    }

    val performSignOut: () -> Unit = {
        if (effectiveGuestMode) {
            onSignedOut()
        } else {
            signOutUser(
                credentialManager = credentialManager,
                scope = scope,
                onSignOutComplete = onSignedOut
            )
        }
    }

    val activeAura = (companionState as? UiState.Success)?.data?.resolvedAura() ?: AuraColor.MOONBEAM
    val isReady = companionState !is UiState.Loading

    LaunchedEffect(isReady) {
        onContentReadyChanged(isReady)
    }

    ProvideSanctuaryAtmosphere(
        timePhase = resolvedPhase,
        isNapping = false,
        auraColor = activeAura,
        splashSettledNonce = splashSettledNonce,
        syncSystemBars = isReady
    ) {
        val atmo = LocalSanctuaryAtmosphere.current
        Box(modifier = modifier.fillMaxSize()) {
            when (val state = companionState) {
                is UiState.Loading -> {
                    // Transparent pass-through: shared CircadianSkyBackdrop stays uninterrupted underneath
                    Box(modifier = Modifier.fillMaxSize())
                }

                is UiState.Error -> {
                    Box(modifier = Modifier.fillMaxSize()) {
                        CircadianSkyBackdrop(
                            timePhase = resolvedPhase,
                            auraColor = activeAura,
                            lunarPhase = lunarPhase,
                            modifier = Modifier.fillMaxSize()
                        )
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
                                color = atmo.textPrimary
                            )
                            Spacer(Modifier.height(20.dp))
                            Box(
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("terrarium_retry_button")
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = ripple(
                                            bounded = false,
                                            radius = 36.dp,
                                            color = atmo.textPrimary.copy(alpha = 0.18f)
                                        ),
                                        role = Role.Button,
                                        onClick = { viewModel.retryInitialSetup() }
                                    )
                                    .padding(horizontal = 20.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = stringResource(R.string.terrarium_retry),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = atmo.accent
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
                        appearance = LumiTerrariumAppearance(
                            auraColor = aura,
                            mood = mood,
                            growthStage = profile.growthStage(),
                            personality = profile.personalityArchetype(),
                            equippedCharm = equippedCharm,
                            livingTint = livingTint,
                            favoriteTreat = favoriteTreat,
                            affectionTrait = profile.affectionTrait,
                            curiosityTrait = profile.curiosityTrait,
                            calmTrait = profile.calmTrait
                        ),
                        environment = LumiTerrariumEnvironment(
                            timePhase = resolvedPhase,
                            isNapping = false,
                            weatherAmbience = resolvedWeather,
                            liveWeather = activeLiveWeather,
                            lunarPhase = lunarPhase,
                            deviceState = deviceState,
                            lampActive = incenseState.isLampAtmosphereActive,
                            incenseState = incenseState,
                            startupAbsenceMinutes = startupAbsenceMinutes,
                            fullness = profile.effectiveFullness(now)
                        ),
                        session = LumiTerrariumSession(
                            activeMode = SanctuaryMode.HOME,
                            selectedToy = PlayToy.LIGHT_BALL,
                            pendingTreat = null,
                            reunionEventId = reunionEvent?.id ?: 0L,
                            reunionIsLong = reunionEvent?.isLong ?: false,
                            isListeningVoice = voiceListenState.isListening,
                            voiceLevel = voiceListenState.voiceLevel,
                            voiceMissedEventId = voiceMissedEventId,
                            gestureEvent = gestureEvent,
                            activeVoiceEmotion = activeVoiceEmotion,
                            evolutionCelebrationStage = evolutionCelebrationStage,
                            groundKeepsake = groundKeepsake,
                            incenseEffectEvent = incenseEffectEvent,
                            livingHabits = livingHabits,
                            favoriteNook = favoriteNook,
                            innerLifeState = innerLifeState
                        ),
                        callbacks = LumiTerrariumCallbacks(
                            onPetCompleted = { isHug -> viewModel.onPetSessionCompleted(isHug) },
                            onWakeFromNap = {},
                            onTreatConsumed = { viewModel.onTreatConsumed(it) },
                            onPlayAction = { viewModel.onPlayInteractionCompleted(it) },
                            onDoubleTapGesture = { viewModel.triggerRandomUnlockedGesture() },
                            onCanvasInteracted = {
                                resetLampIdleIfActive()
                                if (dockExpanded) dockExpanded = false
                            },
                            onCancelVoiceListen = { voiceController.cancelListening() },
                            onCollectKeepsake = { drop -> viewModel.collectGroundKeepsake(drop) },
                            onIgniteIncense = { viewModel.igniteIncense() },
                            onExtinguishIncense = { viewModel.extinguishIncense() },
                            onSwapIncenseKeepsake = { viewModel.swapIncenseKeepsake() },
                            onRecordTactileNook = { nx, ny, kind -> viewModel.recordTactileNook(nx, ny, kind) },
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
                            onConsumeMemoryEcho = { viewModel.consumeMemoryEcho() },
                            onWakeDisturbed = { fromShake -> viewModel.onWakeDisturbed(fromShake) }
                        ),
                        sensoryEngine = sensoryEngine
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
                            onExpandedChange = { expanded ->
                                resetLampIdleIfActive()
                                dockExpanded = expanded
                            },
                            lampActive = incenseState.isSessionActive,
                            isListeningVoice = voiceListenState.isListening,
                            onToggleLamp = {
                                sensoryEngine.playHaptic(HapticCue.PURR_TICK)
                                viewModel.onToolLampTapped()
                            },
                            onToggleVoiceListen = {
                                resetLampIdleIfActive()
                                onToggleVoiceListen()
                            },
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
                            hasError = keepsakesState is UiState.Error,
                            onRetry = { viewModel.retryKeepsakes() },
                            onTapKeepsake = { entry ->
                                sensoryEngine.playHaptic(HapticCue.PURR_TICK)
                                sensoryEngine.playKeepsakeTone(
                                    kind = entry.resolvedKind(),
                                    pitchIndex = entry.tonePitchIndex.toInt(),
                                    seed = entry.seed
                                )
                            },
                            onTapKeepsakeSpatial = { entry, normX ->
                                sensoryEngine.playHaptic(HapticCue.PURR_TICK)
                                sensoryEngine.playKeepsakeTone(
                                    kind = entry.resolvedKind(),
                                    pitchIndex = entry.tonePitchIndex.toInt(),
                                    seed = entry.seed,
                                    normX = normX
                                )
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
                        val isMutedByRinger = remember(
                            activeSheet,
                            ringerCheckNonce,
                            soundEnabled,
                            deviceState.isMannerMode,
                            deviceState.hasExternalAudioOutput,
                            deviceState.audioConnectedEventId
                        ) {
                            sensoryEngine.isMutedByRingerMode()
                        }
                        QuietSettingsOverlay(
                            companionName = profile.name,
                            soundEnabled = soundEnabled,
                            soundVolume = soundVolume,
                            ambientSoundEnabled = ambientSoundEnabled,
                            isMutedByRingerMode = isMutedByRinger,
                            hapticsEnabled = hapticsEnabled,
                            realWeatherEnabled = realWeatherEnabled,
                            selectedAura = aura,
                            onToggleSound = {
                                val nextEnabled = !soundEnabled
                                sensoryEngine.soundEnabled = nextEnabled
                                viewModel.toggleSound()
                                if (nextEnabled) {
                                    sensoryEngine.playVolumePreview()
                                }
                            },
                            onSoundVolumeChange = { vol ->
                                sensoryEngine.soundVolume = vol
                                viewModel.setSoundVolume(vol)
                            },
                            onSoundVolumeChangeFinished = {
                                ringerCheckNonce++
                                sensoryEngine.playVolumePreview()
                            },
                            onToggleAmbientSound = {
                                val nextAmbient = !ambientSoundEnabled
                                sensoryEngine.ambientSoundEnabled = nextAmbient
                                viewModel.toggleAmbientSound()
                            },
                            onToggleHaptics = { viewModel.toggleHaptics() },
                            onToggleRealWeather = onToggleRealWeather,
                            onOpenLiveWallpaperSetup = openLiveWallpaperSetup,
                            onOpenPeekSettings = { viewModel.openSheet(TerrariumSheet.PEEK_SETTINGS) },
                            onRenameCompanion = { newName ->
                                viewModel.updateCompanionProfile(newName, aura)
                            },
                            onSelectAura = { chosen ->
                                if (chosen != aura) {
                                    sensoryEngine.playHaptic(HapticCue.PURR_TICK)
                                    viewModel.updateCompanionProfile(profile.name, chosen)
                                }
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

internal enum class LampIdleStage {
    ACTIVE,
    SOFT_DIM,
    AUTO_OFF
}

internal object LampSafetyPolicy {
    const val SOFT_DIM_IDLE_MS = 20L * 60_000L
    const val AUTO_OFF_IDLE_MS = 45L * 60_000L
    const val DIM_SCREEN_BRIGHTNESS = 0.08f

    fun resolveStage(
        idleElapsedMillis: Long,
        suppressAutoOff: Boolean = false
    ): LampIdleStage = when {
        !suppressAutoOff && idleElapsedMillis >= AUTO_OFF_IDLE_MS -> LampIdleStage.AUTO_OFF
        idleElapsedMillis >= SOFT_DIM_IDLE_MS -> LampIdleStage.SOFT_DIM
        else -> LampIdleStage.ACTIVE
    }
}
