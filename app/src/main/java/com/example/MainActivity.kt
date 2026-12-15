package com.example

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ObjectAnimator
import android.content.Context
import android.graphics.Color as AndroidColor
import android.media.AudioManager
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.AuraColor
import com.example.data.TimeOfDayPhase
import com.example.data.attemptAutoSignIn
import com.example.data.authStateFlow
import com.example.data.configureAppCheck
import com.example.sensory.HardwareEventBus
import com.example.sensory.computeLunarPhase
import com.example.sensory.isMediaVolumeZero
import com.example.ui.auth.AuthScreen
import com.example.ui.creature.CircadianSkyBackdrop
import com.example.ui.sanctuary.SanctuaryScreen
import com.example.ui.theme.LocalSanctuaryAtmosphere
import com.example.ui.theme.LumiTheme
import com.example.ui.theme.ProvideSanctuaryAtmosphere
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.auth
import java.util.Calendar
import kotlinx.coroutines.delay

private val DeepIndigoWindowBase = Color(0xFF111A2E)

class MainActivity : ComponentActivity() {
    @Volatile
    private var firstFrameComposed = false
    private val splashSettledNonce = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        val splashKeepDeadlineMs = SystemClock.uptimeMillis() + 180L
        splashScreen.setKeepOnScreenCondition {
            !firstFrameComposed && SystemClock.uptimeMillis() < splashKeepDeadlineMs
        }
        super.onCreate(savedInstanceState)
        volumeControlStream = AudioManager.STREAM_MUSIC

        splashScreen.setOnExitAnimationListener { splashProvider ->
            runCatching {
                val fadeOut = ObjectAnimator.ofFloat(splashProvider.view, View.ALPHA, 1f, 0f).apply {
                    duration = 480L
                    interpolator = DecelerateInterpolator()
                    addListener(object : AnimatorListenerAdapter() {
                        override fun onAnimationEnd(animation: Animator) {
                            runCatching { splashProvider.remove() }
                            splashSettledNonce.intValue += 1
                        }
                    })
                }
                fadeOut.start()
            }.onFailure {
                runCatching { splashProvider.remove() }
                splashSettledNonce.intValue += 1
            }
        }

        configureAppCheck(this, intent)

        val initialIsNight = TimeOfDayPhase.fromHour(
            Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        ) == TimeOfDayPhase.NIGHT
        val initialBarStyle = if (initialIsNight) {
            SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        } else {
            SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
        }
        enableEdgeToEdge(
            statusBarStyle = initialBarStyle,
            navigationBarStyle = initialBarStyle
        )

        setContent {
            LumiTheme {
                LumiApp(
                    splashSettledNonce = splashSettledNonce.intValue,
                    onFirstFrameComposed = { firstFrameComposed = true }
                )
            }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        val handled = super.onKeyDown(keyCode, event)
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            val audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            val muted = audioManager?.let { isMediaVolumeZero(it) } ?: false
            HardwareEventBus.notifyVolumeKey(
                isVolumeDown = keyCode == KeyEvent.KEYCODE_VOLUME_DOWN,
                isVolumeZero = muted
            )
        }
        return handled
    }
}

