package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        VpnServerProfile::class,
        FilterRuleEntity::class,
        ThreatLogEntity::class,
        SplitTunnelAppEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class AegisDatabase : RoomDatabase() {
    abstract fun vpnServerDao(): VpnServerDao
    abstract fun filterRuleDao(): FilterRuleDao
    abstract fun threatLogDao(): ThreatLogDao
    abstract fun splitTunnelDao(): SplitTunnelDao

    companion object {
        @Volatile
        private var INSTANCE: AegisDatabase? = null

        fun getInstance(context: Context): AegisDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AegisDatabase::class.java,
                    "aegis_guard_db"
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}

object DefaultSecuritySeed {
    fun defaultProfiles(): List<VpnServerProfile> = listOf(
        VpnServerProfile(
            name = "Aegis Local Privacy Shield",
            regionLabel = "Lọc DNS DoH nội bộ • Giữ IP gốc",
            countryCode = "LOCAL",
            host = "1.1.1.1",
            port = 443,
            protocol = VpnProtocol.LOCAL_SHIELD.name,
            publicKey = "DoH-TLS-1.3-Verified",
            dnsServer = "1.1.1.1",
            virtualIp = "10.88.0.2",
            latencyMs = 12,
            isCustom = false,
            isSelected = true,
            isLocalDnsOnly = true,
            addressCidr = "10.88.0.2/24",
            mtu = 1500,
            allowedIps = "10.88.0.1/32"
        )
    )

    fun defaultFilterRules(): List<FilterRuleEntity> = listOf(
        "doubleclick.net" to RuleCategory.AD,
        "pagead2.googlesyndication.com" to RuleCategory.AD,
        "googleadservices.com" to RuleCategory.AD,
        "adservice.google.com" to RuleCategory.AD,
        "ads.pubmatic.com" to RuleCategory.AD,
        "adnxs.com" to RuleCategory.AD,
        "rubiconproject.com" to RuleCategory.AD,
        "criteo.com" to RuleCategory.AD,
        "taboola.com" to RuleCategory.AD,
        "outbrain.com" to RuleCategory.AD,
        "unityads.unity3d.com" to RuleCategory.AD,
        "ads.mopub.com" to RuleCategory.AD,
        "app-measurement.com" to RuleCategory.TRACKER,
        "analytics.google.com" to RuleCategory.TRACKER,
        "pixel.facebook.com" to RuleCategory.TRACKER,
        "graph.facebook.com" to RuleCategory.TRACKER,
        "ads.tiktok.com" to RuleCategory.TRACKER,
        "analytics.tiktok.com" to RuleCategory.TRACKER,
        "mixpanel.com" to RuleCategory.TRACKER,
        "amplitude.com" to RuleCategory.TRACKER,
        "branch.io" to RuleCategory.TRACKER,
        "appsflyer.com" to RuleCategory.TRACKER,
        "adjust.com" to RuleCategory.TRACKER,
        "scorecardresearch.com" to RuleCategory.TRACKER,
        "malware-test.aegisguard.local" to RuleCategory.MALWARE,
        "phishing-login-verify.xyz" to RuleCategory.MALWARE,
        "coin-miner.cc" to RuleCategory.MALWARE,
        "coinhive.com" to RuleCategory.MALWARE,
        "cryptoloot.pro" to RuleCategory.MALWARE,
        "evil-tracker.ru" to RuleCategory.MALWARE,
        "ransom-payload.top" to RuleCategory.MALWARE,
        "fake-bank-otp.click" to RuleCategory.MALWARE
    ).map { (domain, category) ->
        FilterRuleEntity(domain = domain, category = category.name, isEnabled = true)
    }
}
