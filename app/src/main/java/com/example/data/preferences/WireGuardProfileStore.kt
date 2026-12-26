package com.example.data.preferences

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class WireGuardProfile(
    val id: String,
    val name: String,
    val regionTag: String = "",
    val configText: String,
    val updatedAtMs: Long = System.currentTimeMillis()
) {
    // Never expose raw config (PrivateKey / PresharedKey) in toString()/logs.
    override fun toString(): String {
        return "WireGuardProfile(id=$id, name=$name, regionTag=$regionTag, updatedAtMs=$updatedAtMs)"
    }
}

data class WireGuardProfilesState(
    val profiles: List<WireGuardProfile> = emptyList(),
    val activeProfileId: String? = null
) {
    val activeProfile: WireGuardProfile?
        get() = profiles.firstOrNull { it.id == activeProfileId } ?: profiles.firstOrNull()
}

/**
 * Stores multiple WireGuard profiles inside private app SharedPreferences (MODE_PRIVATE).
 * Automatically migrates a legacy single .conf entry from DataStore on first load.
 * Never logs PrivateKey or PresharedKey.
 */
class WireGuardProfileStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(loadInternal())
    val state: StateFlow<WireGuardProfilesState> = _state.asStateFlow()

    fun getSnapshot(): WireGuardProfilesState = _state.value

    @Synchronized
    fun migrateLegacyIfNeeded(legacyName: String, legacyConfigText: String): Boolean {
        if (legacyConfigText.isBlank()) return false
        if (_state.value.profiles.isNotEmpty()) return false
        val migrated = migrateFromLegacySingle(
            existing = _state.value,
            legacyName = legacyName,
            legacyConfigText = legacyConfigText
        )
        if (migrated.profiles.isEmpty()) return false
        persist(migrated)
        return true
    }

    @Synchronized
    fun addProfile(name: String, regionTag: String, configText: String): WireGuardProfile {
        val current = _state.value
        val profile = WireGuardProfile(
            id = UUID.randomUUID().toString(),
            name = name.trim().ifBlank { "WireGuard ${current.profiles.size + 1}" },
            regionTag = regionTag.trim(),
            configText = configText.trim(),
            updatedAtMs = System.currentTimeMillis()
        )
        val updated = WireGuardProfilesState(
            profiles = current.profiles + profile,
            activeProfileId = profile.id
        )
        persist(updated)
        return profile
    }

    @Synchronized
    fun updateProfile(id: String, name: String, regionTag: String, configText: String): Boolean {
        val current = _state.value
        var found = false
        val nextList = current.profiles.map { p ->
            if (p.id == id) {
                found = true
                p.copy(
                    name = name.trim().ifBlank { p.name },
                    regionTag = regionTag.trim(),
                    configText = configText.trim(),
                    updatedAtMs = System.currentTimeMillis()
                )
            } else {
                p
            }
        }
        if (!found) return false
        persist(current.copy(profiles = nextList))
        return true
    }

    @Synchronized
    fun renameProfile(id: String, newName: String, newRegionTag: String? = null): Boolean {
        val current = _state.value
        var found = false
        val nextList = current.profiles.map { p ->
            if (p.id == id) {
                found = true
                p.copy(
                    name = newName.trim().ifBlank { p.name },
                    regionTag = newRegionTag?.trim() ?: p.regionTag,
                    updatedAtMs = System.currentTimeMillis()
                )
            } else {
                p
            }
        }
        if (!found) return false
        persist(current.copy(profiles = nextList))
        return true
    }

    @Synchronized
    fun duplicateProfile(id: String): WireGuardProfile? {
        val current = _state.value
        val source = current.profiles.firstOrNull { it.id == id } ?: return null
        val copy = source.copy(
            id = UUID.randomUUID().toString(),
            name = "${source.name} (Bản sao)",
            updatedAtMs = System.currentTimeMillis()
        )
        persist(current.copy(profiles = current.profiles + copy))
        return copy
    }

    @Synchronized
    fun deleteProfile(id: String): Boolean {
        val current = _state.value
        val nextList = current.profiles.filterNot { it.id == id }
        if (nextList.size == current.profiles.size) return false
        val nextActive = if (current.activeProfileId == id) nextList.firstOrNull()?.id else current.activeProfileId
        persist(WireGuardProfilesState(profiles = nextList, activeProfileId = nextActive))
        return true
    }

    @Synchronized
    fun setActiveProfile(id: String): Boolean {
        val current = _state.value
        if (current.profiles.none { it.id == id }) return false
        persist(current.copy(activeProfileId = id))
        return true
    }

    private fun loadInternal(): WireGuardProfilesState {
        val raw = prefs.getString(KEY_PROFILES_JSON, null)
        val activeId = prefs.getString(KEY_ACTIVE_ID, null)
        return decodeProfilesJson(raw, activeId)
    }

    private fun persist(next: WireGuardProfilesState) {
        prefs.edit {
            putString(KEY_PROFILES_JSON, encodeProfilesJson(next.profiles))
            putString(KEY_ACTIVE_ID, next.activeProfileId)
        }
        _state.value = next
    }

    companion object {
        private const val PREFS_NAME = "ldp_wg_profiles"
        private const val KEY_PROFILES_JSON = "profiles_json"
        private const val KEY_ACTIVE_ID = "active_profile_id"

        fun migrateFromLegacySingle(
            existing: WireGuardProfilesState,
            legacyName: String,
            legacyConfigText: String,
            nowMs: Long = System.currentTimeMillis(),
            idProvider: () -> String = { UUID.randomUUID().toString() }
        ): WireGuardProfilesState {
            if (existing.profiles.isNotEmpty() || legacyConfigText.isBlank()) return existing
            val cleanName = legacyName.trim().ifBlank { "WireGuard.conf" }
            val profile = WireGuardProfile(
                id = idProvider(),
                name = cleanName,
                regionTag = "",
                configText = legacyConfigText.trim(),
                updatedAtMs = nowMs
            )
            return WireGuardProfilesState(profiles = listOf(profile), activeProfileId = profile.id)
        }

        fun encodeProfilesJson(profiles: List<WireGuardProfile>): String {
            val arr = JSONArray()
            for (p in profiles) {
                arr.put(
                    JSONObject()
                        .put("id", p.id)
                        .put("name", p.name)
                        .put("regionTag", p.regionTag)
                        .put("configText", p.configText)
                        .put("updatedAtMs", p.updatedAtMs)
                )
            }
            return arr.toString()
        }

        fun decodeProfilesJson(rawJson: String?, activeId: String?): WireGuardProfilesState {
            if (rawJson.isNullOrBlank()) return WireGuardProfilesState()
            val list = runCatching {
                val arr = JSONArray(rawJson)
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val id = obj.optString("id").trim()
                        val configText = obj.optString("configText")
                        if (id.isBlank() || configText.isBlank()) continue
                        add(
                            WireGuardProfile(
                                id = id,
                                name = obj.optString("name").trim().ifBlank { "WireGuard ${i + 1}" },
                                regionTag = obj.optString("regionTag").trim(),
                                configText = configText,
                                updatedAtMs = obj.optLong("updatedAtMs", 0L)
                            )
                        )
                    }
                }
            }.getOrDefault(emptyList())
            val resolvedActive = list.firstOrNull { it.id == activeId }?.id ?: list.firstOrNull()?.id
            return WireGuardProfilesState(profiles = list, activeProfileId = resolvedActive)
        }
    }
}
