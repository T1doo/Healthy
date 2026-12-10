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

class HealthyApp : Application(), coil.ImageLoaderFactory {
    /** Plays animated stickers (GIF/WebP) everywhere images are shown. */
    override fun newImageLoader(): coil.ImageLoader = coil.ImageLoader.Builder(this)
        .components {
            if (android.os.Build.VERSION.SDK_INT >= 28) add(coil.decode.ImageDecoderDecoder.Factory())
            else add(coil.decode.GifDecoder.Factory())
        }
        .crossfade(true)
        .build()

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
        container.personalSync.start()
        com.familyhealth.app.ui.family.ChatWatch.start(this, container)
        com.familyhealth.app.ui.family.CheerWatch.start(this, container)
        // Stay connected to the family in the background while signed in to one (see FamilyLink).
        com.familyhealth.app.push.FamilyLink.createChannel(this)
        container.scope.launch {
            container.cloud.family.collect { st ->
                if (st !is com.familyhealth.app.cloud.FamilyState.Unknown) com.familyhealth.app.push.FamilyLink.sync(this@HealthyApp)
            }
        }
    }
}

/** Holds the app's single instances; screens and receivers get them from here. */
class AppContainer(context: Context) {
    val db = AppDatabase.create(context)
    val repository = CheckInRepository(db.checkIns())
    val plan = PlanRepository(db.habits(), db.entries())
    val settings = SettingsStore(context)
    val cloud = com.familyhealth.app.cloud.Cloud(context)
    /** Keeps this phone's records in step with the cloud copy of the signed-in account. */
    val personalSync = com.familyhealth.app.cloud.PersonalSync(context, this)

    /**
     * For work that should outlive a screen, like saving after a notification tap.
     * A failure in one background job (a lost network, a bad cloud row) is logged instead of closing the app.
     */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + backgroundErrors)
}

/** Logs an uncaught failure in a background coroutine; the app keeps running. */
val backgroundErrors = kotlinx.coroutines.CoroutineExceptionHandler { _, e ->
    android.util.Log.w("Healthy", "background job failed", e)
}

val Context.container: AppContainer
    get() = (applicationContext as HealthyApp).container
