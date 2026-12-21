package com.example.ui.sanctuary

import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.AuraColor
import com.example.data.KeepsakeEntry
import com.example.ui.creature.drawKeepsakeFragment
import com.example.ui.theme.LocalSanctuaryAtmosphere
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.hypot

/**
 * Ultra-minimal bottom-right corner luminous dot trigger and floating line-art tool strip.
 * Deliberately positioned in the bottom-right corner so it never collides with bottom-center
 * charging port interactions (CHARGING_SIP). Uses zero frosted cards, zero 1px boxes, and zero badges.
 */
@Composable
fun TerrariumBottomRightToolDock(
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    lampActive: Boolean,
    isListeningVoice: Boolean,
    onToggleLamp: () -> Unit,
    onToggleVoiceListen: () -> Unit,
    onOpenKeepsakeShelf: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val atmo = LocalSanctuaryAtmosphere.current
    val lineColor = atmo.textPrimary.copy(alpha = if (atmo.isDark) 0.78f else 0.64f)
    val warmLampColor = Color(0xFFFFCF7D)

    val pulseTransition = rememberInfiniteTransition(label = "terrariumDotPulse")
    val dotPulse by pulseTransition.animateFloat(
        initialValue = 0.55f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(2400),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dotPulseAlpha"
    )
    val listenPulse by pulseTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(950),
            repeatMode = RepeatMode.Reverse
        ),
        label = "listenPulse"
    )

    val dotCd = stringResource(R.string.terrarium_cd_dot_trigger)
    val lampCd = stringResource(R.string.terrarium_cd_lamp)
    val listenCd = stringResource(R.string.terrarium_cd_listen)
    val shelfCd = stringResource(R.string.terrarium_cd_shelf)
    val settingsCd = stringResource(R.string.terrarium_cd_settings)

    var upwardDragAccum by remember { mutableFloatStateOf(0f) }

    Row(
        modifier = modifier
            .navigationBarsPadding()
            .padding(end = 14.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn(tween(240)) + slideInHorizontally(tween(260)) { it / 3 },
            exit = fadeOut(tween(180)) + slideOutHorizontally(tween(200)) { it / 3 }
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // 1. Lamp (quiet light + gradual watercolor wash, zero digits)
                LineArtToolButton(
                    contentDescription = lampCd,
                    testTag = "terrarium_tool_lamp",
                    onClick = {
                        onToggleLamp()
                        onExpandedChange(false)
                    }
                ) {
                    val strokeColor = if (lampActive) warmLampColor else lineColor
                    if (lampActive) {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    warmLampColor.copy(alpha = 0.34f * dotPulse),
                                    Color.Transparent
                                ),
                                center = center,
                                radius = size.minDimension * 0.46f
                            ),
                            radius = size.minDimension * 0.46f,
                            center = center
                        )
                    }
                    drawLampLineIcon(strokeColor)
                }

                // 2. Listen (voice tone -> silent gesture + sound reaction)
                LineArtToolButton(
                    contentDescription = listenCd,
                    testTag = "terrarium_tool_listen",
                    onClick = {
                        onToggleVoiceListen()
                        onExpandedChange(false)
                    }
                ) {
                    val strokeColor = if (isListeningVoice) atmo.accent else lineColor
                    if (isListeningVoice) {
                        drawCircle(
                            color = atmo.accent.copy(alpha = 0.28f * listenPulse),
                            radius = size.minDimension * (0.28f + 0.14f * listenPulse),
                            center = center,
                            style = Stroke(width = 1.2f * density)
                        )
                    }
                    drawListenWaveLineIcon(strokeColor)
                }

                // 3. Keepsake Shelf (wordless quiet fragment shelf)
                LineArtToolButton(
                    contentDescription = shelfCd,
                    testTag = "terrarium_tool_shelf",
                    onClick = {
                        onExpandedChange(false)
                        onOpenKeepsakeShelf()
                    }
                ) {
                    drawKeepsakeShelfLineIcon(lineColor)
                }

                // 4. Quiet Settings (minimal 5-item settings)
                LineArtToolButton(
                    contentDescription = settingsCd,
                    testTag = "terrarium_tool_settings",
                    onClick = {
                        onExpandedChange(false)
                        onOpenSettings()
                    }
                ) {
                    drawMinimalSettingsLineIcon(lineColor)
                }
            }
        }

        // Bottom-right breathing light dot trigger (tap or gentle swipe up)
        Box(
            modifier = Modifier
                .size(48.dp)
                .testTag("terrarium_dot_trigger")
                .semantics { contentDescription = dotCd }
                .pointerInput(expanded) {
                    detectVerticalDragGestures(
                        onDragStart = { upwardDragAccum = 0f },
                        onVerticalDrag = { _, dragAmount ->
                            upwardDragAccum += dragAmount
                            if (!expanded && upwardDragAccum < -24f) {
                                onExpandedChange(true)
                                upwardDragAccum = 0f
                            } else if (expanded && upwardDragAccum > 24f) {
                                onExpandedChange(false)
                                upwardDragAccum = 0f
                            }
                        }
                    )
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = ripple(bounded = false, radius = 22.dp, color = lineColor),
                    role = Role.Button,
                    onClick = { onExpandedChange(!expanded) }
                ),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.size(26.dp)) {
                val glowColor = when {
                    isListeningVoice -> atmo.accent
                    lampActive -> warmLampColor
                    else -> lineColor
                }
                if (expanded) {
                    val r = 4.5f * density
                    drawLine(
                        color = lineColor.copy(alpha = 0.65f),
                        start = Offset(center.x - r, center.y - r),
                        end = Offset(center.x + r, center.y + r),
                        strokeWidth = 1.4f * density,
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = lineColor.copy(alpha = 0.65f),
                        start = Offset(center.x + r, center.y - r),
                        end = Offset(center.x - r, center.y + r),
                        strokeWidth = 1.4f * density,
                        cap = StrokeCap.Round
                    )
                } else {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                glowColor.copy(alpha = 0.32f * dotPulse),
                                Color.Transparent
                            ),
                            center = center,
                            radius = 12f * density
                        ),
                        radius = 12f * density,
                        center = center
                    )
                    drawCircle(
                        color = glowColor.copy(alpha = 0.48f + 0.36f * dotPulse),
                        radius = 3.4f * density,
                        center = center
                    )
                }
            }
        }
    }
}

