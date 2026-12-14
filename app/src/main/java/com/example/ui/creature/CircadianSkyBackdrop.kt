package com.example.ui.creature

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import com.example.data.AuraColor
import com.example.data.TimeOfDayPhase
import com.example.sensory.LunarPhaseInfo
import com.example.sensory.computeLunarPhase
import kotlin.math.PI
import kotlin.random.Random

/**
 * Pure sky-only circadian backdrop (sky gradient, astronomical moon & stars, sun rays, silk clouds,
 * bokeh orbs, and drifting motes) with ZERO central Lumi or creature bloom.
 *
 * Used strictly while checking authentication, displaying One Tap, or syncing the initial Sanctuary
 * profile so signed-in startups never show a white flash, spinner, or double-Lumi overlap.
 * Unmounts completely as soon as Sanctuary crossfade finishes, stopping its frame loop immediately.
 */
@Composable
fun CircadianSkyBackdrop(
    timePhase: TimeOfDayPhase,
    auraColor: AuraColor = AuraColor.MOONBEAM,
    lunarPhase: LunarPhaseInfo = remember { computeLunarPhase() },
    modifier: Modifier = Modifier
) {
    val bokehOrbs = remember { createDefaultBokehOrbs() }
    val shootingStar = remember { ShootingStarState() }
    val ambientMotes = remember {
        List(28) { idx ->
            val rng = Random(idx * 97 + 13)
            AmbientMote(
                normX = rng.nextFloat(),
                normY = rng.nextFloat(),
                speed = 0.4f + rng.nextFloat() * 0.9f,
                phase = rng.nextFloat() * (2f * PI.toFloat()),
                sizeDp = 1.2f + rng.nextFloat() * 2.2f
            )
        }
    }

    var timeSec by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(timePhase) {
        var lastNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                val dt = if (lastNanos == 0L) 0.016f
                else ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                lastNanos = frameNanos
                timeSec += dt
                shootingStar.update(dt, timePhase == TimeOfDayPhase.NIGHT)
            }
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        if (size.width <= 1f || size.height <= 1f) return@Canvas
        drawPoeticCircadianSky(
            aura = auraColor,
            timePhase = timePhase,
            isNapping = false,
            timeSec = timeSec,
            motes = ambientMotes,
            bokehOrbs = bokehOrbs,
            creatureCenter = Offset(size.width * 0.5f, size.height * 0.48f),
            floorY = size.height * 0.73f,
            shootingStar = shootingStar,
            lunarPhase = lunarPhase,
            showCreatureBloom = false
        )
    }
}
