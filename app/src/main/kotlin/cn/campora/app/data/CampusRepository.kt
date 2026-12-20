package cn.campora.app.data

import cn.campora.app.school.api.SchoolProviders

import android.content.Context
import androidx.datastore.core.DataMigration
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import cn.campora.app.design.AppIconOption
import cn.campora.app.design.CampusDesignTheme
import cn.campora.app.feature.home.DailyChannelPolicy
import cn.campora.app.feature.home.DailyDestination
import cn.campora.app.school.CampusSchools

/** Drop just the obsolete override, including an explicit false, on first settings read. */
internal object GlassSettingsMigration : DataMigration<Preferences> {
    private val obsoleteKey = booleanPreferencesKey("liquid_glass_reduce_transparency")

    override suspend fun shouldMigrate(currentData: Preferences) = obsoleteKey in currentData

    override suspend fun migrate(currentData: Preferences): Preferences =
        currentData.toMutablePreferences().apply { remove(obsoleteKey) }.toPreferences()

    override suspend fun cleanUp() = Unit
}

private val Context.settings by preferencesDataStore(
    name = "campus_settings",
    produceMigrations = { listOf(GlassSettingsMigration) }
)

fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
fun JSONArray?.ints(): List<Int> = if (this == null) emptyList() else (0 until length()).map { getInt(it) }
fun JSONObject.text(key: String): String = optString(key, "").takeUnless { it == "null" }.orEmpty()

class CampusRepository(private val context: Context) {
    val theme = context.settings.data.catch { e -> if (e is java.io.IOException) emit(emptyPreferences()) else throw e }.map { it[stringPreferencesKey("theme")] ?: "system" }
    internal val school = context.settings.data.map { CampusSchools.resolve(it[stringPreferencesKey("school")] ?: "none") }

    // Preserve old verified BUPT identities if they predate the explicit school preference.
    // Never overwrite an explicit "none" or any newly selected school.
    internal suspend fun migrateVerifiedSchool(id: String) {
        if (!CampusSchools.isSelected(id)) return
        context.settings.edit {
            val key = stringPreferencesKey("school")
            if (it[key] == null) it[key] = id
        }
    }

    suspend fun setSchool(value: String) {
        require(CampusSchools.find(value) != null)
        context.settings.edit { it[stringPreferencesKey("school")] = value }
    }

    val campus = context.settings.data.map { settings ->
        val provider = SchoolProviders.resolve(settings[stringPreferencesKey("school")].orEmpty())
        CampusSchools.selectedCampus(provider.school, settings[stringPreferencesKey(provider.campusKey)].orEmpty())
            .ifBlank { provider.defaultCampus }
    }
    internal val designTheme = context.settings.data.catch { e -> if (e is java.io.IOException) emit(emptyPreferences()) else throw e }.map {
        CampusDesignTheme.fromId(it[stringPreferencesKey("tab_bar_style")] ?: it[stringPreferencesKey("design_theme")] ?: it[stringPreferencesKey("navigation_style")])
    }

    internal suspend fun setDesignTheme(value: CampusDesignTheme) {
        context.settings.edit {
            it[stringPreferencesKey("tab_bar_style")] = value.id
            it.remove(stringPreferencesKey("design_theme"))
            it.remove(stringPreferencesKey("navigation_style"))
        }
    }

    val haptics = context.settings.data.map { it[booleanPreferencesKey("haptics_enabled")] ?: true }
    suspend fun setHaptics(value: Boolean) {
        context.settings.edit { it[booleanPreferencesKey("haptics_enabled")] = value }
    }

    val appIcon = context.settings.data.map { AppIconOption.fromId(it[stringPreferencesKey("app_icon")]) }
    internal val dailyChannels = context.settings.data.catch { e -> if (e is java.io.IOException) emit(emptyPreferences()) else throw e }.map {
        val provider = SchoolProviders.resolve(it[stringPreferencesKey("school")].orEmpty())
        DailyChannelPolicy.forSchool(it[stringPreferencesKey(provider.channelKey)], provider)
    }

    internal suspend fun setDailyChannels(schoolId: String, channels: List<DailyDestination>) {
        val provider = SchoolProviders.resolve(schoolId)
        require(channels.isNotEmpty() && channels.all { it in provider.channels })
        context.settings.edit { settings ->
            if (settings[stringPreferencesKey("school")] == schoolId) {
                settings[stringPreferencesKey(provider.channelKey)] = DailyChannelPolicy.encode(channels)
            }
        }
    }

    // Synchronous launch flag eliminates cold-start race / DataStore flush delay that flashed Welcome.
    private val launchPrefs by lazy { context.getSharedPreferences("campora_launch_flags", Context.MODE_PRIVATE) }

    internal fun isOnboardingSeenSync(): Boolean =
        launchPrefs.getBoolean("account_onboarding_seen", false)

    internal fun markAccountOnboardingSeenSync() {
        launchPrefs.edit().putBoolean("account_onboarding_seen", true).commit()
    }

    internal val accountOnboardingSeen = context.settings.data.catch { e -> if (e is java.io.IOException) emit(emptyPreferences()) else throw e }.map {
        val dsSeen = it[booleanPreferencesKey("account_onboarding_seen")] ?: false
        val syncSeen = isOnboardingSeenSync()
        if (dsSeen && !syncSeen) {
            markAccountOnboardingSeenSync()
        }
        dsSeen || syncSeen
    }

    internal suspend fun markAccountOnboardingSeen() {
        markAccountOnboardingSeenSync()
        context.settings.edit { it[booleanPreferencesKey("account_onboarding_seen")] = true }
    }

    suspend fun setTheme(value: String) {
        context.settings.edit { it[stringPreferencesKey("theme")] = value }
    }

    suspend fun setCampus(schoolId: String, value: String) {
        val provider = SchoolProviders.resolve(schoolId)
        require(provider.school.campuses.any { it.first == value })
        context.settings.edit { settings ->
            if (settings[stringPreferencesKey("school")] == schoolId) {
                settings[stringPreferencesKey(provider.campusKey)] = value
            }
        }
    }

    suspend fun setAppIcon(value: AppIconOption) {
        context.settings.edit { it[stringPreferencesKey("app_icon")] = value.id }
    }

    suspend fun reference(asset: String): JSONObject = withContext(Dispatchers.IO) { context.assets.open(asset).bufferedReader().use { JSONObject(it.readText()) } }
}
