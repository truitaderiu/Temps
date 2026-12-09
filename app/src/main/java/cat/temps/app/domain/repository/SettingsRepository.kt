package cat.temps.app.domain.repository

import cat.temps.app.domain.model.UserSettings
import cat.temps.app.domain.model.WindUnit
import kotlinx.coroutines.flow.Flow

interface SettingsRepository {
    fun observeSettings(): Flow<UserSettings>
    suspend fun getSettings(): UserSettings
    suspend fun setWindUnit(unit: WindUnit)
    suspend fun setXemaOverrideEnabled(enabled: Boolean)
}
