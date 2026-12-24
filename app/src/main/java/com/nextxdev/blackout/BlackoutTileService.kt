package com.nextxdev.blackout

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/**
 * Android Quick Settings Tile allowing one-tap activation/deactivation of Blackout
 * directly from the system Quick Settings shade.
 */
class BlackoutTileService : TileService() {

    private val stateListener = OverlayService.StateListener { refreshTile() }

    override fun onStartListening() {
        super.onStartListening()
        OverlayService.addStateListener(stateListener)
        refreshTile()
    }

    override fun onStopListening() {
        OverlayService.removeStateListener(stateListener)
        super.onStopListening()
    }

    override fun onTileAdded() {
        super.onTileAdded()
        refreshTile()
    }

    override fun onClick() {
        super.onClick()
        if (!Settings.canDrawOverlays(this)) {
            openMainActivity()
            return
        }
        if (isLocked) {
            unlockAndRun { toggleBlackout() }
        } else {
            toggleBlackout()
        }
    }

    private fun toggleBlackout() {
        val current = OverlayService.state
        if (current.isBlackoutActive) {
            OverlayService.deactivateBlackout(this)
        } else {
            OverlayService.activateBlackout(this)
        }
        refreshTile()
    }

    private fun openMainActivity() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pendingIntent = PendingIntent.getActivity(
                this,
                REQUEST_OPEN_APP,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            startActivityAndCollapse(pendingIntent)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    private fun refreshTile() {
        val tile = qsTile ?: return
        val hasOverlay = Settings.canDrawOverlays(this)
        val isActive = OverlayService.state.isBlackoutActive

        tile.label = getString(R.string.tile_label)
        when {
            !hasOverlay -> {
                tile.state = Tile.STATE_UNAVAILABLE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = getString(R.string.tile_state_no_permission)
                }
            }

            isActive -> {
                tile.state = Tile.STATE_ACTIVE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = getString(R.string.tile_state_active)
                }
            }

            else -> {
                tile.state = Tile.STATE_INACTIVE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = getString(R.string.tile_state_ready)
                }
            }
        }
        tile.updateTile()
    }

    companion object {
        private const val REQUEST_OPEN_APP = 301

        fun requestUpdate(context: Context) {
            try {
                requestListeningState(
                    context.applicationContext,
                    ComponentName(context.applicationContext, BlackoutTileService::class.java)
                )
            } catch (_: Exception) {
                // Tile may not yet be added by the user; safe to ignore.
            }
        }
    }
}