@Composable
private fun LineArtToolButton(
    contentDescription: String,
    testTag: String,
    onClick: () -> Unit,
    onDrawIcon: DrawScope.() -> Unit
) {
    val atmo = LocalSanctuaryAtmosphere.current
    Box(
        modifier = Modifier
            .size(48.dp)
            .testTag(testTag)
            .semantics { this.contentDescription = contentDescription }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(
                    bounded = false,
                    radius = 22.dp,
                    color = atmo.textPrimary.copy(alpha = 0.35f)
                ),
                role = Role.Button,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(28.dp)) {
            if (size.width <= 1f || size.height <= 1f) return@Canvas
            onDrawIcon()
        }
    }
}

/**
 * Completely wordless keepsake shelf overlay.
 * - Zero titles, zero fragment names, zero counters, zero cards, zero 1px borders.
 * - When empty, displays ONLY serene open whitespace and the top-right close glyph.
 * - Each fragment renders procedurally with seed-unique craft & month-locked seasonal form,
 *   paired only with a tiny low-contrast MM.dd date. Tapping blooms soft light and rings its bell tone.
 */
private data class ShelfItemHitTarget(
    val itemKey: String,
    val entry: KeepsakeEntry,
    val normX: Float,
    val bounds: Rect
)

@Composable
fun SilentKeepsakeShelfOverlay(
    keepsakes: List<KeepsakeEntry>,
    localTimestamps: Map<String, Long>,
    onTapKeepsake: (KeepsakeEntry) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    hasError: Boolean = false,
    onRetry: () -> Unit = {},
    onTapKeepsakeSpatial: ((KeepsakeEntry, Float) -> Unit)? = null
) {
    val atmo = LocalSanctuaryAtmosphere.current
    val closeCd = stringResource(R.string.terrarium_cd_close)
    val itemCd = stringResource(R.string.terrarium_cd_keepsake_item)
    val lineColor = atmo.textPrimary.copy(alpha = if (atmo.isDark) 0.72f else 0.56f)
    val dateColor = atmo.textPrimary.copy(alpha = if (atmo.isDark) 0.42f else 0.38f)

    // Continuous gentle breathing clock while shelf is visible + per-item tap glow timestamps
    var shelfTimeSec by remember { mutableFloatStateOf(0f) }
    val tapGlowStartSec = remember { mutableStateMapOf<String, Float>() }
    val fallbackNowMillis = remember { System.currentTimeMillis() }
    val dateFormatter = remember { SimpleDateFormat("MM.dd", Locale.US) }

    LaunchedEffect(keepsakes.isNotEmpty()) {
        if (keepsakes.isEmpty()) return@LaunchedEffect
        var lastNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                val dt = if (lastNanos == 0L) 0.016f
                else ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                lastNanos = frameNanos
                shelfTimeSec += dt
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(atmo.sheetBackdrop.copy(alpha = 0.94f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {} // swallow clicks through to terrarium canvas
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 18.dp)
    ) {
        if (keepsakes.isNotEmpty()) {
            val gridState = rememberLazyGridState()
            val glissandoController = remember { KeepsakeShelfGlissandoController() }
            val itemBoundsMap = remember { mutableMapOf<String, ShelfItemHitTarget>() }
            var containerCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
            val latestShelfTimeSec by rememberUpdatedState(shelfTimeSec)
            val latestOnTap by rememberUpdatedState(onTapKeepsake)
            val latestOnTapSpatial by rememberUpdatedState(onTapKeepsakeSpatial)

            val triggerHit: (ShelfItemHitTarget) -> Unit = { target ->
                tapGlowStartSec[target.itemKey] = latestShelfTimeSec
                val spatialCb = latestOnTapSpatial
                if (spatialCb != null) {
                    spatialCb(target.entry, target.normX)
                } else {
                    latestOnTap(target.entry)
                }
            }

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 680.dp)
                    .align(Alignment.Center)
                    .onGloballyPositioned { containerCoords = it }
                    .pointerInput(keepsakes) {
                        val touchSlop = viewConfiguration.touchSlop
                        awaitEachGesture {
                            val down = awaitFirstDown(
                                requireUnconsumed = false,
                                pass = PointerEventPass.Initial
                            )
                            val downPos = down.position
                            var modeLocked = false
                            var glissandoActive = false
                            glissandoController.resetPointer()

                            fun findHit(pos: Offset): ShelfItemHitTarget? {
                                for (target in itemBoundsMap.values) {
                                    if (target.bounds.contains(pos)) return target
                                }
                                return null
                            }

                            while (true) {
                                val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                                val change = event.changes.firstOrNull { it.id == down.id }
                                    ?: event.changes.firstOrNull()
                                    ?: break
                                if (change.changedToUpIgnoreConsumed() || !change.pressed) {
                                    if (glissandoActive) {
                                        change.consume()
                                    }
                                    glissandoController.resetPointer()
                                    break
                                }

                                val pt = change.position
                                if (!modeLocked) {
                                    val dx = pt.x - downPos.x
                                    val dy = pt.y - downPos.y
                                    if (hypot(dx, dy) > touchSlop) {
                                        modeLocked = true
                                        val canScroll = gridState.canScrollForward || gridState.canScrollBackward
                                        glissandoActive = shouldCaptureShelfGlissando(dx, dy, canScroll)
                                        if (glissandoActive) {
                                            val nowMs = SystemClock.uptimeMillis()
                                            findHit(downPos)?.let { startHit ->
                                                if (glissandoController.evaluateMove(startHit.itemKey, nowMs)) {
                                                    triggerHit(startHit)
                                                }
                                            }
                                            findHit(pt)?.let { currentHit ->
                                                if (glissandoController.evaluateMove(currentHit.itemKey, nowMs)) {
                                                    triggerHit(currentHit)
                                                }
                                            }
                                            change.consume()
                                        }
                                    }
                                } else if (glissandoActive) {
                                    change.consume()
                                    val hit = findHit(pt)
                                    val nowMs = SystemClock.uptimeMillis()
                                    if (glissandoController.evaluateMove(hit?.itemKey, nowMs) && hit != null) {
                                        triggerHit(hit)
                                    }
                                }
                            }
                        }
                    }
            ) {
                val columns = when {
                    maxWidth >= 820.dp -> 5
                    maxWidth >= 560.dp -> 4
                    else -> 3
                }
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Fixed(columns),
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("keepsake_shelf_grid"),
                    contentPadding = PaddingValues(top = 68.dp, bottom = 52.dp, start = 4.dp, end = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    verticalArrangement = Arrangement.spacedBy(26.dp)
                ) {
                    itemsIndexed(
                        items = keepsakes,
                        key = { _, entry ->
                            entry.id.ifBlank { "${entry.kind}_${entry.seed}_${entry.tonePitchIndex}" }
                        }
                    ) { index, entry ->
                        val itemKey = entry.id.ifBlank { "${entry.kind}_${entry.seed}_${entry.tonePitchIndex}" }
                        val resolvedMillis = entry.resolvedCollectedMillis(
                            localTimestamps[entry.id] ?: fallbackNowMillis
                        )
                        val dateLabel = remember(resolvedMillis) {
                            dateFormatter.format(Date(resolvedMillis))
                        }
                        val normX = ((index % columns) + 0.5f) / columns.toFloat()
                        DisposableEffect(itemKey) {
                            onDispose { itemBoundsMap.remove(itemKey) }
                        }
                        val tapStart = tapGlowStartSec[itemKey]
                        val glowBoost = if (tapStart != null) {
                            val age = (shelfTimeSec - tapStart).coerceAtLeast(0f)
                            val dur = 0.92f
                            if (age < dur) {
                                val rem = 1f - (age / dur)
                                rem * rem
                            } else {
                                0f
                            }
                        } else {
                            0f
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("keepsake_item_$itemKey")
                                .semantics { contentDescription = "$itemCd $dateLabel" }
                                .onGloballyPositioned { coords ->
                                    val parent = containerCoords
                                    if (parent != null && parent.isAttached && coords.isAttached) {
                                        itemBoundsMap[itemKey] = ShelfItemHitTarget(
                                            itemKey = itemKey,
                                            entry = entry,
                                            normX = normX,
                                            bounds = parent.localBoundingBoxOf(coords, clipBounds = false)
                                        )
                                    }
                                }
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null, // light bloom IS the visual feedback
                                    role = Role.Button,
                                    onClick = {
                                        tapGlowStartSec[itemKey] = shelfTimeSec
                                        if (onTapKeepsakeSpatial != null) {
                                            onTapKeepsakeSpatial(entry, normX)
                                        } else {
                                            onTapKeepsake(entry)
                                        }
                                    }
                                )
                                .padding(vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Canvas(modifier = Modifier.size(82.dp)) {
                                if (size.width <= 1f || size.height <= 1f) return@Canvas
                                drawKeepsakeFragment(
                                    kind = entry.resolvedKind(),
                                    seed = entry.seed,
                                    collectedMillis = resolvedMillis,
                                    center = center,
                                    baseRadius = size.minDimension * 0.27f,
                                    timeSec = shelfTimeSec,
                                    glowBoost = glowBoost,
                                    restingOnFloor = false
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = dateLabel,
                                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp),
                                color = dateColor
                            )
                        }
                    }
                }
            }
        } else if (hasError) {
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
                        .testTag("keepsake_shelf_retry")
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = ripple(
                                bounded = false,
                                radius = 36.dp,
                                color = atmo.textPrimary.copy(alpha = 0.18f)
                            ),
                            role = Role.Button,
                            onClick = onRetry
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

        MinimalCloseButton(
            contentDescription = closeCd,
            lineColor = lineColor,
            testTag = "keepsake_shelf_close",
            onClick = onClose,
            modifier = Modifier.align(Alignment.TopEnd)
        )
    }
}

