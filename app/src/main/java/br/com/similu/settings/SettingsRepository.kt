package br.com.similu.settings

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.simIluDataStore by preferencesDataStore(name = "similu_settings")

data class PersistedSettings(
    val decimalSeparator: String = "Vírgula",
    val fixedDialuxScale: Boolean = true,
    val customMaximumLux: Float = 10f,
    val defaultMf: Float = 0.8f,
    val defaultFlux: Float = 1f,
    val refinedGrid: Boolean = false,
    val normalDelayMs: Int = 2000,
    val rotationDelayMs: Int = 300,
    val themeMode: String = "Sistema"
)

class SettingsRepository(private val context: Context) {
    private object Keys {
        val decimal = stringPreferencesKey("decimal_separator")
        val fixedScale = booleanPreferencesKey("fixed_dialux_scale")
        val maxLux = floatPreferencesKey("custom_maximum_lux")
        val mf = floatPreferencesKey("default_mf")
        val flux = floatPreferencesKey("default_flux")
        val refined = booleanPreferencesKey("refined_grid")
        val normalDelay = intPreferencesKey("normal_delay_ms")
        val rotationDelay = intPreferencesKey("rotation_delay_ms")
        val themeMode = stringPreferencesKey("theme_mode")
    }

    val settings: Flow<PersistedSettings> = context.simIluDataStore.data.map { p ->
        PersistedSettings(
            p[Keys.decimal] ?: "Vírgula",
            p[Keys.fixedScale] ?: true,
            p[Keys.maxLux] ?: 10f,
            p[Keys.mf] ?: 0.8f,
            p[Keys.flux] ?: 1f,
            p[Keys.refined] ?: false,
            p[Keys.normalDelay] ?: 2000,
            p[Keys.rotationDelay] ?: 300,
            p[Keys.themeMode] ?: "Sistema"
        )
    }

    suspend fun update(transform: (PersistedSettings) -> PersistedSettings) {
        context.simIluDataStore.edit { p ->
            val old = PersistedSettings(
                p[Keys.decimal] ?: "Vírgula", p[Keys.fixedScale] ?: true,
                p[Keys.maxLux] ?: 10f, p[Keys.mf] ?: 0.8f, p[Keys.flux] ?: 1f,
                p[Keys.refined] ?: false, p[Keys.normalDelay] ?: 2000, p[Keys.rotationDelay] ?: 300, p[Keys.themeMode] ?: "Sistema"
            )
            val next = transform(old)
            p[Keys.decimal] = next.decimalSeparator
            p[Keys.fixedScale] = next.fixedDialuxScale
            p[Keys.maxLux] = next.customMaximumLux
            p[Keys.mf] = next.defaultMf
            p[Keys.flux] = next.defaultFlux
            p[Keys.refined] = next.refinedGrid
            p[Keys.normalDelay] = next.normalDelayMs
            p[Keys.rotationDelay] = next.rotationDelayMs
            p[Keys.themeMode] = next.themeMode
        }
    }
}
