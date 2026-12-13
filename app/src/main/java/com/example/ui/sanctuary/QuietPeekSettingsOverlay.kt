package com.example.ui.sanctuary

import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.ambient.LumiPeekAccessibilityService
import com.example.ui.theme.LocalSanctuaryAtmosphere
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private data class SelectablePeekApp(
    val packageName: String,
    val label: String
)

/**
 * Quiet, card-less, border-less sub-screen for configuring Lumi's out-of-app peeks:
 * Accessibility service status, notification shade toggle, manual app whitelist,
 * and an unobtrusive test peek row at the bottom.
 */
@Composable
fun QuietPeekSettingsOverlay(
    notificationPeekEnabled: Boolean,
    allowedPeekPackages: Set<String>,
    onToggleNotificationPeek: () -> Unit,
    onToggleAllowedPackage: (String) -> Unit,
    onBack: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val atmo = LocalSanctuaryAtmosphere.current
    val lineColor = atmo.textPrimary.copy(alpha = if (atmo.isDark) 0.76f else 0.62f)
    val hairline = atmo.divider.copy(alpha = if (atmo.isDark) 0.24f else 0.28f)
    val faintHairline = atmo.divider.copy(alpha = if (atmo.isDark) 0.14f else 0.16f)

    var serviceEnabled by remember {
        mutableStateOf(LumiPeekAccessibilityService.isServiceEnabled(context))
    }
    var appsLoaded by remember { mutableStateOf(false) }
    var installedApps by remember { mutableStateOf<List<SelectablePeekApp>>(emptyList()) }
    var showNeedsServiceHint by remember { mutableStateOf(false) }

    // Refresh AccessibilityService state immediately when returning from Android Settings
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                serviceEnabled = LumiPeekAccessibilityService.isServiceEnabled(context)
                if (serviceEnabled) {
                    showNeedsServiceHint = false
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(showNeedsServiceHint) {
        if (showNeedsServiceHint) {
            delay(2_800L)
            showNeedsServiceHint = false
        }
    }

    // Query launchable user apps via manifest <queries> MAIN/LAUNCHER intent (no QUERY_ALL_PACKAGES)
    LaunchedEffect(context) {
        val queried = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val resolved = runCatching {
                pm.queryIntentActivities(launcherIntent, 0)
            }.getOrDefault(emptyList())

            val seen = HashSet<String>()
            val list = ArrayList<SelectablePeekApp>(resolved.size)
            for (info in resolved) {
                val pkg = info.activityInfo?.packageName ?: continue
                if (pkg == context.packageName || !seen.add(pkg)) continue
                val label = runCatching { info.loadLabel(pm)?.toString() }.getOrNull()
                    ?.takeIf { it.isNotBlank() }
                    ?: pkg
                list.add(SelectablePeekApp(packageName = pkg, label = label))
            }
            list.sortWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
            list
        }
        installedApps = queried
        appsLoaded = true
    }

    val backCd = stringResource(R.string.peek_cd_back)
    val closeCd = stringResource(R.string.terrarium_cd_close)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(atmo.sheetBackdrop.copy(alpha = 0.96f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 18.dp)
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxSize()
                .widthIn(max = 460.dp)
        ) {
            // Top bar: Back chevron, quiet title, close X
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("peek_settings_back")
                        .semantics { contentDescription = backCd }
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = ripple(bounded = false, radius = 22.dp, color = lineColor),
                            role = Role.Button,
                            onClick = onBack
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.size(18.dp)) {
                        val path = Path().apply {
                            moveTo(size.width * 0.64f, size.height * 0.20f)
                            lineTo(size.width * 0.30f, size.height * 0.50f)
                            lineTo(size.width * 0.64f, size.height * 0.80f)
                        }
                        drawPath(
                            path = path,
                            color = lineColor,
                            style = Stroke(
                                width = 1.4f * density,
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round
                            )
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.peek_title),
                    style = MaterialTheme.typography.bodyLarge,
                    color = atmo.textPrimary
                )

                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("peek_settings_close")
                        .semantics { contentDescription = closeCd }
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = ripple(bounded = false, radius = 22.dp, color = lineColor),
                            role = Role.Button,
                            onClick = onClose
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

            Spacer(Modifier.height(14.dp))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp)
            ) {
                // 1. Accessibility Service setting link + status
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .testTag("peek_accessibility_row")
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = ripple(color = atmo.textPrimary.copy(alpha = 0.14f)),
                            role = Role.Button,
                            onClick = {
                                val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                runCatching { context.startActivity(intent) }
                            }
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.peek_accessibility_row),
                        style = MaterialTheme.typography.bodyLarge,
                        color = atmo.textPrimary
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = stringResource(
                                if (serviceEnabled) R.string.peek_accessibility_on else R.string.peek_accessibility_off
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (serviceEnabled) atmo.accent else atmo.textMuted
                        )
                        Spacer(Modifier.width(10.dp))
                        PeekChevronGlyph(color = lineColor)
                    }
                }

                if (!serviceEnabled) {
                    Text(
                        text = stringResource(R.string.peek_accessibility_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = atmo.textMuted,
                        modifier = Modifier.padding(bottom = 12.dp)
                    )
                }

                PeekHairline(hairline)

                // 2. Notification shade peek toggle (ON by default)
                PeekDotToggleRow(
                    label = stringResource(R.string.peek_notification_shade),
                    checked = notificationPeekEnabled,
                    accentColor = atmo.accent,
                    textColor = atmo.textPrimary,
                    ringColor = lineColor,
                    testTag = "peek_toggle_notification",
                    onClick = onToggleNotificationPeek
                )

                PeekHairline(hairline)
                Spacer(Modifier.height(18.dp))

                // 3. Allowed apps manual whitelist
                Text(
                    text = stringResource(R.string.peek_allowed_apps_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = atmo.textMuted,
                    modifier = Modifier.padding(bottom = 8.dp)
                )

                if (appsLoaded && installedApps.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.peek_allowed_apps_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = atmo.textMuted
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        items(
                            items = installedApps,
                            key = { it.packageName }
                        ) { app ->
                            val isAllowed = app.packageName in allowedPeekPackages
                            PeekDotToggleRow(
                                label = app.label,
                                checked = isAllowed,
                                accentColor = atmo.accent,
                                textColor = atmo.textPrimary.copy(alpha = if (isAllowed) 1f else 0.78f),
                                ringColor = lineColor,
                                testTag = "peek_app_${app.packageName}",
                                rowHeightDp = 52,
                                onClick = { onToggleAllowedPackage(app.packageName) }
                            )
                            PeekHairline(faintHairline)
                        }
                    }
                }

                PeekHairline(hairline)
                Spacer(Modifier.height(8.dp))

                // 4. Unobtrusive test trigger row at the bottom
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("peek_test_trigger")
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = ripple(color = atmo.textMuted.copy(alpha = 0.16f)),
                            role = Role.Button,
                            onClick = {
                                val enabledNow = LumiPeekAccessibilityService.isServiceEnabled(context)
                                serviceEnabled = enabledNow
                                if (enabledNow && LumiPeekAccessibilityService.triggerTestPeek()) {
                                    showNeedsServiceHint = false
                                } else {
                                    showNeedsServiceHint = true
                                }
                            }
                        ),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Text(
                        text = stringResource(R.string.peek_test_action),
                        style = MaterialTheme.typography.bodyMedium,
                        color = atmo.textMuted
                    )
                }

                AnimatedVisibility(
                    visible = showNeedsServiceHint,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Text(
                        text = stringResource(R.string.peek_test_needs_service),
                        style = MaterialTheme.typography.labelSmall,
                        color = atmo.textMuted,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun PeekDotToggleRow(
    label: String,
    checked: Boolean,
    accentColor: Color,
    textColor: Color,
    ringColor: Color,
    testTag: String,
    rowHeightDp: Int = 56,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(rowHeightDp.dp)
            .testTag(testTag)
            .clickable(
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
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(end = 16.dp)
        )
        Canvas(modifier = Modifier.size(22.dp)) {
            if (checked) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(accentColor.copy(alpha = 0.34f), Color.Transparent),
                        center = center,
                        radius = 11f * density
                    ),
                    radius = 11f * density,
                    center = center
                )
                drawCircle(
                    color = accentColor,
                    radius = 4.5f * density,
                    center = center
                )
            } else {
                drawCircle(
                    color = ringColor.copy(alpha = 0.65f),
                    radius = 4.5f * density,
                    center = center,
                    style = Stroke(width = 1.3f * density)
                )
            }
        }
    }
}

@Composable
private fun PeekChevronGlyph(color: Color) {
    Canvas(modifier = Modifier.size(16.dp)) {
        val path = Path().apply {
            moveTo(size.width * 0.34f, size.height * 0.22f)
            lineTo(size.width * 0.68f, size.height * 0.50f)
            lineTo(size.width * 0.34f, size.height * 0.78f)
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(
                width = 1.4f * density,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )
    }
}

@Composable
private fun PeekHairline(color: Color) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(0.6.dp)
            .background(color)
    )
}
