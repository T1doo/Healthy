package com.familyhealth.app

import android.app.Application
import android.content.Context
import com.familyhealth.app.data.AppDatabase
import com.familyhealth.app.data.CheckInRepository
import com.familyhealth.app.data.SettingsStore
import com.familyhealth.app.reminder.Reminders

class HealthyApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        Reminders.createChannel(this)
    }
}

/** Holds the app's single instances; screens and receivers get them from here. */
class AppContainer(context: Context) {
    private val db = AppDatabase.create(context)
    val repository = CheckInRepository(db.checkIns())
    val settings = SettingsStore(context)
}

val Context.container: AppContainer
    get() = (applicationContext as HealthyApp).container
