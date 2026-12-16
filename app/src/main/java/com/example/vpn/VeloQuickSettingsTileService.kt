package com.example.vpn

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.VpnService
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.example.AegisApplication
import com.example.MainActivity
import com.example.R
import com.example.data.local.VpnProtocol
import com.example.data.preferences.AppLanguage
import com.wireguard.android.backend.GoBackend
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class VeloQuickSettingsTileService : TileService() {

    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.Main.immediate + CoroutineExceptionHandler { _, _ -> }
    )
    private var stateObserverJob: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        val app = applicationContext as? AegisApplication ?: return
        updateTileFromState(app)
        stateObserverJob?.cancel()
        stateObserverJob = scope.launch {
            app.vpnStateHolder.state.collect {
                updateTileFromState(app)
            }
        }
    }

    override fun onStopListening() {
        stateObserverJob?.cancel()
        stateObserverJob = null
        super.onStopListening()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onClick() {
        super.onClick()
        val app = applicationContext as? AegisApplication ?: return
        val isActive = app.isAnyTunnelCurrentlyRunning() ||
            app.vpnStateHolder.state.value.connectionState == VpnConnectionState.CONNECTED ||
            app.vpnStateHolder.state.value.connectionState == VpnConnectionState.CONNECTING

        if (isActive) {
            app.disconnectAllByUserAsync {
                updateTileFromState(app)
            }
            return
        }

        scope.launch {
            val selected = runCatching { app.repository.getSelectedServer() }.getOrNull()
            val needsVpnConsent = selected?.protocol != VpnProtocol.IKEV2.name &&
                ((runCatching { GoBackend.VpnService.prepare(this@VeloQuickSettingsTileService) }.getOrNull()
                    ?: runCatching { VpnService.prepare(this@VeloQuickSettingsTileService) }.getOrNull()) != null)

            if (needsVpnConsent || selected?.protocol == VpnProtocol.IKEV2.name) {
                openAppActivity()
                return@launch
            }

            runCatching { app.repository.setVpnDesiredActive(true) }
            app.restoreDesiredVpnAsync {
                updateTileFromState(app)
            }
        }
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun openAppActivity() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pending = PendingIntent.getActivity(
                this,
                401,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            runCatching { startActivityAndCollapse(pending) }
        } else {
            @Suppress("DEPRECATION")
            runCatching { startActivityAndCollapse(intent) }
        }
    }

    private fun updateTileFromState(app: AegisApplication) {
        val tile = qsTile ?: return
        val state = app.vpnStateHolder.state.value
        val isVi = app.currentLanguageSnapshot() == AppLanguage.VI

        tile.icon = Icon.createWithResource(this, R.drawable.ic_shield_notification)
        tile.label = "Velo VPN"

        val newTileState = when {
            state.connectionState == VpnConnectionState.CONNECTED ||
                state.connectionState == VpnConnectionState.CONNECTING -> Tile.STATE_ACTIVE
            else -> Tile.STATE_INACTIVE
        }
        tile.state = newTileState

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = when {
                state.isQuickPaused -> if (isVi) "Đang tạm dừng" else "Paused"
                state.connectionState == VpnConnectionState.CONNECTED ->
                    if (state.isLocalDnsOnly) (if (isVi) "Lá chắn DNS" else "DNS Shield") else state.activeProfileName
                state.connectionState == VpnConnectionState.CONNECTING ->
                    if (isVi) "Đang kết nối..." else "Connecting..."
                else -> if (isVi) "Chạm để bật" else "Tap to protect"
            }
        }
        runCatching { tile.updateTile() }
    }
}
