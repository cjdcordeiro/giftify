package io.github.cjdcordeiro.lacinho

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

// Ten days always hold a weekend and six working days, enough to choose a gift and have it delivered.
private val DAYS_BEFORE = listOf(10L, 3L, 0L)
private const val IDEAS_SHOWN = 5 // Android cuts a longer list
private val REMIND_AT = LocalTime.of(9, 0)
const val EXTRA_PERSON = "person"

/** Celebrations whose reminder day falls after [lastCheck], so days with the phone off are caught up. */
fun dueReminders(data: Data, lastCheck: LocalDate, today: LocalDate): List<Upcoming> =
    data.upcoming(today).filter { u ->
        DAYS_BEFORE.any { u.date.minusDays(it) > lastCheck && u.date.minusDays(it) <= today }
    }

fun scheduleReminders(context: Context, now: LocalDateTime = LocalDateTime.now()) {
    val today = now.with(REMIND_AT)
    val next = if (now < today) today else today.plusDays(1)
    val intent = PendingIntent.getBroadcast(context, 0, Intent(context, ReminderReceiver::class.java), PendingIntent.FLAG_IMMUTABLE)
    context.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(
        AlarmManager.RTC_WAKEUP, next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), intent,
    )
}

/** Runs every morning, and after a restart or an app update. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        scheduleReminders(context)
        // Without permission, leave the reminders due so they show once it's granted.
        if (!canNotify(context)) return
        val prefs = context.getSharedPreferences("reminders", Context.MODE_PRIVATE)
        val today = LocalDate.now()
        val lastCheck = prefs.getString("lastCheck", null)?.let(LocalDate::parse) ?: today.minusDays(1)
        // Android shows at most 50 notifications from one app.
        dueReminders(Store.data, lastCheck, today).take(50).forEach { notify(context, it, today) }
        prefs.edit().putString("lastCheck", today.toString()).apply()
    }
}

fun canNotify(context: Context) = Build.VERSION.SDK_INT < 33 ||
    context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

/** What a reminder says under its title, and the ideas it lists when nothing is bought yet. */
fun reminderText(data: Data, person: Person, today: LocalDate): Pair<String, List<String>> {
    if (data.giftsReady(person, today) > 0) return data.giftSummary(person, today) to emptyList()
    val ideas = data.ideasFor(person).map { it.name }
    if (ideas.isEmpty()) return "Nothing bought yet, and no gift ideas saved" to emptyList()
    val more = ideas.size - IDEAS_SHOWN
    return "Nothing bought yet. Your ideas: ${ideas.take(IDEAS_SHOWN).joinToString()}" to
        ideas.take(IDEAS_SHOWN) + if (more > 0) listOf("and $more more") else emptyList()
}

private fun notify(context: Context, u: Upcoming, today: LocalDate) {
    val manager = context.getSystemService(NotificationManager::class.java)
    manager.createNotificationChannel(
        NotificationChannel("celebrations", "Upcoming celebrations", NotificationManager.IMPORTANCE_DEFAULT),
    )
    val id = (u.person.id + u.celebration).hashCode()
    val open = Intent(context, MainActivity::class.java).putExtra(EXTRA_PERSON, u.person.id)
    // With the app locked, a reminder says nothing about gifts: anyone can read it without unlocking.
    val (text, ideas) = if (Lock.enabled) null to emptyList() else reminderText(Store.data, u.person, today)
    val list = if (ideas.isEmpty()) null else Notification.InboxStyle().also { style ->
        style.addLine("Nothing bought yet. Your ideas:")
        ideas.forEach(style::addLine)
    }
    manager.notify(
        id,
        Notification.Builder(context, "celebrations")
            .setSmallIcon(R.drawable.ic_loop)
            .setContentTitle("${u.person.name}: ${u.celebration.label} ${countdown(today, u.date)}")
            .setContentText(text)
            .setStyle(list)
            .setContentIntent(PendingIntent.getActivity(context, id, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            .setAutoCancel(true)
            .build(),
    )
}

fun ideasSaved(count: Int) = when (count) {
    0 -> "No gift ideas yet"
    1 -> "1 gift idea"
    else -> "$count gift ideas"
}
