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
    /** See [com.familyhealth.app.ui.components.Avatars] for the format. */
    val avatar: String = "",
    /** The one switch that pauses every reminder. */
    val remindersOn: Boolean = true,
    /** How a reminder that is switched on for the first time alerts: [Remind.NOTIFY] or [Remind.RING]. */
    val defaultRemind: Int = Remind.NOTIFY,
    /** Quiet hours, minutes of the day; notifications are held back, ring-mode items still ring. */
    val quietOn: Boolean = false,
    val quietFrom: Int = 22 * 60,
    val quietTo: Int = 7 * 60,
) {
    /** True when [minute] of the day falls in quiet hours. */
    fun isQuiet(minute: Int): Boolean {
        if (!quietOn || quietFrom == quietTo) return false
        return if (quietFrom < quietTo) minute in quietFrom until quietTo else minute >= quietFrom || minute < quietTo
    }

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
        val avatar = stringPreferencesKey("avatar")
        val remindersOn = androidx.datastore.preferences.core.booleanPreferencesKey("reminders_on")
        val defaultRemind = intPreferencesKey("default_remind")
        val quietOn = androidx.datastore.preferences.core.booleanPreferencesKey("quiet_on")
        val quietFrom = intPreferencesKey("quiet_from")
        val quietTo = intPreferencesKey("quiet_to")
        val permsAsked = androidx.datastore.preferences.core.booleanPreferencesKey("perms_asked")
        val upgraded = intPreferencesKey("upgraded_to")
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
            avatar = p[Keys.avatar] ?: "",
            remindersOn = p[Keys.remindersOn] ?: true,
            defaultRemind = p[Keys.defaultRemind] ?: Remind.NOTIFY,
            quietOn = p[Keys.quietOn] ?: false,
            quietFrom = p[Keys.quietFrom] ?: (22 * 60),
            quietTo = p[Keys.quietTo] ?: (7 * 60),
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

    suspend fun setAvatar(spec: String) = context.dataStore.edit { it[Keys.avatar] = spec }

    suspend fun setWaterGoal(ml: Int) = context.dataStore.edit { it[Keys.goal] = ml.coerceIn(500, 5000) }

    suspend fun setRemindersOn(on: Boolean) = context.dataStore.edit { it[Keys.remindersOn] = on }

    suspend fun setDefaultRemind(mode: Int) = context.dataStore.edit { it[Keys.defaultRemind] = mode }

    suspend fun setQuiet(on: Boolean, from: Int, to: Int) = context.dataStore.edit {
        it[Keys.quietOn] = on; it[Keys.quietFrom] = from; it[Keys.quietTo] = to
    }

    /** The first-launch permission page was shown once. */
    suspend fun permissionsAsked(): Boolean = context.dataStore.data.first()[Keys.permsAsked] == true
    suspend fun markPermissionsAsked() = context.dataStore.edit { it[Keys.permsAsked] = true }

    /** One-time data upgrades already run on this phone, by number. */
    suspend fun upgradedTo(): Int = context.dataStore.data.first()[Keys.upgraded] ?: 0
    suspend fun setUpgradedTo(n: Int) = context.dataStore.edit { it[Keys.upgraded] = n }
}