@Composable
fun LumiApp(
    splashSettledNonce: Int = 0,
    onFirstFrameComposed: () -> Unit = {}
) {
    SideEffect {
        onFirstFrameComposed()
    }

    val context = LocalContext.current
    var currentHour by remember { mutableIntStateOf(Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) }
    var lunarPhase by remember { mutableStateOf(computeLunarPhase()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000L)
            currentHour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            lunarPhase = computeLunarPhase()
        }
    }
    val rootTimePhase = remember(currentHour) { TimeOfDayPhase.fromHour(currentHour) }

    val firebaseInitialized = remember(context) {
        runCatching { FirebaseApp.getApps(context).isNotEmpty() }.getOrDefault(false)
    }

    if (!firebaseInitialized) {
        ProvideSanctuaryAtmosphere(
            timePhase = rootTimePhase,
            isNapping = false,
            auraColor = AuraColor.MOONBEAM,
            splashSettledNonce = splashSettledNonce
        ) {
            FirebaseConfigMissingScreen(
                timePhase = rootTimePhase,
                lunarPhase = lunarPhase
            )
        }
        return
    }

    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val auth = Firebase.auth
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    var checkingAutoSignIn by remember { mutableStateOf(auth.currentUser == null) }

    // Transition orchestration:
    // - Signed-in launch: sky-only backdrop -> 480ms Sanctuary fade-in -> backdrop completely unmounts (zero double Lumi!)
    // - Manual sign-in: logo & capsule dissolve like mist (550ms) -> 480ms Sanctuary fade-in -> backdrop & Auth unmount
    var sanctuaryReady by remember { mutableStateOf(false) }
    var sanctuaryFadeComplete by remember { mutableStateOf(false) }
    var cameFromAuthScreen by remember { mutableStateOf(false) }
    var authMistElapsed by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        if (auth.currentUser == null) {
            attemptAutoSignIn(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = { checkingAutoSignIn = false },
                onUnauthenticated = { checkingAutoSignIn = false },
                scope = scope
            )
        } else {
            checkingAutoSignIn = false
        }
    }

    val user = currentUser

    LaunchedEffect(user?.uid, checkingAutoSignIn) {
        if (user == null) {
            sanctuaryReady = false
            sanctuaryFadeComplete = false
            authMistElapsed = true
            if (!checkingAutoSignIn) {
                cameFromAuthScreen = true
            }
        } else if (cameFromAuthScreen) {
            authMistElapsed = false
            delay(430L)
            authMistElapsed = true
        } else {
            authMistElapsed = true
        }
    }

    val showSanctuary = user != null && sanctuaryReady && (!cameFromAuthScreen || authMistElapsed)
    val sanctuaryAlpha by animateFloatAsState(
        targetValue = if (showSanctuary) 1f else 0f,
        animationSpec = tween(durationMillis = 480),
        label = "sanctuarySeamlessReveal"
    )

    LaunchedEffect(showSanctuary, sanctuaryAlpha) {
        if (showSanctuary && sanctuaryAlpha >= 0.995f) {
            sanctuaryFadeComplete = true
            cameFromAuthScreen = false
        }
    }

    ProvideSanctuaryAtmosphere(
        timePhase = rootTimePhase,
        isNapping = false,
        auraColor = AuraColor.MOONBEAM,
        splashSettledNonce = splashSettledNonce,
        // Hand over system bar control cleanly to SanctuaryScreen once visible
        syncSystemBars = !showSanctuary
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(DeepIndigoWindowBase)
        ) {
            // Layer 1: Pure sky-only circadian backdrop (no central Lumi!).
            // Unmounted immediately once Sanctuary fade-in finishes to avoid background overdraw.
            if (!sanctuaryFadeComplete) {
                CircadianSkyBackdrop(
                    timePhase = rootTimePhase,
                    auraColor = AuraColor.MOONBEAM,
                    lunarPhase = lunarPhase,
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Layer 2: Minimal frameless sign-in screen (preview Lumi shown ONLY when unauthenticated
            // or during its brief 550ms mist-exit after manual sign-in). Unmounted once Sanctuary is live.
            val mountAuthLayer = (!checkingAutoSignIn && user == null) ||
                (cameFromAuthScreen && !sanctuaryFadeComplete)
            if (mountAuthLayer) {
                AuthScreen(
                    timePhase = rootTimePhase,
                    lunarPhase = lunarPhase,
                    showChrome = user == null,
                    onAuthSuccess = { checkingAutoSignIn = false },
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Layer 3: Main Sanctuary terrarium (mounts silently while loading, then crossfades in over 480ms)
            if (user != null) {
                val uid = user.uid
                key(uid) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = sanctuaryAlpha }
                    ) {
                        SanctuaryScreen(
                            currentUserId = uid,
                            userEmail = user.email,
                            onSignedOut = { checkingAutoSignIn = false },
                            splashSettledNonce = splashSettledNonce,
                            onContentReadyChanged = { ready -> sanctuaryReady = ready }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FirebaseConfigMissingScreen(
    timePhase: TimeOfDayPhase,
    lunarPhase: com.example.sensory.LunarPhaseInfo
) {
    val atmo = LocalSanctuaryAtmosphere.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DeepIndigoWindowBase)
            .testTag("firebase_config_missing_screen")
    ) {
        CircadianSkyBackdrop(
            timePhase = timePhase,
            auraColor = AuraColor.MOONBEAM,
            lunarPhase = lunarPhase,
            modifier = Modifier.fillMaxSize()
        )

        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .navigationBarsPadding()
                .padding(horizontal = 32.dp)
                .widthIn(max = 420.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = stringResource(R.string.firebase_missing_title),
                style = MaterialTheme.typography.titleMedium,
                color = atmo.textPrimary,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(14.dp))
            Box(
                modifier = Modifier
                    .width(48.dp)
                    .height(0.75.dp)
                    .background(atmo.divider)
            )
            Spacer(Modifier.height(14.dp))
            Text(
                text = stringResource(R.string.firebase_missing_body),
                style = MaterialTheme.typography.bodyMedium,
                color = atmo.textSecondary,
                textAlign = TextAlign.Center
            )
        }
    }
}
