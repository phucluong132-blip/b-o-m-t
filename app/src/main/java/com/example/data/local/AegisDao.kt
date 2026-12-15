package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface VpnServerDao {
    @Query("SELECT * FROM vpn_server_profiles ORDER BY isLocalDnsOnly DESC, id ASC")
    fun observeProfiles(): Flow<List<VpnServerProfile>>

    @Query("SELECT * FROM vpn_server_profiles WHERE isSelected = 1 LIMIT 1")
    suspend fun getSelectedProfile(): VpnServerProfile?

    @Query("SELECT COUNT(*) FROM vpn_server_profiles")
    suspend fun countProfiles(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(profiles: List<VpnServerProfile>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(profile: VpnServerProfile): Long

    @Query("UPDATE vpn_server_profiles SET isSelected = 0")
    suspend fun clearSelections()

    @Query("UPDATE vpn_server_profiles SET isSelected = 1 WHERE id = :id")
    suspend fun markSelected(id: Long)

    @Transaction
    suspend fun selectProfile(id: Long) {
        clearSelections()
        markSelected(id)
    }

    @Query("UPDATE vpn_server_profiles SET latencyMs = :latencyMs WHERE id = :id")
    suspend fun updateLatency(id: Long, latencyMs: Int)

    @Query("UPDATE vpn_server_profiles SET authUsername = :username, authPassword = :password WHERE id = :id")
    suspend fun updateCredentials(id: Long, username: String, password: String)

    @Query("DELETE FROM vpn_server_profiles WHERE id = :id AND isCustom = 1")
    suspend fun deleteCustomProfile(id: Long)

    @Query("DELETE FROM vpn_server_profiles WHERE isCustom = 0 AND isLocalDnsOnly = 0")
    suspend fun deleteLegacySimulatedProfiles()
}

@Dao
interface FilterRuleDao {
    @Query("SELECT * FROM filter_rules ORDER BY id DESC")
    fun observeRules(): Flow<List<FilterRuleEntity>>

    @Query("SELECT * FROM filter_rules WHERE isEnabled = 1")
    suspend fun getEnabledRules(): List<FilterRuleEntity>

    @Query("SELECT COUNT(*) FROM filter_rules")
    suspend fun countRules(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(rules: List<FilterRuleEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(rule: FilterRuleEntity): Long

    @Query("UPDATE filter_rules SET isEnabled = :enabled WHERE id = :id")
    suspend fun setRuleEnabled(id: Long, enabled: Boolean)

    @Query("DELETE FROM filter_rules WHERE id = :id")
    suspend fun deleteRule(id: Long)

    @Query("DELETE FROM filter_rules WHERE domain = :domain AND category = :category")
    suspend fun deleteDomainByCategory(domain: String, category: String)

    @Query("UPDATE filter_rules SET category = :newCategory WHERE domain IN (:domains)")
    suspend fun updateCategoryForDomains(domains: List<String>, newCategory: String)
}

@Dao
interface ThreatLogDao {
    @Query("SELECT * FROM threat_logs ORDER BY timestamp DESC LIMIT 100")
    fun observeRecentLogs(): Flow<List<ThreatLogEntity>>

    @Query("SELECT COUNT(*) FROM threat_logs WHERE actionTaken = 'BLOCKED'")
    fun observeBlockedCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(log: ThreatLogEntity)

    @Query("DELETE FROM threat_logs")
    suspend fun clearAll()
}

@Dao
interface SplitTunnelDao {
    @Query("SELECT * FROM split_tunnel_apps")
    fun observeSplitApps(): Flow<List<SplitTunnelAppEntity>>

    @Query("SELECT packageName FROM split_tunnel_apps WHERE isBypassed = 1")
    suspend fun getSelectedPackages(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: SplitTunnelAppEntity)

    @Query("DELETE FROM split_tunnel_apps")
    suspend fun clearAll()
}
