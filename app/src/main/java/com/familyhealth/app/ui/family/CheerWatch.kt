package com.familyhealth.app.ui.family

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.familyhealth.app.AppContainer
import com.familyhealth.app.MainActivity
import com.familyhealth.app.R
import com.familyhealth.app.cloud.Cheer
import com.familyhealth.app.cloud.FamilyState
import com.familyhealth.app.cloud.cheersToMe
import com.familyhealth.app.cloud.markCheersSeen
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * Watches for cheers family members send to my check-ins while the app is running: keeps the
 * unseen ones for the 今天 page and, when the app is in the background, shows a notification.
 * Like [ChatWatch], it stays alive in the background through [com.familyhealth.app.push.FamilyLink] and
 * catches up after a restart.
 */
object CheerWatch {
    private const val CHANNEL = "family-cheers"
    private const val NOTIFY_ID = 4343
    private val _unseen = MutableStateFlow<List<Cheer>>(emptyList())
    /** Cheers to me from the last two days that I haven't dismissed yet, oldest first. */
    val unseen: StateFlow<List<Cheer>> = _unseen
    @Volatile private var lastNotified = 0L
    private var container: AppContainer? = null

    private var prefs: android.content.SharedPreferences? = null

    private fun remember(id: Long) {
        if (id <= lastNotified) return
        lastNotified = id
        prefs?.edit()?.putLong("cheer", id)?.apply()
    }

    fun start(context: Context, c: AppContainer) {
        container = c
        prefs = context.getSharedPreferences("family-link", Context.MODE_PRIVATE)
        lastNotified = prefs?.getLong("cheer", 0L) ?: 0L
        createChannel(context)
        c.scope.launch {
            c.cloud.family.collectLatest { st ->
                val fam = (st as? FamilyState.In)?.family ?: run { _unseen.value = emptyList(); return@collectLatest }
                refresh(context, c, first = true)
                kotlinx.coroutines.coroutineScope {
                    launch { c.cloud.chatChanges(fam.id).filter { it == "cheers" }.collect { refresh(context, c) } }
                    launch { while (true) { kotlinx.coroutines.delay(60_000); refresh(context, c) } }
                    launch { com.familyhealth.app.push.FamilyLink.pokes.collect { refresh(context, c) } }
                }
            }
        }
    }

    /** Hides these cheers from the 今天 page, here and on the server. */
    fun dismiss(ids: List<Long>) {
        val c = container ?: return
        _unseen.value = _unseen.value.filter { it.id !in ids }
        c.scope.launch { runCatching { c.cloud.markCheersSeen(ids) } }
    }

    private suspend fun refresh(context: Context, c: AppContainer, first: Boolean = false) {
        val recent = runCatching { c.cloud.cheersToMe(since = LocalDate.now().minusDays(1)) }.getOrNull() ?: return
        _unseen.value = recent.filter { !it.seen }
        val newest = recent.maxOfOrNull { it.id } ?: 0L
        if (first && lastNotified == 0L) {
            // First run on this phone: don't notify about what was already there.
            remember(newest)
            return
        }
        val fresh = recent.filter { it.id > lastNotified && !it.seen }
        if (fresh.isEmpty()) return
        remember(fresh.maxOf { it.id })
        if (!ChatWatch.foreground) notify(context, c, fresh)
    }

    private fun notify(context: Context, c: AppContainer, cheers: List<Cheer>) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val fam = c.cloud.familyNow ?: return
        fun line(x: Cheer) = x.sentence(fam.member(x.fromUser)?.name ?: "家人")
        val open = PendingIntent.getActivity(
            context, NOTIFY_ID,
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val all = _unseen.value.ifEmpty { cheers }
        val style = NotificationCompat.InboxStyle()
        all.takeLast(5).forEach { style.addLine(line(it)) }
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(0xFF5DBB63.toInt())
            .setContentTitle(if (all.size > 1) "家人给你的 ${all.size} 个鼓励" else "家人给你鼓励啦")
            .setContentText(line(cheers.last()))
            .setStyle(style)
            .setCategory(NotificationCompat.CATEGORY_SOCIAL)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(NOTIFY_ID, n)
    }

    fun clearNotification(context: Context) = NotificationManagerCompat.from(context).cancel(NOTIFY_ID)

    private fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = context.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) != null) return
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "家人的鼓励", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "家人给你的打卡点赞、加油或送贴纸"
        })
    }
}
