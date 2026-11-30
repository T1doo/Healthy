package com.familyhealth.app

import android.app.Application
import android.content.Context
import com.familyhealth.app.data.AppDatabase
import com.familyhealth.app.data.CheckInRepository
import com.familyhealth.app.data.PlanRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import com.familyhealth.app.data.SettingsStore
import com.familyhealth.app.reminder.Reminders

class HealthyApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        Reminders.createChannel(this)
        com.familyhealth.app.reminder.RingService.createChannel(this)
        container.scope.launch {
            container.plan.seedIfEmpty(container.settings.current())
        }
        com.familyhealth.app.cloud.CloudSync(this, container, container.scope).start()
    }
}

/** Holds the app's single instances; screens and receivers get them from here. */
class AppContainer(context: Context) {
    private val db = AppDatabase.create(context)
    val repository = CheckInRepository(db.checkIns())
    val plan = PlanRepository(db.habits(), db.entries())
    val settings = SettingsStore(context)
    val cloud = com.familyhealth.app.cloud.Cloud(context)

    /** For work that should outlive a screen, like saving after a notification tap. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
}

val Context.container: AppContainer
    get() = (applicationContext as HealthyApp).container
