package com.familyhealth.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.LocalTime

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/** Font size choices in 我的. */
enum class FontSize(val label: String, val scale: Float) {
    Normal("标准", 1.0f),
    Large("大", 1.15f),
    ExtraLarge("特大", 1.32f),
}

data class Settings(
    val name: String = "",
    val enabledGroups: Set<String> = Habits.defaultEnabled,
    val times: Map<String, LocalTime> = emptyMap(),
    val cupMl: Int = 200,
    val waterGoalMl: Int = 1500,
    val fontSize: FontSize = FontSize.Normal,
) {
    fun timeOf(item: DailyItem): LocalTime = times[item.id] ?: item.defaultTime

    /** Items shown on 今天, ordered by their reminder time. */
    val activeItems: List<DailyItem>
        get() = Habits.items.filter { it.groupId in enabledGroups }.sortedBy { timeOf(it) }

    val waterEnabled: Boolean get() = Habits.WATER in enabledGroups
}

class SettingsStore(private val context: Context) {
    private object Keys {
        val name = stringPreferencesKey("name")
        val groups = stringSetPreferencesKey("enabled_groups")
        val cup = intPreferencesKey("cup_ml")
        val goal = intPreferencesKey("water_goal_ml")
        val font = stringPreferencesKey("font_size")
        fun time(itemId: String) = intPreferencesKey("time_$itemId")
    }

    val settings: Flow<Settings> = context.dataStore.data.map { p ->
        Settings(
            name = p[Keys.name] ?: "",
            enabledGroups = p[Keys.groups] ?: Habits.defaultEnabled,
            times = Habits.items.mapNotNull { item ->
                p[Keys.time(item.id)]?.let { m -> item.id to LocalTime.of(m / 60, m % 60) }
            }.toMap(),
            cupMl = p[Keys.cup] ?: 200,
            waterGoalMl = p[Keys.goal] ?: 1500,
            fontSize = p[Keys.font]?.let { v -> FontSize.entries.firstOrNull { it.name == v } } ?: FontSize.Normal,
        )
    }

    suspend fun current(): Settings = settings.first()

    suspend fun setName(name: String) = context.dataStore.edit { it[Keys.name] = name.trim() }

    suspend fun setGroupEnabled(groupId: String, enabled: Boolean) = context.dataStore.edit { p ->
        val now = p[Keys.groups] ?: Habits.defaultEnabled
        p[Keys.groups] = if (enabled) now + groupId else now - groupId
    }

    suspend fun setTime(itemId: String, time: LocalTime) =
        context.dataStore.edit { it[Keys.time(itemId)] = time.hour * 60 + time.minute }

    suspend fun setCupMl(ml: Int) = context.dataStore.edit { it[Keys.cup] = ml }

    suspend fun setFontSize(size: FontSize) = context.dataStore.edit { it[Keys.font] = size.name }
}
