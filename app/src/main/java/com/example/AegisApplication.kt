package com.example

import android.app.Application
import android.util.Log
import com.example.data.local.AegisDatabase
import com.example.data.preferences.UserPreferencesRepository
import com.example.data.repository.SecurityDataRepository
import com.example.vpn.NetworkAuditEngine
import com.example.vpn.VpnStateHolder
import com.example.vpn.WireGuardTunnelManager
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AegisApplication : Application() {
    private val appExceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.w("AegisApplication", "Recovered background scope error", throwable)
    }
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + appExceptionHandler)

    lateinit var database: AegisDatabase
        private set
    lateinit var preferencesRepository: UserPreferencesRepository
        private set
    lateinit var repository: SecurityDataRepository
        private set
    lateinit var vpnStateHolder: VpnStateHolder
        private set
    lateinit var networkAuditEngine: NetworkAuditEngine
        private set
    lateinit var wireGuardTunnelManager: WireGuardTunnelManager
        private set

    override fun onCreate() {
        super.onCreate()
        database = AegisDatabase.getInstance(this)
        preferencesRepository = UserPreferencesRepository(this)
        repository = SecurityDataRepository(this, database, preferencesRepository)
        vpnStateHolder = VpnStateHolder()
        networkAuditEngine = NetworkAuditEngine(this)
        wireGuardTunnelManager = WireGuardTunnelManager(this, vpnStateHolder)

        appScope.launch {
            runCatching { repository.ensureSeeded() }
        }
    }
}
