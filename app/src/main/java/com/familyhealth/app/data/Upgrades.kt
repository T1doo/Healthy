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
    }
}
