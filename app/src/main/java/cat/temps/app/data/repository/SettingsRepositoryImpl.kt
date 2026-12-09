package cat.temps.app.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import cat.temps.app.domain.model.UserSettings
import cat.temps.app.domain.model.WindUnit
import cat.temps.app.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.tempsSettingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "temps_user_settings",
)

class SettingsRepositoryImpl(
    private val dataStore: DataStore<Preferences>,
) : SettingsRepository {

    constructor(context: Context) : this(context.applicationContext.tempsSettingsDataStore)

    override fun observeSettings(): Flow<UserSettings> =
        dataStore.data
            .catch { cause ->
                if (cause is IOException) {
                    emit(emptyPreferences())
                } else {
                    throw cause
                }
            }
            .map { prefs -> prefs.toUserSettings() }

    override suspend fun getSettings(): UserSettings = observeSettings().first()

    override suspend fun setWindUnit(unit: WindUnit) {
        dataStore.edit { prefs ->
            prefs[KEY_WIND_UNIT] = unit.name
        }
    }

    override suspend fun setXemaOverrideEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_XEMA_OVERRIDE_ENABLED] = enabled
        }
    }

    private fun Preferences.toUserSettings(): UserSettings {
        val rawUnit = this[KEY_WIND_UNIT]
        val windUnit = rawUnit?.let { name ->
            WindUnit.entries.firstOrNull { it.name == name }
        } ?: WindUnit.KMH

        val xemaEnabled = this[KEY_XEMA_OVERRIDE_ENABLED] ?: true

        return UserSettings(
            windUnit = windUnit,
            xemaOverrideEnabled = xemaEnabled,
        )
    }

    companion object {
        private val KEY_WIND_UNIT = stringPreferencesKey("wind_unit")
        private val KEY_XEMA_OVERRIDE_ENABLED = booleanPreferencesKey("xema_override_enabled")
    }
}
