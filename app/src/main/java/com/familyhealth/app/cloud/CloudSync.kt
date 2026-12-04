package com.familyhealth.app.cloud

import android.content.Context
import com.familyhealth.app.AppContainer
import com.familyhealth.app.data.Detail
import com.familyhealth.app.data.Habits
import com.familyhealth.app.ui.answerOf
import com.familyhealth.app.ui.tasksFor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.time.LocalDate

/**
 * Shares today's check-ins with the family while signed in: keeps the group space up to
 * date and posts a card to the chat when an item is finished.
 */
@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class CloudSync(private val context: Context, private val c: AppContainer, private val scope: CoroutineScope) {
    private val prefs = context.getSharedPreferences("cloud_sync", Context.MODE_PRIVATE)

    /** Ticks at each new day so the shared day rolls over at midnight. */
    private val today = flow {
        while (true) {
            emit(LocalDate.now())
            delay(60_000)
        }
    }.distinctUntilChanged()

    fun start() {
        syncTodos()
        scope.launch {
            // Learn which family we are in once at start; screens refresh it later as needed.
            if (c.cloud.session.value != null) runCatching { c.cloud.refreshFamily() }
        }
        scope.launch {
            c.cloud.family.filterIsInstance<FamilyState.In>()
                .map { it.family.id }
                .distinctUntilChanged()
                .flatMapLatest { today }
                .flatMapLatest { day ->
                    combine(c.plan.allHabits, c.repository.day(day), c.settings.settings) { habits, checks, settings ->
                        Triple(day, tasksFor(habits, checks, day) to habits.firstOrNull { it.isWater && it.enabled }, Pair(checks, settings))
                    }
                }
                .debounce(1500)
                .collect { (day, tasksAndWater, rest) ->
                    val (tasks, water) = tasksAndWater
                    val (checks, settings) = rest
                    val uid = c.cloud.userId ?: return@collect
                    // Only items the person shares with the family; private ones stay on the phone.
                    val rows = tasks.filter { it.habit.familyVisible }.map { t ->
                        SharedCheck(
                            uid, day, t.habit.id, t.habit.name, t.habit.icon, t.habit.color,
                            t.count, t.habit.target, answerOf(t).orEmpty(), t.habit.detail,
                            if (t.habit.detail == Detail.MOOD) checks.lastOrNull { it.itemId == t.habit.id && it.value >= 0 }?.value else null,
                        )
                    }.toMutableList()
                    if (water != null && water.familyVisible) {
                        val ml = checks.filter { it.itemId == Habits.WATER }.sumOf { it.value }
                        rows += SharedCheck(uid, day, water.id, water.name, water.icon, water.color, ml, settings.waterGoalMl, "", water.detail)
                    }
                    runCatching { c.cloud.pushCheckins(day, rows) }
                    postCards(day, tasks.filter { it.habit.familyVisible })
                }
        }
    }

    /** Keeps the family-visible to-dos in step: open ones, and ones finished within a week. */
    private fun syncTodos() = scope.launch {
        c.cloud.family.filterIsInstance<FamilyState.In>()
            .map { it.family.id }
            .distinctUntilChanged()
            .flatMapLatest { c.plan.todos }
            .debounce(1500)
            .collect { todos ->
                val uid = c.cloud.userId ?: return@collect
                val since = LocalDate.now().minusDays(7)
                val rows = todos
                    .filter { it.shared && (!it.done || (it.localDate ?: LocalDate.now()) >= since) }
                    .map { SharedTodo(uid, it.id, it.title, it.body, it.localDate, it.minute, it.important, it.done) }
                runCatching { c.cloud.pushTodos(rows) }
            }
    }

    /** Posts a card for each item finished since last time; the first pass of a day only remembers. */
    private suspend fun postCards(day: LocalDate, tasks: List<com.familyhealth.app.ui.TaskState>) {
        val key = "posted_$day"
        val seenBefore = prefs.contains(key)
        val posted = prefs.getStringSet(key, emptySet()).orEmpty().toMutableSet()
        val newlyDone = tasks.filter { it.done && it.habit.id !in posted }
        if (!seenBefore || !c.cloud.shareCards) {
            posted += newlyDone.map { it.habit.id }
        } else {
            for (t in newlyDone) {
                val meta = JSONObject()
                    .put("habit", t.habit.id).put("name", t.habit.name).put("icon", t.habit.icon)
                    .put("color", t.habit.color).put("count", t.count).put("target", t.habit.target)
                    .put("day", day.toString())
                val ok = runCatching { c.cloud.sendCheckin(meta, answerOf(t).orEmpty()) }.isSuccess
                if (ok) posted += t.habit.id
            }
        }
        // Forget old days so the store stays small.
        val edit = prefs.edit()
        prefs.all.keys.filter { it.startsWith("posted_") && it != key }.forEach { edit.remove(it) }
        edit.putStringSet(key, posted).apply()
    }
}
