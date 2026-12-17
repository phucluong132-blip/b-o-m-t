package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        VpnServerProfile::class,
        FilterRuleEntity::class,
        ThreatLogEntity::class,
        SplitTunnelAppEntity::class,
        DailyBlockStatEntity::class
    ],
    version = 6,
    exportSchema = false
)
abstract class AegisDatabase : RoomDatabase() {
    abstract fun vpnServerDao(): VpnServerDao
    abstract fun filterRuleDao(): FilterRuleDao
    abstract fun threatLogDao(): ThreatLogDao
    abstract fun splitTunnelDao(): SplitTunnelDao
    abstract fun dailyBlockStatDao(): DailyBlockStatDao

    companion object {
        @Volatile
        private var INSTANCE: AegisDatabase? = null

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE vpn_server_profiles ADD COLUMN authUsername TEXT NOT NULL DEFAULT ''"
                )
                db.execSQL(
                    "ALTER TABLE vpn_server_profiles ADD COLUMN authPassword TEXT NOT NULL DEFAULT ''"
                )
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE threat_logs ADD COLUMN appPackageName TEXT NOT NULL DEFAULT ''"
                )
                db.execSQL(
                    "ALTER TABLE threat_logs ADD COLUMN appLabel TEXT NOT NULL DEFAULT ''"
                )
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS daily_block_stats (
                        dateKey TEXT NOT NULL PRIMARY KEY,
                        adsBlocked INTEGER NOT NULL DEFAULT 0,
                        trackersBlocked INTEGER NOT NULL DEFAULT 0,
                        malwareBlocked INTEGER NOT NULL DEFAULT 0,
                        savedBytes INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO daily_block_stats (dateKey, adsBlocked, trackersBlocked, malwareBlocked, savedBytes)
                    SELECT
                        date(timestamp / 1000, 'unixepoch', 'localtime') AS dateKey,
                        SUM(CASE WHEN category IN ('AD', 'SOCIAL_TRACKER', 'CUSTOM_BLOCK') THEN 1 ELSE 0 END),
                        SUM(CASE WHEN category = 'TRACKER' THEN 1 ELSE 0 END),
                        SUM(CASE WHEN category IN ('MALWARE', 'GAMBLING') THEN 1 ELSE 0 END),
                        COUNT(*) * 38000
                    FROM threat_logs
                    WHERE actionTaken = 'BLOCKED' AND timestamp > 0
                    GROUP BY dateKey
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): AegisDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AegisDatabase::class.java,
                    "aegis_guard_db"
                )
                    .addMigrations(MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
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
            name = "Velo Local Privacy Shield",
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
        // Global & Mobile Ad Networks
        "doubleclick.net" to RuleCategory.AD,
        "pagead2.googlesyndication.com" to RuleCategory.AD,
        "tpc.googlesyndication.com" to RuleCategory.AD,
        "googleadservices.com" to RuleCategory.AD,
        "partner.googleadservices.com" to RuleCategory.AD,
        "adservice.google.com" to RuleCategory.AD,
        "ads.youtube.com" to RuleCategory.AD,
        "ads.pubmatic.com" to RuleCategory.AD,
        "adnxs.com" to RuleCategory.AD,
        "rubiconproject.com" to RuleCategory.AD,
        "criteo.com" to RuleCategory.AD,
        "criteo.net" to RuleCategory.AD,
        "taboola.com" to RuleCategory.AD,
        "outbrain.com" to RuleCategory.AD,
        "unityads.unity3d.com" to RuleCategory.AD,
        "ads.mopub.com" to RuleCategory.AD,
        "applovin.com" to RuleCategory.AD,
        "d.applovin.com" to RuleCategory.AD,
        "rt.applovin.com" to RuleCategory.AD,
        "vungle.com" to RuleCategory.AD,
        "ads.vungle.com" to RuleCategory.AD,
        "ironsrc.com" to RuleCategory.AD,
        "outcome-ssp.supersonicads.com" to RuleCategory.AD,
        "chartboost.com" to RuleCategory.AD,
        "adcolony.com" to RuleCategory.AD,
        "inmobi.com" to RuleCategory.AD,
        "smaato.net" to RuleCategory.AD,
        "tapjoy.com" to RuleCategory.AD,
        "pangle.io" to RuleCategory.AD,
        "ads.pangle.io" to RuleCategory.AD,
        "pangolin-sdk-toutiao.com" to RuleCategory.AD,
        "openx.net" to RuleCategory.AD,
        "casalemedia.com" to RuleCategory.AD,
        "indexexchange.com" to RuleCategory.AD,
        "bidswitch.net" to RuleCategory.AD,
        "smartadserver.com" to RuleCategory.AD,
        "advertising.com" to RuleCategory.AD,
        "adform.net" to RuleCategory.AD,
        "doubleverify.com" to RuleCategory.AD,
        "adsafeprotected.com" to RuleCategory.AD,
        "moatads.com" to RuleCategory.AD,
        "amazon-adsystem.com" to RuleCategory.AD,
        "aax.amazon-adsystem.com" to RuleCategory.AD,
        "flurry.com" to RuleCategory.AD,
        "admob.com" to RuleCategory.AD,
        "ads.yahoo.com" to RuleCategory.AD,
        "media.net" to RuleCategory.AD,
        "mgid.com" to RuleCategory.AD,
        "revcontent.com" to RuleCategory.AD,
        "propellerads.com" to RuleCategory.AD,
        "popads.net" to RuleCategory.AD,
        "popcash.net" to RuleCategory.AD,
        "adsterra.com" to RuleCategory.AD,
        "exoclick.com" to RuleCategory.AD,
        "trafficjunky.net" to RuleCategory.AD,
        "juicyads.com" to RuleCategory.AD,
        "hilltopads.net" to RuleCategory.AD,
        "monetag.com" to RuleCategory.AD,
        "clickadu.com" to RuleCategory.AD,
        "bidvertiser.com" to RuleCategory.AD,
        "chitika.com" to RuleCategory.AD,
        "buysellads.com" to RuleCategory.AD,
        "carbonads.net" to RuleCategory.AD,
        "servedby.flashtalking.com" to RuleCategory.AD,
        "adserver.adtech.de" to RuleCategory.AD,
        "yieldmo.com" to RuleCategory.AD,
        "triplelift.com" to RuleCategory.AD,
        "sharethrough.com" to RuleCategory.AD,
        "spotxchange.com" to RuleCategory.AD,
        "teads.tv" to RuleCategory.AD,
        "gumgum.com" to RuleCategory.AD,
        "kargo.com" to RuleCategory.AD,
        "33across.com" to RuleCategory.AD,
        "sovrn.com" to RuleCategory.AD,
        "lijit.com" to RuleCategory.AD,
        "undertone.com" to RuleCategory.AD,
        "sonobi.com" to RuleCategory.AD,
        "rhythmone.com" to RuleCategory.AD,
        "contextweb.com" to RuleCategory.AD,
        "turn.com" to RuleCategory.AD,
        "adroll.com" to RuleCategory.AD,
        "buysellads.net" to RuleCategory.AD,
        "zedo.com" to RuleCategory.AD,
        "exponential.com" to RuleCategory.AD,
        "tribalfusion.com" to RuleCategory.AD,
        "adtechus.com" to RuleCategory.AD,
        "serving-sys.com" to RuleCategory.AD,
        "bs.serving-sys.com" to RuleCategory.AD,
        "adblade.com" to RuleCategory.AD,
        "adzerk.net" to RuleCategory.AD,
        "yandexadexchange.net" to RuleCategory.AD,
        "an.yandex.ru" to RuleCategory.AD,

        // Vietnam Regional Ad & Affiliate Networks
        "admicro.vn" to RuleCategory.AD,
        "adx.admicro.vn" to RuleCategory.AD,
        "media1.admicro.vn" to RuleCategory.AD,
        "vcmedia.vn" to RuleCategory.AD,
        "logging.admicro.vn" to RuleCategory.TRACKER,
        "lg1.logging.admicro.vn" to RuleCategory.TRACKER,
        "sspapi.admicro.vn" to RuleCategory.AD,
        "eclick.vn" to RuleCategory.AD,
        "s.eclick.vn" to RuleCategory.AD,
        "c.eclick.vn" to RuleCategory.AD,
        "log.eclick.vn" to RuleCategory.TRACKER,
        "ants.vn" to RuleCategory.AD,
        "e.ants.vn" to RuleCategory.AD,
        "stats.ants.vn" to RuleCategory.TRACKER,
        "novanet.vn" to RuleCategory.AD,
        "ad.novanet.vn" to RuleCategory.AD,
        "adsplay.net" to RuleCategory.AD,
        "polyad.net" to RuleCategory.AD,
        "anthill.vn" to RuleCategory.AD,
        "urekamedia.com" to RuleCategory.AD,
        "ambientdigitalgroup.com" to RuleCategory.AD,
        "adtimaserver.vn" to RuleCategory.AD,
        "stc.adtima.vn" to RuleCategory.AD,
        "log.adtimaserver.vn" to RuleCategory.TRACKER,
        "api.adtimaserver.vn" to RuleCategory.AD,
        "zalo-ads-td.zadn.vn" to RuleCategory.AD,
        "ad.zing.vn" to RuleCategory.AD,
        "log.zing.vn" to RuleCategory.TRACKER,
        "track.adpia.vn" to RuleCategory.TRACKER,
        "accesstrade.vn" to RuleCategory.AD,
        "pub.accesstrade.vn" to RuleCategory.AD,
        "click.accesstrade.vn" to RuleCategory.TRACKER,
        "tracking.masoffer.net" to RuleCategory.TRACKER,
        "ads.24h.com.vn" to RuleCategory.AD,
        "ads.vietnamnet.vn" to RuleCategory.AD,
        "adv.thanhnien.vn" to RuleCategory.AD,
        "ads.tuoitre.vn" to RuleCategory.AD,
        "ads.vneconomy.vn" to RuleCategory.AD,
        "ad.vatgia.com" to RuleCategory.AD,
        "ads.fptplay.net" to RuleCategory.AD,

        // Trackers, Analytics & Device Telemetry
        "app-measurement.com" to RuleCategory.TRACKER,
        "analytics.google.com" to RuleCategory.TRACKER,
        "google-analytics.com" to RuleCategory.TRACKER,
        "ssl.google-analytics.com" to RuleCategory.TRACKER,
        "googletagmanager.com" to RuleCategory.TRACKER,
        "pixel.facebook.com" to RuleCategory.SOCIAL_TRACKER,
        "an.facebook.com" to RuleCategory.SOCIAL_TRACKER,
        "ads.tiktok.com" to RuleCategory.SOCIAL_TRACKER,
        "analytics.tiktok.com" to RuleCategory.SOCIAL_TRACKER,
        "log-va.tiktokv.com" to RuleCategory.SOCIAL_TRACKER,
        "analytics-sg.tiktokv.com" to RuleCategory.SOCIAL_TRACKER,
        "mixpanel.com" to RuleCategory.TRACKER,
        "api-js.mixpanel.com" to RuleCategory.TRACKER,
        "amplitude.com" to RuleCategory.TRACKER,
        "api2.amplitude.com" to RuleCategory.TRACKER,
        "branch.io" to RuleCategory.TRACKER,
        "api2.branch.io" to RuleCategory.TRACKER,
        "appsflyer.com" to RuleCategory.TRACKER,
        "t.appsflyer.com" to RuleCategory.TRACKER,
        "launches.appsflyer.com" to RuleCategory.TRACKER,
        "adjust.com" to RuleCategory.TRACKER,
        "app.adjust.com" to RuleCategory.TRACKER,
        "scorecardresearch.com" to RuleCategory.TRACKER,
        "sb.scorecardresearch.com" to RuleCategory.TRACKER,
        "quantserve.com" to RuleCategory.TRACKER,
        "hotjar.com" to RuleCategory.TRACKER,
        "script.hotjar.com" to RuleCategory.TRACKER,
        "segment.io" to RuleCategory.TRACKER,
        "api.segment.io" to RuleCategory.TRACKER,
        "cdn.segment.com" to RuleCategory.TRACKER,
        "clevertap.com" to RuleCategory.TRACKER,
        "wzrkt.com" to RuleCategory.TRACKER,
        "braze.com" to RuleCategory.TRACKER,
        "leanplum.com" to RuleCategory.TRACKER,
        "kochava.com" to RuleCategory.TRACKER,
        "singular.net" to RuleCategory.TRACKER,
        "tenjin.io" to RuleCategory.TRACKER,
        "clarity.ms" to RuleCategory.TRACKER,
        "mc.yandex.ru" to RuleCategory.TRACKER,
        "metrika.yandex.ru" to RuleCategory.TRACKER,
        "pixel.wp.com" to RuleCategory.TRACKER,
        "stats.wp.com" to RuleCategory.TRACKER,
        "tr.snapchat.com" to RuleCategory.TRACKER,
        "sc-static.net" to RuleCategory.TRACKER,
        "ct.pinterest.com" to RuleCategory.TRACKER,
        "ads-api.twitter.com" to RuleCategory.TRACKER,
        "analytics.twitter.com" to RuleCategory.TRACKER,
        "ads-twitter.com" to RuleCategory.TRACKER,
        "px.ads.linkedin.com" to RuleCategory.TRACKER,
        "snap.licdn.com" to RuleCategory.TRACKER,
        "bat.bing.com" to RuleCategory.TRACKER,
        "c.bing.com" to RuleCategory.TRACKER,
        "browser.events.data.msn.com" to RuleCategory.TRACKER,
        "vortex.data.microsoft.com" to RuleCategory.TRACKER,
        "telemetry.microsoft.com" to RuleCategory.TRACKER,
        "data.mistat.xiaomi.com" to RuleCategory.TRACKER,
        "data.mistat.intl.xiaomi.com" to RuleCategory.TRACKER,
        "tracking.intl.miui.com" to RuleCategory.TRACKER,
        "sdkconfig.ad.intl.xiaomi.com" to RuleCategory.TRACKER,
        "metrics.icloud.com" to RuleCategory.TRACKER,
        "fullstory.com" to RuleCategory.TRACKER,
        "heap.io" to RuleCategory.TRACKER,
        "heapanalytics.com" to RuleCategory.TRACKER,
        "mouseflow.com" to RuleCategory.TRACKER,
        "crazyegg.com" to RuleCategory.TRACKER,
        "omtrdc.net" to RuleCategory.TRACKER,
        "demdex.net" to RuleCategory.TRACKER,
        "everesttech.net" to RuleCategory.TRACKER,
        "bluekai.com" to RuleCategory.TRACKER,
        "krxd.net" to RuleCategory.TRACKER,
        "exelator.com" to RuleCategory.TRACKER,
        "mathtag.com" to RuleCategory.TRACKER,
        "rlcdn.com" to RuleCategory.TRACKER,
        "adsymptotic.com" to RuleCategory.TRACKER,
        "simpli.fi" to RuleCategory.TRACKER,
        "dotomi.com" to RuleCategory.TRACKER,
        "agkn.com" to RuleCategory.TRACKER,
        "taboola.map.fastly.net" to RuleCategory.TRACKER,

        // Malware, Cryptojacking, Phishing & Vietnam Scam Domains
        "malware-test.aegisguard.local" to RuleCategory.MALWARE,
        "malware-test.velovpn.local" to RuleCategory.MALWARE,
        "phishing-login-verify.xyz" to RuleCategory.MALWARE,
        "coin-miner.cc" to RuleCategory.MALWARE,
        "coinhive.com" to RuleCategory.MALWARE,
        "coin-hive.com" to RuleCategory.MALWARE,
        "cryptoloot.pro" to RuleCategory.MALWARE,
        "crypto-loot.com" to RuleCategory.MALWARE,
        "authedmine.com" to RuleCategory.MALWARE,
        "jsecoin.com" to RuleCategory.MALWARE,
        "load.jsecoin.com" to RuleCategory.MALWARE,
        "minero.cc" to RuleCategory.MALWARE,
        "webminepool.com" to RuleCategory.MALWARE,
        "monerominer.rocks" to RuleCategory.MALWARE,
        "ppoi.org" to RuleCategory.MALWARE,
        "miner.pr0gramm.com" to RuleCategory.MALWARE,
        "0x1f4b0.com" to RuleCategory.MALWARE,
        "browsermine.com" to RuleCategory.MALWARE,
        "papoto.com" to RuleCategory.MALWARE,
        "afminer.com" to RuleCategory.MALWARE,
        "evil-tracker.ru" to RuleCategory.MALWARE,
        "ransom-payload.top" to RuleCategory.MALWARE,
        "fake-bank-otp.click" to RuleCategory.MALWARE,
        "verifies-account-login.xyz" to RuleCategory.MALWARE,
        "vietcombank-xacthuc.xyz" to RuleCategory.MALWARE,
        "mbbank-quatang.top" to RuleCategory.MALWARE,
        "techcombank-vip.click" to RuleCategory.MALWARE,
        "bidv-smartbanking-verify.xyz" to RuleCategory.MALWARE,
        "vnpost-giaohang.top" to RuleCategory.MALWARE,
        "dichvucong-capnhat.xyz" to RuleCategory.MALWARE,
        "vneid-xacthuc.top" to RuleCategory.MALWARE,
        "shopee-trungthuong.click" to RuleCategory.MALWARE,
        "lazada-khuyenmai.top" to RuleCategory.MALWARE,
        "tiki-quatang.xyz" to RuleCategory.MALWARE,
        "tiktok-gift-claim.top" to RuleCategory.MALWARE,
        "facebook-security-check.xyz" to RuleCategory.MALWARE,
        "icloud-unlock-verify.top" to RuleCategory.MALWARE,
        "paypal-account-restore.xyz" to RuleCategory.MALWARE,
        "binance-airdrop-claim.top" to RuleCategory.MALWARE,
        "metamask-recovery-web.xyz" to RuleCategory.MALWARE,
        "trustwallet-sync.top" to RuleCategory.MALWARE,
        "drainer-connect.xyz" to RuleCategory.MALWARE,
        "apk-mod-trojan.top" to RuleCategory.MALWARE,
        "ransom-decrypt-pay.cc" to RuleCategory.MALWARE,
        "botnet-c2-relay.ru" to RuleCategory.MALWARE,
        "stealer-panel.top" to RuleCategory.MALWARE,
        "keylogger-drop.cc" to RuleCategory.MALWARE,
        "spam-sms-redirect.click" to RuleCategory.MALWARE,

        // Preset 1-Tap Social Ads & Trackers (TikTok / Facebook / Instagram / Snap / X / Reddit / Pinterest)
        "analytics.facebook.com" to RuleCategory.SOCIAL_TRACKER,
        "ads.facebook.com" to RuleCategory.SOCIAL_TRACKER,
        "connect.facebook.net" to RuleCategory.SOCIAL_TRACKER,
        "graph.instagram.com" to RuleCategory.SOCIAL_TRACKER,
        "logs.instagram.com" to RuleCategory.SOCIAL_TRACKER,
        "mon.tiktokv.com" to RuleCategory.SOCIAL_TRACKER,
        "mon-va.tiktokv.com" to RuleCategory.SOCIAL_TRACKER,
        "log.tiktokv.com" to RuleCategory.SOCIAL_TRACKER,
        "log.byteoversea.com" to RuleCategory.SOCIAL_TRACKER,
        "business-api.tiktok.com" to RuleCategory.SOCIAL_TRACKER,
        "ads-sg.tiktok.com" to RuleCategory.SOCIAL_TRACKER,
        "ads.snapchat.com" to RuleCategory.SOCIAL_TRACKER,
        "app-analytics.snapchat.com" to RuleCategory.SOCIAL_TRACKER,
        "ads.linkedin.com" to RuleCategory.SOCIAL_TRACKER,
        "analytics.pinterest.com" to RuleCategory.SOCIAL_TRACKER,
        "trk.pinterest.com" to RuleCategory.SOCIAL_TRACKER,
        "ads.reddit.com" to RuleCategory.SOCIAL_TRACKER,
        "events.redditmedia.com" to RuleCategory.SOCIAL_TRACKER,
        "analytics.x.com" to RuleCategory.SOCIAL_TRACKER,
        "ads-api.x.com" to RuleCategory.SOCIAL_TRACKER,

        // Preset 1-Tap Gambling & Scam Shield
        "888casino.com" to RuleCategory.GAMBLING,
        "bet365.com" to RuleCategory.GAMBLING,
        "1xbet.com" to RuleCategory.GAMBLING,
        "sbobet.com" to RuleCategory.GAMBLING,
        "kubet.com" to RuleCategory.GAMBLING,
        "kubet77.win" to RuleCategory.GAMBLING,
        "kubet88.com" to RuleCategory.GAMBLING,
        "sunwin.vin" to RuleCategory.GAMBLING,
        "go88.vin" to RuleCategory.GAMBLING,
        "789club.win" to RuleCategory.GAMBLING,
        "rikvip.win" to RuleCategory.GAMBLING,
        "b52.club" to RuleCategory.GAMBLING,
        "yo88.win" to RuleCategory.GAMBLING,
        "hitclub.win" to RuleCategory.GAMBLING,
        "okvip.com" to RuleCategory.GAMBLING,
        "jun88.com" to RuleCategory.GAMBLING,
        "jun88.vip" to RuleCategory.GAMBLING,
        "hi88.com" to RuleCategory.GAMBLING,
        "hi88.vip" to RuleCategory.GAMBLING,
        "shbet.com" to RuleCategory.GAMBLING,
        "new88.com" to RuleCategory.GAMBLING,
        "f8bet.com" to RuleCategory.GAMBLING,
        "fun88.com" to RuleCategory.GAMBLING,
        "w88.com" to RuleCategory.GAMBLING,
        "m88.com" to RuleCategory.GAMBLING,
        "fb88.com" to RuleCategory.GAMBLING,
        "bk8.com" to RuleCategory.GAMBLING,
        "stake.com" to RuleCategory.GAMBLING,
        "taixiu-online.vip" to RuleCategory.GAMBLING,
        "nhacai-uytin.xyz" to RuleCategory.GAMBLING
    ).distinctBy { it.first }.map { (domain, category) ->
        FilterRuleEntity(domain = domain, category = category.name, isEnabled = true)
    }
}
