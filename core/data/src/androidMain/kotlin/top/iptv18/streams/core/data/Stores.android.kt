package top.iptv18.streams.core.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope

// Same DataStore files as always ("settings", "options" under files/datastore).
private val Context.settingsStore: DataStore<Preferences> by preferencesDataStore(name = "settings")
private val Context.optionsStore: DataStore<Preferences> by preferencesDataStore(name = "options")

fun SettingsRepository(context: Context): SettingsRepository = SettingsRepository(context.applicationContext.settingsStore)

fun OptionsRepository(context: Context, scope: CoroutineScope): OptionsRepository =
    OptionsRepository(context.applicationContext.optionsStore, scope)