package com.example.ambient

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.Rect
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityWindowInfo
import androidx.core.content.ContextCompat
import com.example.data.AmbientSnapshotCache
import com.example.data.PeekPreferencesCache
import java.lang.ref.WeakReference
import java.util.Calendar
import kotlin.random.Random

/**
 * Purely event-driven AccessibilityService enabling Lumi to occasionally peek
 * silently from the left/right screen edge over user-whitelisted apps or the
 * notification shade. Never polls, never reads text/inputs, never plays audio.
 */
class LumiPeekAccessibilityService : AccessibilityService() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var windowManager: WindowManager? = null
    private var activeOverlayView: LumiPeekOverlayView? = null
    private var activeOverlayParams: WindowManager.LayoutParams? = null
    private var activePeekIsShade = false
    private var currentForegroundPackage: String = ""
    private var isNotificationShadeOpen = false

    private var pendingAppPeekRunnable: Runnable? = null
    private var pendingShadePeekRunnable: Runnable? = null
    private var screenOffReceiverRegistered = false

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                cancelPendingPeeks()
                isNotificationShadeOpen = false
                postRemoveOverlaySafely()
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        activeInstance = WeakReference(this)
        if (!screenOffReceiverRegistered) {
            runCatching {
                ContextCompat.registerReceiver(
                    this,
                    screenOffReceiver,
                    IntentFilter(Intent.ACTION_SCREEN_OFF),
                    ContextCompat.RECEIVER_NOT_EXPORTED
                )
                screenOffReceiverRegistered = true
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString().orEmpty()
        if (pkg.isEmpty()) return

        // Always hide immediately if screen is locked, off, or IME keyboard appeared
        if (!isScreenInteractive() || isKeyguardLocked()) {
            cancelPendingPeeks()
            isNotificationShadeOpen = false
            postRemoveOverlaySafely()
            return
        }

        if (isImeVisible()) {
            cancelPendingPeeks()
            activeOverlayView?.triggerEscape()
            return
        }

        if (pkg == SYSTEM_UI_PACKAGE) {
            if (isNotificationShadeEvent(event)) {
                val risingEdge = !isNotificationShadeOpen
                isNotificationShadeOpen = true
                cancelPendingAppPeek()
                if (risingEdge) {
                    maybeScheduleNotificationShadePeek()
                }
            }
            return
        }

        // User left the notification shade to a regular window
        if (isNotificationShadeOpen) {
            isNotificationShadeOpen = false
            cancelPendingShadePeek()
            if (activePeekIsShade) {
                activeOverlayView?.triggerEscape()
            }
        }

        if (pkg == currentForegroundPackage) return
        currentForegroundPackage = pkg
        cancelPendingAppPeek()

        // Never peek over Lumi's own app (unless explicitly triggered via test button)
        if (pkg == packageName) return

        val allowed = PeekPreferencesCache.readAllowedPackages(this)
        if (pkg !in allowed) return
        if (!PeekPreferencesCache.canTriggerAppPeek(this)) return

        // Wait a natural 5-15 second random delay before re-checking foreground & peeking
        val delayMs = Random.nextLong(APP_PEEK_DELAY_MIN_MS, APP_PEEK_DELAY_MAX_MS + 1L)
        val runnable = Runnable {
            pendingAppPeekRunnable = null
            if (currentForegroundPackage != pkg) return@Runnable
            if (pkg !in PeekPreferencesCache.readAllowedPackages(this)) return@Runnable
            if (activeOverlayView != null) return@Runnable
            if (!isEnvironmentSafeForPeek()) return@Runnable
            if (!PeekPreferencesCache.canTriggerAppPeek(this)) return@Runnable

            val nextCooldownMs = Random.nextLong(APP_COOLDOWN_MIN_MS, APP_COOLDOWN_MAX_MS + 1L)
            PeekPreferencesCache.recordAppPeekTriggered(this, nextCooldownMs)
            val (isCharging, batteryPercent) = readCurrentBatteryStatus()
            val style = resolveAppPeekStyle(
                hourOfDay = Calendar.getInstance().get(Calendar.HOUR_OF_DAY),
                isCharging = isCharging,
                batteryPercent = batteryPercent
            )
            showPeekOverlay(
                style = style,
                isShadePeek = false
            )
        }
        pendingAppPeekRunnable = runnable
        mainHandler.postDelayed(runnable, delayMs)
    }

    override fun onInterrupt() {
        cancelPendingPeeks()
        postRemoveOverlaySafely()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (newConfig.orientation != Configuration.ORIENTATION_PORTRAIT) {
            cancelPendingPeeks()
            postRemoveOverlaySafely()
        }
    }

    override fun onUnbind(intent: Intent?): Boolean {
        cleanupAll()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        cleanupAll()
        super.onDestroy()
    }

    private fun cleanupAll() {
        cancelPendingPeeks()
        if (Looper.myLooper() == Looper.getMainLooper()) {
            removeOverlaySafelyNow()
        } else {
            postRemoveOverlaySafely()
        }
        if (screenOffReceiverRegistered) {
            runCatching { unregisterReceiver(screenOffReceiver) }
            screenOffReceiverRegistered = false
        }
        if (activeInstance?.get() === this) {
            activeInstance = null
        }
    }

    private fun maybeScheduleNotificationShadePeek() {
        if (!PeekPreferencesCache.isNotificationPeekEnabled(this)) return
        if (activeOverlayView != null) return
        if (!isEnvironmentSafeForPeek(checkFullscreen = false)) return
        if (!PeekPreferencesCache.canTriggerShadePeekToday(this, maxPerDay = SHADE_MAX_PER_DAY)) return
        if (Random.nextInt(SHADE_CHANCE_DENOMINATOR) != 0) return

        cancelPendingShadePeek()
        val runnable = Runnable {
            pendingShadePeekRunnable = null
            if (!isNotificationShadeOpen) return@Runnable
            if (activeOverlayView != null) return@Runnable
            if (!isEnvironmentSafeForPeek(checkFullscreen = false)) return@Runnable

            PeekPreferencesCache.recordShadePeekTriggered(this)
            val (isCharging, batteryPercent) = readCurrentBatteryStatus()
            val preferred = resolveAppPeekStyle(
                hourOfDay = Calendar.getInstance().get(Calendar.HOUR_OF_DAY),
                isCharging = isCharging,
                batteryPercent = batteryPercent
            )
            val style = if (preferred == PeekStyle.SHADE_SLEEPY) {
                PeekStyle.SHADE_SLEEPY
            } else if (Random.nextBoolean()) {
                PeekStyle.CURIOUS_EDGE
            } else {
                PeekStyle.SHADE_SLEEPY
            }
            showPeekOverlay(
                style = style,
                isShadePeek = true
            )
        }
        pendingShadePeekRunnable = runnable
        mainHandler.postDelayed(runnable, 320L)
    }

    internal fun showTestPeek(): Boolean {
        if (!isScreenInteractive() || isKeyguardLocked()) return false
        mainHandler.post {
            cancelPendingPeeks()
            removeOverlaySafelyNow()
            showPeekOverlay(
                style = PeekStyle.CURIOUS_EDGE,
                isShadePeek = false,
                isTestPeek = true
            )
        }
        return true
    }

    private fun showPeekOverlay(
        style: PeekStyle,
        isShadePeek: Boolean,
        isTestPeek: Boolean = false
    ) {
        val wm = windowManager ?: return
        if (activeOverlayView != null) return

        val dm = resources.displayMetrics
        val density = dm.density
        // Tightened transparent margin keeping outer aura glow & top charms unclipped while minimizing touch footprint
        val overlayW = (86f * density).toInt()
        val overlayH = (122f * density).toInt()

        // Safe Y band: 20% to 45% from top of screen (clear of back gestures & thumb scrolling)
        val screenH = dm.heightPixels.coerceAtLeast(overlayH * 2)
        val minY = (screenH * 0.20f).toInt()
        val maxY = (screenH * 0.45f).toInt().coerceAtLeast(minY + 1)
        val posY = Random.nextInt(minY, maxY + 1)

        val edge = if (Random.nextBoolean()) PeekEdge.RIGHT else PeekEdge.LEFT
        val gravity = Gravity.TOP or if (edge == PeekEdge.LEFT) Gravity.LEFT else Gravity.RIGHT

        val params = WindowManager.LayoutParams(
            overlayW,
            overlayH,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            this.gravity = gravity
            this.x = 0
            this.y = posY
        }

        val snapshot = AmbientSnapshotCache.read(this)
        val hapticsEnabled = PeekPreferencesCache.isHapticsEnabled(this)

        val view = LumiPeekOverlayView(
            context = this,
            snapshot = snapshot,
            edge = edge,
            style = style,
            hapticsEnabled = hapticsEnabled,
            isMannerMode = !isTestPeek && isDeviceInMannerMode(),
            onEyeContact = {
                if (!isTestPeek) {
                    PeekPreferencesCache.recordPeekEyeContact(this)
                }
            },
            onTouchableChanged = { touchable ->
                updateOverlayTouchability(touchable)
            },
            onFinished = { postRemoveOverlaySafely() }
        )

        val attached = runCatching {
            wm.addView(view, params)
            true
        }.getOrDefault(false)

        if (attached) {
            activeOverlayView = view
            activeOverlayParams = params
            activePeekIsShade = isShadePeek
        }
    }

    private fun updateOverlayTouchability(touchable: Boolean) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { updateOverlayTouchability(touchable) }
            return
        }
        val view = activeOverlayView ?: return
        val params = activeOverlayParams ?: return
        if (!view.isAttachedToWindow) return
        val desiredFlags = if (touchable) {
            params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        } else {
            params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        }
        if (desiredFlags != params.flags) {
            params.flags = desiredFlags
            runCatching { windowManager?.updateViewLayout(view, params) }
        }
    }

    private fun readCurrentBatteryStatus(): Pair<Boolean, Int> {
        val intent = runCatching {
            registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull() ?: return false to 85
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL ||
            plugged > 0
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        val percent = if (level >= 0 && scale > 0) {
            ((level * 100f) / scale.toFloat()).toInt().coerceIn(0, 100)
        } else {
            85
        }
        return isCharging to percent
    }

    private fun isDeviceInMannerMode(): Boolean {
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
        return runCatching {
            val ringer = audioManager.ringerMode
            ringer == AudioManager.RINGER_MODE_SILENT || ringer == AudioManager.RINGER_MODE_VIBRATE
        }.getOrDefault(false)
    }

    private fun postRemoveOverlaySafely() {
        mainHandler.post { removeOverlaySafelyNow() }
    }

    private fun removeOverlaySafelyNow() {
        val view = activeOverlayView ?: return
        activeOverlayView = null
        activeOverlayParams = null
        activePeekIsShade = false
        view.stopAnimation()
        if (view.isAttachedToWindow) {
            runCatching {
                windowManager?.removeView(view)
            }
        }
    }

    private fun cancelPendingPeeks() {
        cancelPendingAppPeek()
        cancelPendingShadePeek()
    }

    private fun cancelPendingAppPeek() {
        pendingAppPeekRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingAppPeekRunnable = null
    }

    private fun cancelPendingShadePeek() {
        pendingShadePeekRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingShadePeekRunnable = null
    }

    private fun isEnvironmentSafeForPeek(checkFullscreen: Boolean = true): Boolean {
        if (!isScreenInteractive()) return false
        if (isKeyguardLocked()) return false
        if (resources.configuration.orientation != Configuration.ORIENTATION_PORTRAIT) return false
        if (isImeVisible()) return false
        if (checkFullscreen && isFullscreenImmersive()) return false
        return true
    }

    private fun isScreenInteractive(): Boolean {
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
        return pm.isInteractive
    }

    private fun isKeyguardLocked(): Boolean {
        val km = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager ?: return false
        return km.isKeyguardLocked
    }

    private fun isImeVisible(): Boolean {
        val currentWindows = runCatching { windows }.getOrNull().orEmpty()
        return currentWindows.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
    }

    private fun isFullscreenImmersive(): Boolean {
        val currentWindows = runCatching { windows }.getOrNull().orEmpty()
        if (currentWindows.isEmpty()) return false
        val hasSystemBarWindow = currentWindows.any { it.type == AccessibilityWindowInfo.TYPE_SYSTEM }
        if (hasSystemBarWindow) return false
        val displayH = resources.displayMetrics.heightPixels
        val rect = Rect()
        return currentWindows.any { win ->
            if (win.type == AccessibilityWindowInfo.TYPE_APPLICATION) {
                win.getBoundsInScreen(rect)
                rect.top <= 0 && rect.bottom >= displayH - 12
            } else {
                false
            }
        }
    }

    private fun isNotificationShadeEvent(event: AccessibilityEvent): Boolean {
        if (isKeyguardLocked()) return false
        val className = event.className?.toString()?.lowercase().orEmpty()
        if (EXCLUDED_SYSTEM_UI_KEYWORDS.any { className.contains(it) }) {
            return false
        }
        if (SHADE_CLASS_KEYWORDS.any { className.contains(it) }) {
            return true
        }
        val desc = event.contentDescription?.toString()?.lowercase().orEmpty()
        if (SHADE_DESC_KEYWORDS.any { desc.contains(it) }) {
            return true
        }
        return false
    }

    companion object {
        private const val SYSTEM_UI_PACKAGE = "com.android.systemui"
        private const val APP_PEEK_DELAY_MIN_MS = 5_000L
        private const val APP_PEEK_DELAY_MAX_MS = 15_000L
        private const val APP_COOLDOWN_MIN_MS = 20L * 60_000L
        private const val APP_COOLDOWN_MAX_MS = 40L * 60_000L
        private const val SHADE_MAX_PER_DAY = 2
        private const val SHADE_CHANCE_DENOMINATOR = 15

        private val EXCLUDED_SYSTEM_UI_KEYWORDS = listOf(
            "volume",
            "recent",
            "overview",
            "task",
            "keyguard",
            "bouncer",
            "pip",
            "screenshot",
            "power",
            "globalactions",
            "biometric",
            "toast",
            "dialog"
        )

        private val SHADE_CLASS_KEYWORDS = listOf(
            "notificationshade",
            "notificationpanel",
            "quicksettings",
            "shade",
            "statusbar",
            "panelview"
        )

        private val SHADE_DESC_KEYWORDS = listOf(
            "notification",
            "quick settings",
            "通知",
            "クイック設定"
        )

        @Volatile
        private var activeInstance: WeakReference<LumiPeekAccessibilityService>? = null

        fun isServiceEnabled(context: Context): Boolean {
            if (activeInstance?.get() != null) return true
            val expectedComponent = ComponentName(context, LumiPeekAccessibilityService::class.java)
            val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
            val enabledList = runCatching {
                am?.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            }.getOrNull().orEmpty()
            if (enabledList.any { info ->
                    val si = info.resolveInfo?.serviceInfo
                    si != null &&
                        si.packageName == expectedComponent.packageName &&
                        si.name == expectedComponent.className
                }
            ) {
                return true
            }
            val enabledSetting = runCatching {
                Settings.Secure.getString(
                    context.contentResolver,
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
                )
            }.getOrNull().orEmpty()
            val fullName = expectedComponent.flattenToString()
            val shortName = expectedComponent.flattenToShortString()
            return enabledSetting.split(':').any { entry ->
                entry.equals(fullName, ignoreCase = true) || entry.equals(shortName, ignoreCase = true)
            }
        }

        fun triggerTestPeek(): Boolean {
            return activeInstance?.get()?.showTestPeek() == true
        }
    }
}
