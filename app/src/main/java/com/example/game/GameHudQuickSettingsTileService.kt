package com.example.game

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.example.AegisApplication
import com.example.R
import com.example.data.preferences.AppLanguage
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class GameHudQuickSettingsTileService : TileService() {

    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.Main.immediate + CoroutineExceptionHandler { _, _ -> }
    )

    override fun onStartListening() {
        super.onStartListening()
        updateTile()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onClick() {
        super.onClick()
        val app = applicationContext as? AegisApplication
        if (GameHudOverlayService.isRunning) {
            GameHudOverlayService.stop(this)
            scope.launch(Dispatchers.IO) {
                runCatching { app?.repository?.setGameFloatingHudEnabled(false) }
            }
            updateTile(forceActive = false)
            return
        }

        scope.launch {
            val isCompat = if (app?.repository != null) {
                runCatching { app.repository.preferencesFlow.first().gameTurboCompatMode }.getOrDefault(false)
            } else {
                false
            }
            if (isCompat) {
                updateTile(forceActive = false)
                return@launch
            }
            if (!Settings.canDrawOverlays(this@GameHudQuickSettingsTileService)) {
                openOverlayPermissionScreen()
                return@launch
            }
            GameHudOverlayService.start(this@GameHudQuickSettingsTileService)
            scope.launch(Dispatchers.IO) {
                runCatching { app?.repository?.setGameFloatingHudEnabled(true) }
            }
            updateTile(forceActive = true)
        }
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun openOverlayPermissionScreen() {
        val intent = GameBoosterSystemController.buildOverlayPermissionIntent(this).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pending = PendingIntent.getActivity(
                this,
                402,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            runCatching { startActivityAndCollapse(pending) }
        } else {
            @Suppress("DEPRECATION")
            runCatching { startActivityAndCollapse(intent) }
        }
    }

    private fun updateTile(forceActive: Boolean? = null) {
        val tile = qsTile ?: return
        val app = applicationContext as? AegisApplication
        val isVi = app?.currentLanguageSnapshot() == AppLanguage.VI
        val active = forceActive ?: GameHudOverlayService.isRunning

        tile.icon = Icon.createWithResource(this, R.drawable.ic_shield_notification)
        tile.label = getString(R.string.quick_hud_tile_label)
        tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = when {
                !Settings.canDrawOverlays(this) -> if (isVi) "Cần quyền nổi" else "Need overlay"
                active -> if (isVi) "Đang hiện" else "Active"
                else -> if (isVi) "Chạm để bật" else "Tap to show"
            }
        }
        runCatching { tile.updateTile() }
    }

    companion object {
        fun requestRefresh(context: Context) {
            val appCtx = context.applicationContext
            runCatching {
                requestListeningState(
                    appCtx,
                    ComponentName(appCtx, GameHudQuickSettingsTileService::class.java)
                )
            }
        }
    }
}