/**
 * Quiet, card-less, border-less settings space containing strictly essentials:
 * Sound (volume & ambient soundscape), Haptics, Live Wallpaper, Companion Name, and Sign Out.
 */
@Composable
fun QuietSettingsOverlay(
    companionName: String,
    soundEnabled: Boolean,
    soundVolume: Float = 0.78f,
    ambientSoundEnabled: Boolean = true,
    isMutedByRingerMode: Boolean = false,
    hapticsEnabled: Boolean,
    realWeatherEnabled: Boolean = false,
    selectedAura: AuraColor = AuraColor.MOONBEAM,
    onToggleSound: () -> Unit,
    onSoundVolumeChange: (Float) -> Unit = {},
    onSoundVolumeChangeFinished: () -> Unit = {},
    onToggleAmbientSound: () -> Unit = {},
    onToggleHaptics: () -> Unit,
    onToggleRealWeather: () -> Unit = {},
    onOpenLiveWallpaperSetup: () -> Unit,
    onOpenPeekSettings: () -> Unit,
    onRenameCompanion: (String) -> Unit,
    onSelectAura: (AuraColor) -> Unit = {},
    onSignOut: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val atmo = LocalSanctuaryAtmosphere.current
    val closeCd = stringResource(R.string.terrarium_cd_close)
    val lineColor = atmo.textPrimary.copy(alpha = if (atmo.isDark) 0.76f else 0.62f)
    val hairline = atmo.divider.copy(alpha = if (atmo.isDark) 0.24f else 0.28f)

    var editingName by remember { mutableStateOf(false) }
    var draftName by remember { mutableStateOf(companionName) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(atmo.sheetBackdrop.copy(alpha = 0.95f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 24.dp, vertical = 18.dp)
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .widthIn(max = 420.dp)
                .verticalScroll(rememberScrollState())
                .padding(top = 52.dp, bottom = 24.dp, start = 14.dp, end = 14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // 1. Sound + Hairline Volume Control + Ambient Soundscape
            QuietToggleRow(
                label = stringResource(R.string.terrarium_setting_sound),
                checked = soundEnabled,
                accentColor = atmo.accent,
                textColor = atmo.textPrimary,
                ringColor = lineColor,
                testTag = "setting_toggle_sound",
                onClick = onToggleSound
            )
            QuietVolumeSliderRow(
                label = stringResource(R.string.terrarium_setting_volume),
                contentDescriptionBase = stringResource(R.string.terrarium_setting_volume_cd),
                value = soundVolume,
                enabled = soundEnabled,
                accentColor = atmo.accent,
                textColor = atmo.textSecondary,
                trackColor = lineColor,
                onValueChange = onSoundVolumeChange,
                onValueChangeFinished = onSoundVolumeChangeFinished
            )
            QuietToggleRow(
                label = stringResource(R.string.terrarium_setting_ambient_sound),
                checked = ambientSoundEnabled,
                accentColor = atmo.accent,
                textColor = atmo.textSecondary,
                ringColor = lineColor,
                testTag = "setting_toggle_ambient_sound",
                enabled = soundEnabled,
                onClick = onToggleAmbientSound
            )
            if (soundEnabled && isMutedByRingerMode) {
                Text(
                    text = stringResource(R.string.terrarium_setting_ringer_muted_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = atmo.textMuted,
                    modifier = Modifier
                        .padding(bottom = 10.dp)
                        .testTag("setting_ringer_muted_hint")
                )
            }
            HairlineRule(hairline)

            // 2. Haptics
            QuietToggleRow(
                label = stringResource(R.string.terrarium_setting_haptics),
                checked = hapticsEnabled,
                accentColor = atmo.accent,
                textColor = atmo.textPrimary,
                ringColor = lineColor,
                testTag = "setting_toggle_haptics",
                onClick = onToggleHaptics
            )
            HairlineRule(hairline)

            // 3. Real-World Weather Sync (opt-in, default OFF)
            QuietToggleRow(
                label = stringResource(R.string.terrarium_setting_real_weather),
                checked = realWeatherEnabled,
                accentColor = atmo.accent,
                textColor = atmo.textPrimary,
                ringColor = lineColor,
                testTag = "setting_toggle_real_weather",
                onClick = onToggleRealWeather
            )
            HairlineRule(hairline)

            // 3. Live Wallpaper
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(58.dp)
                    .testTag("setting_live_wallpaper")
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(color = atmo.textPrimary.copy(alpha = 0.14f)),
                        role = Role.Button,
                        onClick = onOpenLiveWallpaperSetup
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.terrarium_setting_wallpaper),
                    style = MaterialTheme.typography.bodyLarge,
                    color = atmo.textPrimary
                )
                Canvas(modifier = Modifier.size(16.dp)) {
                    val path = Path().apply {
                        moveTo(size.width * 0.34f, size.height * 0.22f)
                        lineTo(size.width * 0.68f, size.height * 0.50f)
                        lineTo(size.width * 0.34f, size.height * 0.78f)
                    }
                    drawPath(
                        path = path,
                        color = lineColor,
                        style = Stroke(width = 1.4f * density, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }
            }
            HairlineRule(hairline)

            // 4. Out-of-App Peek Settings
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(58.dp)
                    .testTag("setting_peek")
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(color = atmo.textPrimary.copy(alpha = 0.14f)),
                        role = Role.Button,
                        onClick = onOpenPeekSettings
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.terrarium_setting_peek),
                    style = MaterialTheme.typography.bodyLarge,
                    color = atmo.textPrimary
                )
                Canvas(modifier = Modifier.size(16.dp)) {
                    val path = Path().apply {
                        moveTo(size.width * 0.34f, size.height * 0.22f)
                        lineTo(size.width * 0.68f, size.height * 0.50f)
                        lineTo(size.width * 0.34f, size.height * 0.78f)
                    }
                    drawPath(
                        path = path,
                        color = lineColor,
                        style = Stroke(width = 1.4f * density, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }
            }
            HairlineRule(hairline)

            // 4. Companion Name
            if (!editingName) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(58.dp)
                        .testTag("setting_rename")
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = ripple(color = atmo.textPrimary.copy(alpha = 0.14f)),
                            role = Role.Button,
                            onClick = {
                                draftName = companionName
                                editingName = true
                            }
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.terrarium_setting_name),
                        style = MaterialTheme.typography.bodyLarge,
                        color = atmo.textPrimary
                    )
                    Text(
                        text = companionName,
                        style = MaterialTheme.typography.bodyMedium,
                        color = atmo.textSecondary
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp)
                ) {
                    Text(
                        text = stringResource(R.string.terrarium_setting_name),
                        style = MaterialTheme.typography.labelMedium,
                        color = atmo.textMuted
                    )
                    Spacer(Modifier.height(10.dp))
                    BasicTextField(
                        value = draftName,
                        onValueChange = { if (it.length <= 16) draftName = it },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = atmo.textPrimary),
                        cursorBrush = SolidColor(atmo.accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                val cleaned = draftName.trim()
                                if (cleaned.isNotEmpty()) {
                                    onRenameCompanion(cleaned)
                                }
                                editingName = false
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("setting_name_input")
                            .padding(vertical = 6.dp)
                    )
                    HairlineRule(atmo.accent.copy(alpha = 0.55f))
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .height(48.dp)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = ripple(bounded = false, radius = 28.dp),
                                    onClick = { editingName = false }
                                )
                                .padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(R.string.terrarium_setting_cancel),
                                style = MaterialTheme.typography.bodyMedium,
                                color = atmo.textMuted
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("setting_name_save")
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = ripple(bounded = false, radius = 28.dp),
                                    onClick = {
                                        val cleaned = draftName.trim()
                                        if (cleaned.isNotEmpty()) {
                                            onRenameCompanion(cleaned)
                                        }
                                        editingName = false
                                    }
                                )
                                .padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(R.string.terrarium_setting_save),
                                style = MaterialTheme.typography.bodyMedium,
                                color = atmo.accent
                            )
                        }
                    }
                }
            }
            HairlineRule(hairline)

            // 4b. Aura Color (quiet, card-less luminous dots)
            QuietAuraColorRow(
                label = stringResource(R.string.terrarium_setting_aura),
                selectedAura = selectedAura,
                textColor = atmo.textPrimary,
                ringColor = lineColor,
                onSelectAura = onSelectAura
            )
            HairlineRule(hairline)

            Spacer(Modifier.height(44.dp))

            // 5. Sign Out (quiet minimal text action)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("setting_sign_out")
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(color = atmo.textMuted.copy(alpha = 0.16f)),
                        role = Role.Button,
                        onClick = onSignOut
                    ),
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    text = stringResource(R.string.terrarium_setting_sign_out),
                    style = MaterialTheme.typography.bodyMedium,
                    color = atmo.textMuted
                )
            }
        }

        MinimalCloseButton(
            contentDescription = closeCd,
            lineColor = lineColor,
            testTag = "quiet_settings_close",
            onClick = onClose,
            modifier = Modifier.align(Alignment.TopEnd)
        )
    }
}

