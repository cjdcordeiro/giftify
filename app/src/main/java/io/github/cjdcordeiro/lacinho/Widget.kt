package io.github.cjdcordeiro.lacinho

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import java.time.LocalDate
import java.time.ZoneId

/** The next celebrations on the home screen. The taller it's made, the more it shows. */
class Widget : AppWidgetProvider() {
    /** Besides the usual calls, this runs after midnight and when the phone's clock, time zone or language changes. */
    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action !in ownActions) refreshWidgets(context)
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = refreshWidgets(context)
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) = refreshWidgets(context)
}

private val ownActions = setOf(
    AppWidgetManager.ACTION_APPWIDGET_UPDATE, AppWidgetManager.ACTION_APPWIDGET_OPTIONS_CHANGED, AppWidgetManager.ACTION_APPWIDGET_DELETED,
    AppWidgetManager.ACTION_APPWIDGET_ENABLED, AppWidgetManager.ACTION_APPWIDGET_DISABLED, AppWidgetManager.ACTION_APPWIDGET_RESTORED,
)

fun refreshWidgets(context: Context) {
    val manager = AppWidgetManager.getInstance(context) ?: return // a device without home screen widgets
    val ids = manager.getAppWidgetIds(ComponentName(context, Widget::class.java))
    if (ids.isEmpty()) return
    val today = LocalDate.now()
    val upcoming = Store.data.upcoming(today)
    for (id in ids) {
        val size = manager.getAppWidgetOptions(id)
        // Launchers report the height when the phone is on its side as the smallest one, and upright as the largest.
        fun views(height: String) = widgetViews(context, upcoming, today, size.getInt(height).takeIf { it > 0 } ?: 110)
        manager.updateAppWidget(id, RemoteViews(views(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT), views(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)))
    }
    // "Tomorrow" is wrong after midnight. This doesn't wake the phone: it runs once someone could be looking.
    context.getSystemService(AlarmManager::class.java).set(
        AlarmManager.RTC, today.plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(),
        PendingIntent.getBroadcast(context, 0, Intent(context, Widget::class.java), PendingIntent.FLAG_IMMUTABLE),
    )
}

// How tall things in res/layout are, in dp at the normal text size.
private const val MARGINS = 20
private const val NEXT_ROW = 72
private const val ROW = 48

/** How many celebrations fit, and whether the first one has room to be larger, like on the timeline. */
fun widgetRows(height: Int, fontScale: Float): Pair<Int, Boolean> {
    val room = height - MARGINS
    val large = room >= NEXT_ROW * fontScale
    val rows = if (large) 1 + ((room - NEXT_ROW * fontScale) / (ROW * fontScale)).toInt() else 1
    return rows.coerceAtMost(12) to large
}

private fun widgetViews(context: Context, upcoming: List<Upcoming>, today: LocalDate, height: Int): RemoteViews {
    val res = context.resources
    val widget = RemoteViews(context.packageName, R.layout.widget)
    val open = Intent(context, MainActivity::class.java)
    widget.setOnClickPendingIntent(android.R.id.background, PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_IMMUTABLE))
    widget.setViewVisibility(R.id.widget_empty, if (upcoming.isEmpty()) View.VISIBLE else View.GONE)
    widget.setTextViewText(R.id.widget_empty, res.getString(if (Store.data.people.isEmpty()) R.string.welcome_title else R.string.no_dates))

    val (rows, large) = widgetRows(height, res.configuration.fontScale)
    widget.removeAllViews(R.id.widget_rows) // the home screen may reuse what it already shows
    upcoming.take(rows).forEachIndexed { i, u ->
        val next = i == 0 && large
        val row = RemoteViews(context.packageName, if (next) R.layout.widget_next else R.layout.widget_row)
        val countdown = countdown(res, today, u.date)
        row.setTextViewText(R.id.widget_day, u.date.format(res, "d"))
        row.setTextViewText(R.id.widget_month, u.date.format(res, "MMM"))
        if (i > 0 && upcoming[i - 1].date == u.date) row.setViewVisibility(R.id.widget_date, View.INVISIBLE)
        row.setTextViewText(R.id.widget_name, u.person.name)
        if (next) {
            row.setTextViewText(R.id.widget_occasion, u.occasion(res))
            // With the app locked, no word about gifts, like in reminders: anyone can see the home screen.
            val gifts = if (Lock.enabled) "" else ", " + Store.data.giftSummary(res, u.person, today).lowercase()
            row.setTextViewText(R.id.widget_detail, countdown.replaceFirstChar(Char::uppercase) + gifts)
        } else row.setTextViewText(R.id.widget_occasion, "${u.occasion(res)} · $countdown")
        val person = Intent(open).putExtra(EXTRA_PERSON, u.person.id)
        row.setOnClickPendingIntent(
            R.id.widget_row,
            // Android tells these apart by number, not by who's in them.
            PendingIntent.getActivity(context, (u.person.id + u.celebration).hashCode(), person, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT),
        )
        widget.addView(R.id.widget_rows, row)
    }
    return widget
}
