package com.example.ambient

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.example.MainActivity
import com.example.data.AmbientSnapshotCache
import com.example.data.CompanionMood
import com.example.data.TimeOfDayPhase
import java.util.Calendar

internal const val TILE_SLEEPY_ABSENCE_MS = 6L * 3_600_000L

internal fun resolveTileDisplayMood(
    snapshotMood: CompanionMood,
    lastExitMillis: Long,
    hourOfDay: Int,
    nowMillis: Long = System.currentTimeMillis()
): CompanionMood {
    val absentMs = if (lastExitMillis > 0L) (nowMillis - lastExitMillis).coerceAtLeast(0L) else 0L
    if (absentMs >= TILE_SLEEPY_ABSENCE_MS) return CompanionMood.SLEEPY
    if (TimeOfDayPhase.fromHour(hourOfDay) == TimeOfDayPhase.NIGHT && snapshotMood == CompanionMood.PLAYFUL) {
        return CompanionMood.CALM
    }
    return snapshotMood
}

/**
 * Android Quick Settings Tile that works seamlessly alongside minimalist launchers
 * such as Indistractable Launcher, displaying Lumi's live mood and opening its room in one tap.
 */
class LumiQuickSettingsTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        refreshTileVisuals()
    }

    override fun onTileAdded() {
        super.onTileAdded()
        refreshTileVisuals()
    }

    override fun onClick() {
        super.onClick()
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pendingIntent = PendingIntent.getActivity(
                this,
                TILE_REQUEST_CODE,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            startActivityAndCollapse(pendingIntent)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(launchIntent)
        }
    }

    private fun refreshTileVisuals() {
        val tile = qsTile ?: return
        val snapshot = AmbientSnapshotCache.read(this)
        val displayMood = resolveTileDisplayMood(
            snapshotMood = snapshot.mood,
            lastExitMillis = AmbientSnapshotCache.readLastExitMillis(this),
            hourOfDay = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        )
        tile.label = snapshot.name
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = getString(displayMood.labelRes)
        }
        tile.state = Tile.STATE_ACTIVE
        tile.updateTile()
    }

    companion object {
        private const val TILE_REQUEST_CODE = 4201

        fun requestUpdate(context: Context) {
            runCatching {
                val appContext = context.applicationContext
                requestListeningState(
                    appContext,
                    ComponentName(appContext, LumiQuickSettingsTileService::class.java)
                )
            }
        }
    }
}