@Composable
private fun QuietAuraColorRow(
    label: String,
    selectedAura: AuraColor,
    textColor: Color,
    ringColor: Color,
    onSelectAura: (AuraColor) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(58.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = textColor
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AuraColor.entries.forEach { auraOption ->
                val isSelected = auraOption == selectedAura
                val optionCd = stringResource(auraOption.labelRes)
                Box(
                    modifier = Modifier
                        .size(width = 42.dp, height = 48.dp)
                        .testTag("setting_aura_${auraOption.name}")
                        .semantics { contentDescription = optionCd }
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = ripple(bounded = false, radius = 21.dp, color = auraOption.haloGlow.copy(alpha = 0.28f)),
                            role = Role.RadioButton,
                            onClick = { onSelectAura(auraOption) }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.size(26.dp)) {
                        if (isSelected) {
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(auraOption.haloGlow.copy(alpha = 0.36f), Color.Transparent),
                                    center = center,
                                    radius = 12.dp.toPx()
                                ),
                                radius = 12.dp.toPx(),
                                center = center
                            )
                            drawCircle(
                                color = auraOption.bodyCore,
                                radius = 6.2.dp.toPx(),
                                center = center
                            )
                            drawCircle(
                                color = ringColor.copy(alpha = 0.72f),
                                radius = 9.2.dp.toPx(),
                                center = center,
                                style = Stroke(width = 1.2.dp.toPx())
                            )
                        } else {
                            drawCircle(
                                color = auraOption.bodyCore.copy(alpha = 0.78f),
                                radius = 5.4.dp.toPx(),
                                center = center
                            )
                            drawCircle(
                                color = auraOption.bodyEdge.copy(alpha = 0.55f),
                                radius = 5.4.dp.toPx(),
                                center = center,
                                style = Stroke(width = 1.0.dp.toPx())
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuietToggleRow(
    label: String,
    checked: Boolean,
    accentColor: Color,
    textColor: Color,
    ringColor: Color,
    testTag: String,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val alphaFactor = if (enabled) 1f else 0.36f
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(58.dp)
            .testTag(testTag)
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(color = textColor.copy(alpha = 0.14f)),
                role = Role.Switch,
                onClick = onClick
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = textColor.copy(alpha = textColor.alpha * alphaFactor)
        )
        Canvas(modifier = Modifier.size(22.dp)) {
            if (checked) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(accentColor.copy(alpha = 0.34f * alphaFactor), Color.Transparent),
                        center = center,
                        radius = 11f * density
                    ),
                    radius = 11f * density,
                    center = center
                )
                drawCircle(
                    color = accentColor.copy(alpha = accentColor.alpha * alphaFactor),
                    radius = 4.5f * density,
                    center = center
                )
            } else {
                drawCircle(
                    color = ringColor.copy(alpha = 0.65f * alphaFactor),
                    radius = 4.5f * density,
                    center = center,
                    style = Stroke(width = 1.3f * density)
                )
            }
        }
    }
}

