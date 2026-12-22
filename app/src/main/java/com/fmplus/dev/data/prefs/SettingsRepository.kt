package com.fmplus.dev.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.fmplus.dev.data.model.RemoteProfile
import com.fmplus.dev.data.model.RemoteType
import com.fmplus.dev.data.model.SortMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.UUID

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "fmplus_settings")

/** Настройки приложения, хранимые в Jetpack DataStore. */
data class AppSettings(
    val devUnlocked: Boolean = false,
    val showHidden: Boolean = false,
    val showSystem: Boolean = false,
    val httpLogging: Boolean = false,
    val shizukuLogging: Boolean = false,
    val rootEnabled: Boolean = false,
    val useRoot: Boolean = false,
    val sortMode: SortMode = SortMode.NAME_ASC,
    val remoteProfiles: List<RemoteProfile> = emptyList(),
    val safTreeUri: String? = null
)

class SettingsRepository(private val context: Context) {

    val settings: Flow<AppSettings> = context.dataStore.data
        .catch { e ->
            if (e is IOException) emit(emptyPreferences()) else throw e
        }
        .map { prefs ->
            AppSettings(
                devUnlocked = prefs[KEY_DEV_UNLOCKED] ?: false,
                showHidden = prefs[KEY_SHOW_HIDDEN] ?: false,
                showSystem = prefs[KEY_SHOW_SYSTEM] ?: false,
                httpLogging = prefs[KEY_HTTP_LOGGING] ?: false,
                shizukuLogging = prefs[KEY_SHIZUKU_LOGGING] ?: false,
                rootEnabled = prefs[KEY_ROOT_ENABLED] ?: false,
                useRoot = prefs[KEY_USE_ROOT] ?: false,
                sortMode = runCatching { SortMode.valueOf(prefs[KEY_SORT_MODE] ?: SortMode.NAME_ASC.name) }
                    .getOrDefault(SortMode.NAME_ASC),
                remoteProfiles = decodeProfiles(prefs[KEY_PROFILES]),
                safTreeUri = prefs[KEY_SAF_TREE]
            )
        }

    suspend fun setDevUnlocked(value: Boolean) = putBoolean(KEY_DEV_UNLOCKED, value)
    suspend fun setShowHidden(value: Boolean) = putBoolean(KEY_SHOW_HIDDEN, value)
    suspend fun setShowSystem(value: Boolean) = putBoolean(KEY_SHOW_SYSTEM, value)
    suspend fun setHttpLogging(value: Boolean) = putBoolean(KEY_HTTP_LOGGING, value)
    suspend fun setShizukuLogging(value: Boolean) = putBoolean(KEY_SHIZUKU_LOGGING, value)
    suspend fun setRootEnabled(value: Boolean) = putBoolean(KEY_ROOT_ENABLED, value)
    suspend fun setUseRoot(value: Boolean) = putBoolean(KEY_USE_ROOT, value)

    suspend fun setSortMode(mode: SortMode) {
        context.dataStore.edit { it[KEY_SORT_MODE] = mode.name }
    }

    suspend fun setSafTree(uri: String?) {
        context.dataStore.edit { prefs ->
            if (uri == null) prefs.remove(KEY_SAF_TREE) else prefs[KEY_SAF_TREE] = uri
        }
    }

    suspend fun saveProfiles(profiles: List<RemoteProfile>) {
        context.dataStore.edit { it[KEY_PROFILES] = encodeProfiles(profiles) }
    }

    suspend fun upsertProfile(profile: RemoteProfile) {
        context.dataStore.edit { prefs ->
            val list = decodeProfiles(prefs[KEY_PROFILES]).toMutableList()
            val idx = list.indexOfFirst { it.id == profile.id }
            if (idx >= 0) list[idx] = profile else list.add(profile)
            prefs[KEY_PROFILES] = encodeProfiles(list)
        }
    }

    suspend fun deleteProfile(id: String) {
        context.dataStore.edit { prefs ->
            val list = decodeProfiles(prefs[KEY_PROFILES]).filterNot { it.id == id }
            prefs[KEY_PROFILES] = encodeProfiles(list)
        }
    }

    private suspend fun putBoolean(key: Preferences.Key<Boolean>, value: Boolean) {
        context.dataStore.edit { it[key] = value }
    }

    companion object {
        private val KEY_DEV_UNLOCKED = booleanPreferencesKey("dev_unlocked")
        private val KEY_SHOW_HIDDEN = booleanPreferencesKey("show_hidden")
        private val KEY_SHOW_SYSTEM = booleanPreferencesKey("show_system")
        private val KEY_HTTP_LOGGING = booleanPreferencesKey("http_logging")
        private val KEY_SHIZUKU_LOGGING = booleanPreferencesKey("shizuku_logging")
        private val KEY_ROOT_ENABLED = booleanPreferencesKey("root_enabled")
        private val KEY_USE_ROOT = booleanPreferencesKey("use_root")
        private val KEY_SORT_MODE = stringPreferencesKey("sort_mode")
        private val KEY_PROFILES = stringPreferencesKey("remote_profiles")
        private val KEY_SAF_TREE = stringPreferencesKey("saf_tree_uri")

        fun newProfileId(): String = UUID.randomUUID().toString()

        fun encodeProfiles(profiles: List<RemoteProfile>): String {
            val arr = JSONArray()
            profiles.forEach { p ->
                arr.put(
                    JSONObject()
                        .put("id", p.id)
                        .put("name", p.name)
                        .put("type", p.type.name)
                        .put("host", p.host)
                        .put("port", p.port)
                        .put("path", p.path)
                        .put("username", p.username)
                        .put("password", p.password)
                        .put("anonymous", p.anonymous)
                )
            }
            return arr.toString()
        }

        fun decodeProfiles(json: String?): List<RemoteProfile> {
            if (json.isNullOrBlank()) return emptyList()
            return try {
                val arr = JSONArray(json)
                (0 until arr.length()).mapNotNull { i ->
                    val o = arr.optJSONObject(i) ?: return@mapNotNull null
                    val type = runCatching { RemoteType.valueOf(o.optString("type", RemoteType.HTTP.name)) }
                        .getOrDefault(RemoteType.HTTP)
                    RemoteProfile(
                        id = o.optString("id").ifBlank { newProfileId() },
                        name = o.optString("name", type.label),
                        type = type,
                        host = o.optString("host", ""),
                        port = o.optInt("port", type.defaultPort),
                        path = o.optString("path", "/").ifBlank { "/" },
                        username = o.optString("username", ""),
                        password = o.optString("password", ""),
                        anonymous = o.optBoolean("anonymous", false)
                    )
                }
            } catch (_: Throwable) {
                emptyList()
            }
        }
    }
}
