package com.example.vpn

import android.annotation.SuppressLint
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.annotation.RequiresApi
import com.example.AegisApplication
import com.example.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

@RequiresApi(Build.VERSION_CODES.N)
class VeloQuickSettingsTileService : TileService() {

    private var scope: CoroutineScope? = null
    private var observeJob: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        val app = application as? AegisApplication ?: return
        app.refreshSystemVpnState()
        val s = scope ?: CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).also { scope = it }
        observeJob?.cancel()
        observeJob = s.launch {
            app.vpnStateHolder.state.collectLatest { runtime ->
                val tile = qsTile ?: return@collectLatest
                tile.state = when (runtime.status) {
                    VpnStatus.CONNECTED, VpnStatus.CONNECTING -> Tile.STATE_ACTIVE
                    VpnStatus.DISCONNECTED, VpnStatus.ERROR -> Tile.STATE_INACTIVE
                }
                tile.label = "LDP VPN"
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = when {
                        runtime.status == VpnStatus.CONNECTED && runtime.isGamePaused -> {
                            val sec = runtime.gamePausedRemainingSec ?: 0
                            "Tạm nghỉ ${PauseTimerController.formatMmSs(sec)}"
                        }
                        runtime.status == VpnStatus.CONNECTED && runtime.isDnsPaused -> {
                            val sec = runtime.dnsPausedRemainingSec ?: 0
                            "Tạm dừng ${PauseTimerController.formatMmSs(sec)}"
                        }
                        runtime.status == VpnStatus.CONNECTED -> runtime.activeMode?.labelVi ?: "Đang bật"
                        runtime.status == VpnStatus.CONNECTING -> "Đang kết nối"
                        runtime.status == VpnStatus.ERROR -> "Lỗi"
                        else -> "Đã tắt"
                    }
                }
                tile.updateTile()
            }
        }
    }

    override fun onStopListening() {
        observeJob?.cancel()
        observeJob = null
        super.onStopListening()
    }

    override fun onDestroy() {
        scope?.cancel()
        scope = null
        super.onDestroy()
    }

    override fun onClick() {
        super.onClick()
        val app = application as? AegisApplication ?: return
        val runtime = app.vpnStateHolder.state.value
        val prefs = app.latestPreferences
        val s = scope ?: CoroutineScope(SupervisorJob() + Dispatchers.IO).also { scope = it }
        if (runtime.isActive) {
            s.launch { app.stopAllVpn() }
        } else {
            val prepareIntent = runCatching { VpnService.prepare(this) }.getOrNull()
            val needsGameApp = prefs.vpnMode == com.example.data.preferences.VpnMode.GAME_FOCUS &&
                prefs.vpnBypassApps.isEmpty()
            if (prepareIntent != null || needsGameApp) {
                val openApp = Intent(this, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    val pi = android.app.PendingIntent.getActivity(
                        this,
                        0,
                        openApp,
                        android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
                    )
                    startActivityAndCollapse(pi)
                } else {
                    startActivityAndCollapseLegacy(openApp)
                }
            } else {
                s.launch { app.startPreferredVpnMode() }
            }
        }
    }

    @Suppress("DEPRECATION")
    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun startActivityAndCollapseLegacy(intent: Intent) {
        startActivityAndCollapse(intent)
    }
}
