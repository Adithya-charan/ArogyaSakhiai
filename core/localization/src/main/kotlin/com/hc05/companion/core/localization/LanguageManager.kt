package com.hc05.companion.core.localization

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.hc05.companion.core.model.AppLanguage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private val Context.languageDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "hc05_localization_datastore"
)

/**
 * Offline language preference manager backed by Jetpack DataStore.
 * Supports temporary preview overrides during onboarding demos without altering saved settings.
 */
class LanguageManager(context: Context) {
    private val appContext = context.applicationContext
    private val dataStore = appContext.languageDataStore
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // Synchronous read of legacy SharedPreferences provides an instant fallback before first DataStore load.
    private val legacyPrefs =
        appContext.getSharedPreferences(LEGACY_PREFS_NAME, Context.MODE_PRIVATE)

    @Volatile
    private var persistedLanguage: AppLanguage = AppLanguage.fromCode(
        legacyPrefs.getString(KEY_LANGUAGE_CODE_STR, AppLanguage.ENGLISH.code)
    )

    private val _currentLanguage = MutableStateFlow(persistedLanguage)
    val currentLanguage: StateFlow<AppLanguage> = _currentLanguage.asStateFlow()

    /**
     * Loads the persisted language from Jetpack DataStore (migrating legacy prefs if present).
     */
    suspend fun awaitInitialized(): AppLanguage {
        val storedCode = dataStore.data.map { it[KEY_LANGUAGE_CODE] }.first()
        val resolved = if (storedCode != null) {
            AppLanguage.fromCode(storedCode)
        } else {
            val legacyCode = legacyPrefs.getString(KEY_LANGUAGE_CODE_STR, null)
            val fallback = AppLanguage.fromCode(legacyCode)
            if (legacyCode != null) {
                dataStore.edit { it[KEY_LANGUAGE_CODE] = fallback.code }
            }
            fallback
        }
        persistedLanguage = resolved
        _currentLanguage.value = resolved
        return resolved
    }

    /**
     * Permanently updates and persists the chosen application language offline.
     */
    fun setLanguage(language: AppLanguage) {
        persistedLanguage = language
        _currentLanguage.value = language
        ioScope.launch {
            // Written to the small preferences file first, so a restart straight after a voice command still opens in this language.
            legacyPrefs.edit().putString(KEY_LANGUAGE_CODE_STR, language.code).commit()
            dataStore.edit { prefs ->
                prefs[KEY_LANGUAGE_CODE] = language.code
            }
        }
    }

    /**
     * Applies a temporary in-memory language change (used in Demo mode without persisting).
     */
    fun setTemporaryPreviewLanguage(language: AppLanguage) {
        _currentLanguage.value = language
    }

    /**
     * Restores the persisted language after a temporary Demo preview ends.
     */
    fun restorePersistedLanguage() {
        _currentLanguage.value = persistedLanguage
    }

    companion object {
        private const val LEGACY_PREFS_NAME = "hc05_localization_prefs"
        private const val KEY_LANGUAGE_CODE_STR = "selected_language_code"
        private val KEY_LANGUAGE_CODE = stringPreferencesKey("selected_language_code")
    }
}
