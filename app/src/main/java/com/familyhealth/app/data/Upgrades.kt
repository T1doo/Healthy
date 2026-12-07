package com.familyhealth.app.data

import com.familyhealth.app.AppContainer

/** One-time changes to a person's data when a new version first opens. Each runs once per phone. */
object Upgrades {
    suspend fun run(c: AppContainer) {
        val done = c.settings.upgradedTo()
        if (done < 1) {
            // Mood became a default check-in.
            if (c.plan.habit("mood")?.enabled == false) c.plan.setHabitEnabled("mood", true)
            c.settings.setUpgradedTo(1)
        }
        if (done < 2) {
            // "睡觉" used to ask the same question as "心情"; give it its own line, unless the person changed it.
            c.plan.habit("sleep")?.takeIf { it.prompt == "今天过得怎么样？" }?.let {
                c.plan.saveHabit(it.copy(prompt = "该睡啦，放下手机早点休息"))
            }
            c.settings.setUpgradedTo(2)
        }
        if (done < 3) {
            // 今天 now lists items in the person's own order (long-press to drag). Number them in
            // the order they showed until now, so nothing jumps around after the update. A fresh
            // install skips this: its items come from the cloud with their order already.
            if (done >= 2) {
                val shown = c.plan.habitList().sortedWith(
                    compareBy({ com.familyhealth.app.ui.partOf(it.firstTime).ordinal }, { it.firstTime ?: java.time.LocalTime.MAX }, { it.sort }),
                )
                c.plan.renumber(shown)
            }
            c.settings.setUpgradedTo(3)
        }
    }
}
