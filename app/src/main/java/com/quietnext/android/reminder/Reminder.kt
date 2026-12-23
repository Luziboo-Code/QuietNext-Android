package com.quietnext.android.reminder

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.quietnext.android.MainActivity
import com.quietnext.android.QuietNextApp
import com.quietnext.android.R
import com.quietnext.android.data.CalendarEventEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

object ReminderScheduler {
    const val CHANNEL_ID = "quietnext_reminders"
    const val EXTRA_EVENT_ID = "event_id"
    const val EXTRA_OPEN_CALENDAR = "open_calendar"

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "QuietNext 提醒",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "日历活动与日期提醒"
        }
        manager.createNotificationChannel(channel)
    }

    @SuppressLint("MissingPermission")
    fun schedule(context: Context, event: CalendarEventEntity) {
        val reminderAt = event.reminderAt ?: return
        if (event.completed) {
            cancel(context, event.id)
            return
        }
        if (reminderAt <= System.currentTimeMillis() - 60_000L) return
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            event.id.hashCode(),
            Intent(context, ReminderReceiver::class.java).apply {
                putExtra(EXTRA_EVENT_ID, event.id)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()
        if (canExact) {
            runCatching {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, reminderAt, pendingIntent)
            }.onFailure {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, reminderAt, pendingIntent)
            }
        } else {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, reminderAt, pendingIntent)
        }
    }

    fun cancel(context: Context, eventId: String) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            eventId.hashCode(),
            Intent(context, ReminderReceiver::class.java).apply {
                putExtra(EXTRA_EVENT_ID, eventId)
            },
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        ) ?: return
        alarmManager.cancel(pendingIntent)
    }

    fun rescheduleAll(context: Context) {
        val app = context.applicationContext as? QuietNextApp ?: return
        CoroutineScope(Dispatchers.IO).launch {
            val events = runCatching { app.container.database.eventDao().getPendingReminders() }.getOrDefault(emptyList())
            events.forEach { event -> schedule(context, event) }
        }
    }

    fun notify(context: Context, event: CalendarEventEntity) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        ensureChannel(context)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_CALENDAR, true)
            putExtra(EXTRA_EVENT_ID, event.id)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            event.id.hashCode() + 17,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_quietnext)
            .setContentTitle(event.title.ifBlank { "QuietNext 提醒" })
            .setContentText(event.note.ifBlank { "日历活动提醒" })
            .setStyle(NotificationCompat.BigTextStyle().bigText(event.note.ifBlank { event.title }))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()
        NotificationManagerCompat.from(context).notify(event.id.hashCode(), notification)
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val eventId = intent.getStringExtra(ReminderScheduler.EXTRA_EVENT_ID) ?: return
        val app = context.applicationContext as? QuietNextApp ?: return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val event = app.container.database.eventDao().getById(eventId)
                if (event != null && !event.completed && event.reminderAt != null) {
                    ReminderScheduler.notify(context, event)
                }
            } finally {
                pending.finish()
            }
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            ReminderScheduler.rescheduleAll(context)
        }
    }
}