@Composable
private fun QuietVolumeSliderRow(
    label: String,
    contentDescriptionBase: String,
    value: Float,
    enabled: Boolean,
    accentColor: Color,
    textColor: Color,
    trackColor: Color,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit
) {
    var isDragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(value.coerceIn(0f, 1f)) }
    LaunchedEffect(value, isDragging) {
        if (!isDragging) {
            dragValue = value.coerceIn(0f, 1f)
        }
    }

    val latestOnChange by rememberUpdatedState(onValueChange)
    val latestOnFinished by rememberUpdatedState(onValueChangeFinished)
    val displayValue = dragValue.coerceIn(0f, 1f)
    val percent = (displayValue * 100f).toInt()
    val alphaFactor = if (enabled) 1f else 0.36f

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .padding(bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = textColor.copy(alpha = textColor.alpha * alphaFactor)
        )

        Box(
            modifier = Modifier
                .width(172.dp)
                .height(48.dp)
                .testTag("setting_volume_slider")
                .semantics {
                    contentDescription = "$contentDescriptionBase $percent%"
                    progressBarRangeInfo = ProgressBarRangeInfo(displayValue, 0f..1f)
                }
                .pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    detectTapGestures { offset ->
                        val horizontalInset = 10.dp.toPx()
                        val usable = (size.width - horizontalInset * 2f).coerceAtLeast(1f)
                        val fraction = ((offset.x - horizontalInset) / usable).coerceIn(0f, 1f)
                        dragValue = fraction
                        latestOnChange(fraction)
                        latestOnFinished()
                    }
                }
                .pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragStart = { startOffset ->
                            isDragging = true
                            val horizontalInset = 10.dp.toPx()
                            val usable = (size.width - horizontalInset * 2f).coerceAtLeast(1f)
                            val fraction = ((startOffset.x - horizontalInset) / usable).coerceIn(0f, 1f)
                            dragValue = fraction
                            latestOnChange(fraction)
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            val horizontalInset = 10.dp.toPx()
                            val usable = (size.width - horizontalInset * 2f).coerceAtLeast(1f)
                            val fraction = ((change.position.x - horizontalInset) / usable).coerceIn(0f, 1f)
                            dragValue = fraction
                            latestOnChange(fraction)
                        },
                        onDragEnd = {
                            isDragging = false
                            latestOnFinished()
                        },
                        onDragCancel = {
                            if (isDragging) {
                                isDragging = false
                                latestOnFinished()
                            }
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val inset = 10f * density
                val startX = inset
                val endX = (size.width - inset).coerceAtLeast(startX + 1f)
                val cy = size.height * 0.5f
                val thumbX = startX + (endX - startX) * displayValue

                // Quiet hairline track
                drawLine(
                    color = trackColor.copy(alpha = 0.30f * alphaFactor),
                    start = Offset(startX, cy),
                    end = Offset(endX, cy),
                    strokeWidth = 1.4f * density,
                    cap = StrokeCap.Round
                )

                // Active luminous fill line
                if (displayValue > 0.01f) {
                    drawLine(
                        color = accentColor.copy(alpha = 0.86f * alphaFactor),
                        start = Offset(startX, cy),
                        end = Offset(thumbX, cy),
                        strokeWidth = 1.8f * density,
                        cap = StrokeCap.Round
                    )
                }

                // Soft luminous node matching QuietToggleRow
                if (enabled && displayValue > 0.01f) {
                    val haloRadius = (if (isDragging) 13.5f else 10.5f) * density
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(accentColor.copy(alpha = 0.34f), Color.Transparent),
                            center = Offset(thumbX, cy),
                            radius = haloRadius
                        ),
                        radius = haloRadius,
                        center = Offset(thumbX, cy)
                    )
                    drawCircle(
                        color = accentColor,
                        radius = (if (isDragging) 5.2f else 4.4f) * density,
                        center = Offset(thumbX, cy)
                    )
                } else {
                    drawCircle(
                        color = trackColor.copy(alpha = 0.65f * alphaFactor),
                        radius = 4.4f * density,
                        center = Offset(thumbX, cy),
                        style = Stroke(width = 1.3f * density)
                    )
                }
            }
        }
    }
}

