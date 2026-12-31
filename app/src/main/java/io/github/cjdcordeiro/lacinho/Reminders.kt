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
import android.content.res.Resources
import android.os.Build
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

// Ten days always hold a weekend and six working days, enough to choose a gift and have it delivered.
const val DEFAULT_DAYS_AHEAD = 10
private val LATER_REMINDERS = listOf(3L, 0L)
private const val IDEAS_SHOWN = 5 // Android cuts a longer list
private val REMIND_AT = LocalTime.of(9, 0)
const val EXTRA_PERSON = "person"

private fun prefs(context: Context) = context.getSharedPreferences("reminders", Context.MODE_PRIVATE)

/** How many days before a celebration the first reminder comes. */
fun daysAhead(context: Context) = prefs(context).getInt("daysAhead", DEFAULT_DAYS_AHEAD)
fun setDaysAhead(context: Context, days: Int) = prefs(context).edit().putInt("daysAhead", days).apply()

/**
 * Celebrations whose reminder day falls after [lastCheck], so days with the phone off are caught up. Each comes once, however
 * many of its reminders are due. [daysThen] is what [daysAhead] was at that check: asking for more notice also brings in the
 * celebrations that are already closer than that.
 */
fun dueReminders(data: Data, lastCheck: LocalDate, today: LocalDate, daysAhead: Int = DEFAULT_DAYS_AHEAD, daysThen: Int = daysAhead): List<Upcoming> =
    data.upcoming(today).filter { u ->
        fun due(days: Long, daysThen: Long = days) = u.date > lastCheck.plusDays(daysThen) && u.date <= today.plusDays(days)
        // Someone who wants 2 days' notice isn't told 3 days before.
        due(daysAhead.toLong(), minOf(daysAhead, daysThen).toLong()) || LATER_REMINDERS.any { it < daysAhead && due(it) }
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
        val prefs = prefs(context)
        val daysAhead = daysAhead(context)
        val today = LocalDate.now()
        val lastCheck = prefs.getString("lastCheck", null)?.let(LocalDate::parse) ?: today.minusDays(1)
        // Android shows at most 50 notifications from one app.
        dueReminders(Store.data, lastCheck, today, daysAhead, prefs.getInt("daysThen", DEFAULT_DAYS_AHEAD)).take(50).forEach { notify(context, it, today) }
        prefs.edit().putString("lastCheck", today.toString()).putInt("daysThen", daysAhead).apply()
    }
}

fun canNotify(context: Context) = Build.VERSION.SDK_INT < 33 ||
    context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

/** What a reminder says under its title, and the ideas it lists when nothing is bought yet. */
fun reminderText(res: Resources, data: Data, person: Person, today: LocalDate): Pair<String, List<String>> {
    if (data.giftsReady(person, today) > 0) return data.giftSummary(res, person, today) to emptyList()
    val ideas = data.ideasFor(person).map { it.name }
    if (ideas.isEmpty()) return res.getString(R.string.reminder_nothing) to emptyList()
    val more = ideas.size - IDEAS_SHOWN
    return "${res.getString(R.string.reminder_ideas)} ${ideas.take(IDEAS_SHOWN).joinToString()}" to
        ideas.take(IDEAS_SHOWN) + if (more > 0) listOf(res.getQuantityString(R.plurals.reminder_more, more, more)) else emptyList()
}

private fun reminderId(u: Upcoming) = (u.person.id + u.celebration).hashCode()

/** Writes the reminders already on the screen again, without a sound, for when the app lock changes what they may say. */
fun refreshReminders(context: Context, today: LocalDate = LocalDate.now()) {
    val manager = context.getSystemService(NotificationManager::class.java)
    val current = Store.data.upcoming(today).filter { it.date <= today.plusDays(30) }.associateBy(::reminderId) // 30 is the earliest reminder
    for (shown in manager.activeNotifications) {
        val u = current[shown.id]
        if (u == null) manager.cancel(shown.id) else notify(context, u, today, quiet = true)
    }
}

private fun notify(context: Context, u: Upcoming, today: LocalDate, quiet: Boolean = false) {
    val res = context.resources
    val manager = context.getSystemService(NotificationManager::class.java)
    manager.createNotificationChannel(
        NotificationChannel("celebrations", res.getString(R.string.reminder_channel), NotificationManager.IMPORTANCE_DEFAULT),
    )
    val id = reminderId(u)
    val open = Intent(context, MainActivity::class.java).putExtra(EXTRA_PERSON, u.person.id)
    // With the app locked, a reminder says nothing about gifts: anyone can read it without unlocking.
    val (text, ideas) = if (Lock.enabled) null to emptyList() else reminderText(res, Store.data, u.person, today)
    val list = if (ideas.isEmpty()) null else Notification.InboxStyle().also { style ->
        style.addLine(res.getString(R.string.reminder_ideas))
        ideas.forEach(style::addLine)
    }
    manager.notify(
        id,
        Notification.Builder(context, "celebrations")
            .setSmallIcon(R.drawable.ic_loop)
            .setContentTitle(res.getString(R.string.reminder_title, u.person.name, u.celebration.label(res), countdown(res, today, u.date)))
            .setContentText(text)
            .setStyle(list)
            .setContentIntent(PendingIntent.getActivity(context, id, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            .setAutoCancel(true)
            .setOnlyAlertOnce(quiet)
            .build(),
    )
}

fun ideasSaved(res: Resources, count: Int): String =
    if (count == 0) res.getString(R.string.no_ideas) else res.getQuantityString(R.plurals.gift_ideas, count, count)
