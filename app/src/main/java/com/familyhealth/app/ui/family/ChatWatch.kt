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
import com.familyhealth.app.cloud.FamilyState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Watches the family chat while the app is running: keeps the unread count for the tab badge and,
 * when the app is in the background, shows a notification for new messages from family.
 * [com.familyhealth.app.push.FamilyLink] keeps the process alive in the background; if the phone still
 * killed it, the last notified id is remembered so messages that arrived meanwhile are shown on restart.
 */
object ChatWatch {
    private const val CHANNEL = "family-chat"
    private const val NOTIFY_ID = 4242
    private val _unread = MutableStateFlow(0)
    val unread: StateFlow<Int> = _unread

    /** The chat is on screen: no badge, no notifications. */
    @Volatile var open = false
    /** The app is in the foreground (any screen). */
    @Volatile var foreground = false
    @Volatile private var lastNotified = 0L
    private var prefs: android.content.SharedPreferences? = null

    private fun remember(id: Long) {
        if (id <= lastNotified) return
        lastNotified = id
        prefs?.edit()?.putLong("chat", id)?.apply()
    }

    fun seen(lastId: Long) {
        _unread.value = 0
        remember(lastId)
    }

    fun start(context: Context, c: AppContainer) {
        createChannel(context)
        prefs = context.getSharedPreferences("family-link", Context.MODE_PRIVATE)
        lastNotified = prefs?.getLong("chat", 0L) ?: 0L
        c.scope.launch {
            c.cloud.family.collectLatest { st ->
                val fam = (st as? FamilyState.In)?.family ?: run { _unread.value = 0; return@collectLatest }
                refresh(context, c, first = true)
                kotlinx.coroutines.coroutineScope {
                    launch { c.cloud.chatChanges(fam.id).collect { refresh(context, c) } }
                    launch { while (true) { kotlinx.coroutines.delay(60_000); refresh(context, c) } }
                    launch { com.familyhealth.app.push.FamilyLink.pokes.collect { refresh(context, c) } }
                }
            }
        }
    }

    private suspend fun refresh(context: Context, c: AppContainer, first: Boolean = false) {
        // The chat on screen shows new messages itself; but "open" stays true when the user leaves the app with the chat showing.
        if (open && foreground) return
        runCatching { _unread.value = c.cloud.unreadCount() }
        if (first && lastNotified == 0L) {
            // First run on this phone: don't notify about old history, only about what arrives from now on.
            remember(runCatching { c.cloud.messages(limit = 1).lastOrNull()?.id }.getOrNull() ?: 0L)
            return
        }
        val fresh = runCatching { c.cloud.newFromOthers(lastNotified) }.getOrNull() ?: return
        if (fresh.isEmpty()) return
        remember(fresh.last().id)
        // After a restart, catch up on what came in while the app was closed, but not on anything stale.
        val shown = if (first) fresh.filter { it.createdAt.isAfter(java.time.Instant.now().minusSeconds(12 * 3600)) } else fresh
        if (!foreground && shown.isNotEmpty()) notify(context, c, shown)
    }

    private fun notify(context: Context, c: AppContainer, msgs: List<com.familyhealth.app.cloud.Message>) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val fam = c.cloud.familyNow ?: return
        fun who(m: com.familyhealth.app.cloud.Message) = if (m.kind == com.familyhealth.app.cloud.Message.AI) "豚豚" else fam.member(m.userId)?.name ?: "家人"
        val open = PendingIntent.getActivity(
            context, NOTIFY_ID,
            Intent(context, MainActivity::class.java).putExtra(com.familyhealth.app.reminder.Briefing.EXTRA_OPEN, "family")
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val style = NotificationCompat.InboxStyle()
        msgs.takeLast(5).forEach { style.addLine("${who(it)}：${it.preview()}") }
        val last = msgs.last()
        val count = _unread.value.coerceAtLeast(msgs.size)
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(0xFF5DBB63.toInt())
            .setContentTitle(if (count > 1) "${fam.name}（$count 条新消息）" else fam.name)
            .setContentText("${who(last)}：${last.preview()}")
            .setStyle(style)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(NOTIFY_ID, n)
    }

    /** Sample notifications for the CI screenshots: a chat message, a check-in and the quiet background one. */
    internal fun demoNotify(context: Context) {
        createChannel(context)
        com.familyhealth.app.push.FamilyLink.createChannel(context)
        val nm = NotificationManagerCompat.from(context)
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        nm.notify(com.familyhealth.app.push.FamilyLink.NOTIFY_ID, com.familyhealth.app.push.FamilyLink.buildNotification(context))
        val lines = listOf("妈妈：[打卡] 康复训练 ✓", "妈妈：今天脚踝没那么肿了", "爸爸：[表情]")
        val style = NotificationCompat.InboxStyle().also { s -> lines.forEach { s.addLine(it) } }
        nm.notify(
            NOTIFY_ID,
            NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setColor(0xFF5DBB63.toInt())
                .setContentTitle("我们家（3 条新消息）")
                .setContentText(lines.last())
                .setStyle(style)
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .build(),
        )
    }

    fun clearNotification(context: Context) = NotificationManagerCompat.from(context).cancel(NOTIFY_ID)

    private fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = context.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) != null) return
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "家庭群消息", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "家人在群里发的新消息"
        })
    }
}
