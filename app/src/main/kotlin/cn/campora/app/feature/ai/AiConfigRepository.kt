package cn.campora.app.feature.ai

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import cn.campora.app.data.KeyStoreAesGcmVault
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Context.aiSettingsDataStore by preferencesDataStore(name = "campora_ai_settings")

/** Stores non-sensitive AI configuration in DataStore and the BYOK API Key exclusively in
 *  [KeyStoreAesGcmVault] (Android Keystore AES-256-GCM). Never logs or uploads the API key. */
internal class AiConfigRepository(
    context: Context,
    scope: CoroutineScope
) {
    private val appContext = context.applicationContext
    private val apiKeyVault = KeyStoreAesGcmVault(
        context = appContext,
        prefsName = VAULT_PREFS_NAME,
        keyAlias = VAULT_KEY_ALIAS
    )

    private val _config = MutableStateFlow(AiConfig())
    val config: StateFlow<AiConfig> = _config.asStateFlow()

    private val _hasApiKey = MutableStateFlow(false)
    val hasApiKey: StateFlow<Boolean> = _hasApiKey.asStateFlow()

    private val _apiKeyPreview = MutableStateFlow("")
    val apiKeyPreview: StateFlow<String> = _apiKeyPreview.asStateFlow()

    init {
        scope.launch {
            appContext.aiSettingsDataStore.data.map { prefs ->
                val scopes = prefs[KEY_SCOPES]
                    ?.mapNotNull { name -> runCatching { AiContextScope.valueOf(name) }.getOrNull() }
                    ?.toSet()
                    ?: emptySet()
                AiConfig(
                    enabled = prefs[KEY_ENABLED] ?: true,
                    protocol = runCatching {
                        AiProtocol.valueOf(prefs[KEY_PROTOCOL] ?: AiProtocol.OPENAI_COMPATIBLE.name)
                    }.getOrDefault(AiProtocol.OPENAI_COMPATIBLE),
                    baseUrl = prefs[KEY_BASE_URL] ?: "https://api.openai.com/v1",
                    model = prefs[KEY_MODEL] ?: "gpt-4o-mini",
                    autoGenerateTitle = prefs[KEY_AUTO_TITLE] ?: true,
                    authorizedScopes = scopes,
                    userPrefs = AiUserPrefs(
                        campus = prefs[KEY_PREF_CAMPUS].orEmpty(),
                        major = prefs[KEY_PREF_MAJOR].orEmpty(),
                        grade = prefs[KEY_PREF_GRADE].orEmpty(),
                        keywords = prefs[KEY_PREF_KEYWORDS].orEmpty()
                    )
                )
            }.collect { _config.value = it }
        }
        scope.launch(Dispatchers.IO) {
            refreshKeyState()
        }
    }

    suspend fun saveConfig(
        enabled: Boolean,
        baseUrl: String,
        model: String,
        userPrefs: AiUserPrefs
    ) = withContext(Dispatchers.IO) {
        appContext.aiSettingsDataStore.edit { prefs ->
            prefs[KEY_ENABLED] = enabled
            prefs[KEY_BASE_URL] = baseUrl.trim().trimEnd('/')
            prefs[KEY_MODEL] = model.trim()
            prefs[KEY_PREF_CAMPUS] = userPrefs.campus.trim()
            prefs[KEY_PREF_MAJOR] = userPrefs.major.trim()
            prefs[KEY_PREF_GRADE] = userPrefs.grade.trim()
            prefs[KEY_PREF_KEYWORDS] = userPrefs.keywords.trim()
        }
    }

    suspend fun setEnabled(enabled: Boolean) = withContext(Dispatchers.IO) {
        appContext.aiSettingsDataStore.edit { it[KEY_ENABLED] = enabled }
    }

    suspend fun setAutoGenerateTitle(enabled: Boolean) = withContext(Dispatchers.IO) {
        appContext.aiSettingsDataStore.edit { it[KEY_AUTO_TITLE] = enabled }
    }

    suspend fun setModel(model: String) = withContext(Dispatchers.IO) {
        val clean = model.trim()
        if (clean.isNotEmpty()) {
            appContext.aiSettingsDataStore.edit { it[KEY_MODEL] = clean }
        }
    }

    suspend fun setScopeAuthorized(scope: AiContextScope, authorized: Boolean) = withContext(Dispatchers.IO) {
        appContext.aiSettingsDataStore.edit { prefs ->
            val current = prefs[KEY_SCOPES]?.toMutableSet() ?: mutableSetOf()
            if (authorized) current.add(scope.name) else current.remove(scope.name)
            prefs[KEY_SCOPES] = current
        }
    }

    suspend fun saveApiKey(rawKey: String) = withContext(Dispatchers.IO) {
        val clean = sanitizeApiKey(rawKey)
        if (clean.isEmpty()) {
            clearApiKey()
            return@withContext
        }
        apiKeyVault.writeString(VAULT_API_KEY_FIELD, clean, VAULT_AAD)
        refreshKeyState(clean)
    }

    suspend fun readApiKey(): String? = withContext(Dispatchers.IO) {
        apiKeyVault.readString(VAULT_API_KEY_FIELD, VAULT_AAD)
            ?.let(::sanitizeApiKey)
            ?.takeIf { it.isNotBlank() }
    }

    suspend fun clearApiKey() = withContext(Dispatchers.IO) {
        apiKeyVault.remove(VAULT_API_KEY_FIELD)
        _hasApiKey.value = false
        _apiKeyPreview.value = ""
    }

    private fun refreshKeyState(known: String? = null) {
        val key = known ?: apiKeyVault.readString(VAULT_API_KEY_FIELD, VAULT_AAD)
        _hasApiKey.value = !key.isNullOrBlank()
        _apiKeyPreview.value = maskKey(key.orEmpty())
    }

    private fun maskKey(key: String): String {
        if (key.isBlank()) return ""
        return if (key.length <= 8) "••••"
        else "${key.take(4)}••••${key.takeLast(4)}"
    }

    companion object {
        private const val VAULT_PREFS_NAME = "campora_ai_key_vault"
        private const val VAULT_KEY_ALIAS = "campora_ai_byok_aes_key"
        private const val VAULT_API_KEY_FIELD = "api_key_cipher"
        private val VAULT_AAD = "campora:ai:byok:v1".toByteArray(Charsets.UTF_8)

        private val KEY_ENABLED = booleanPreferencesKey("ai_enabled")
        private val KEY_PROTOCOL = stringPreferencesKey("ai_protocol")
        private val KEY_BASE_URL = stringPreferencesKey("ai_base_url")
        private val KEY_MODEL = stringPreferencesKey("ai_model")
        private val KEY_AUTO_TITLE = booleanPreferencesKey("ai_auto_generate_title")
        private val KEY_SCOPES = stringSetPreferencesKey("ai_authorized_scopes")
        private val KEY_PREF_CAMPUS = stringPreferencesKey("ai_pref_campus")
        private val KEY_PREF_MAJOR = stringPreferencesKey("ai_pref_major")
        private val KEY_PREF_GRADE = stringPreferencesKey("ai_pref_grade")
        private val KEY_PREF_KEYWORDS = stringPreferencesKey("ai_pref_keywords")

        private val invisibleChars = Regex("[\\u0000-\\u001F\\u007F\\u200B-\\u200F\\uFEFF]")
        private val bearerPrefix = Regex("^(?:bearer\\s+)+", RegexOption.IGNORE_CASE)

        /** Strips invisible copy/paste characters, whitespace, and accidental `Bearer ` prefixes. */
        internal fun sanitizeApiKey(raw: String): String =
            raw.replace(invisibleChars, "")
                .trim()
                .replace(bearerPrefix, "")
                .trim()
    }
}