@Composable
private fun HairlineRule(color: Color) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(0.6.dp)
            .background(color)
    )
}

@Composable
private fun MinimalCloseButton(
    contentDescription: String,
    lineColor: Color,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(48.dp)
            .testTag(testTag)
            .semantics { this.contentDescription = contentDescription }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = false, radius = 22.dp, color = lineColor),
                role = Role.Button,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(20.dp)) {
            val r = 5.8f * density
            drawLine(
                color = lineColor,
                start = Offset(center.x - r, center.y - r),
                end = Offset(center.x + r, center.y + r),
                strokeWidth = 1.4f * density,
                cap = StrokeCap.Round
            )
            drawLine(
                color = lineColor,
                start = Offset(center.x + r, center.y - r),
                end = Offset(center.x - r, center.y + r),
                strokeWidth = 1.4f * density,
                cap = StrokeCap.Round
            )
        }
    }
}

// ============================================================================
// Bespoke Ultra-Fine Line-Art Glyphs (1.35dp Stroke, Zero Fill Chrome)
// ============================================================================

private fun DrawScope.drawLampLineIcon(color: Color) {
    val sw = 1.35f * density
    val cx = size.width * 0.5f
    val cy = size.height * 0.5f
    val flame = Path().apply {
        moveTo(cx, cy - 7.5f * density)
        cubicTo(
            cx + 5.2f * density, cy - 2.0f * density,
            cx + 4.8f * density, cy + 4.2f * density,
            cx, cy + 5.0f * density
        )
        cubicTo(
            cx - 4.8f * density, cy + 4.2f * density,
            cx - 5.2f * density, cy - 2.0f * density,
            cx, cy - 7.5f * density
        )
        close()
    }
    drawPath(
        path = flame,
        color = color,
        style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
    // Quiet horizon baseline under the flame
    drawLine(
        color = color.copy(alpha = 0.7f),
        start = Offset(cx - 5.5f * density, cy + 8.0f * density),
        end = Offset(cx + 5.5f * density, cy + 8.0f * density),
        strokeWidth = sw,
        cap = StrokeCap.Round
    )
}

private fun DrawScope.drawListenWaveLineIcon(color: Color) {
    val sw = 1.35f * density
    val cx = size.width * 0.5f
    val cy = size.height * 0.5f
    val heights = floatArrayOf(3.2f, 6.8f, 4.4f)
    val offsets = floatArrayOf(-4.8f, 0f, 4.8f)
    for (i in heights.indices) {
        val x = cx + offsets[i] * density
        val h = heights[i] * density
        drawLine(
            color = color,
            start = Offset(x, cy - h),
            end = Offset(x, cy + h),
            strokeWidth = sw,
            cap = StrokeCap.Round
        )
    }
}

private fun DrawScope.drawKeepsakeShelfLineIcon(color: Color) {
    val sw = 1.35f * density
    val cx = size.width * 0.5f
    val cy = size.height * 0.5f
    // Minimal diamond pebble resting over a thin shelf line
    val pebble = Path().apply {
        moveTo(cx, cy - 6.8f * density)
        lineTo(cx + 4.8f * density, cy - 1.2f * density)
        lineTo(cx, cy + 3.2f * density)
        lineTo(cx - 4.8f * density, cy - 1.2f * density)
        close()
    }
    drawPath(
        path = pebble,
        color = color,
        style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
    drawLine(
        color = color.copy(alpha = 0.75f),
        start = Offset(cx - 7.0f * density, cy + 7.0f * density),
        end = Offset(cx + 7.0f * density, cy + 7.0f * density),
        strokeWidth = sw,
        cap = StrokeCap.Round
    )
}

private fun DrawScope.drawMinimalSettingsLineIcon(color: Color) {
    val sw = 1.35f * density
    val cx = size.width * 0.5f
    val cy = size.height * 0.5f
    val halfW = 7.0f * density
    // Two serene parallel slider hairlines with tiny hollow nodes
    val y1 = cy - 3.6f * density
    val y2 = cy + 3.6f * density
    drawLine(
        color = color,
        start = Offset(cx - halfW, y1),
        end = Offset(cx + halfW, y1),
        strokeWidth = sw,
        cap = StrokeCap.Round
    )
    drawLine(
        color = color,
        start = Offset(cx - halfW, y2),
        end = Offset(cx + halfW, y2),
        strokeWidth = sw,
        cap = StrokeCap.Round
    )
    drawRoundRect(
        color = color,
        topLeft = Offset(cx + 1.0f * density, y1 - 2.0f * density),
        size = Size(4.0f * density, 4.0f * density),
        cornerRadius = CornerRadius(2.0f * density, 2.0f * density)
    )
    drawRoundRect(
        color = color,
        topLeft = Offset(cx - 5.0f * density, y2 - 2.0f * density),
        size = Size(4.0f * density, 4.0f * density),
        cornerRadius = CornerRadius(2.0f * density, 2.0f * density)
    )
}
