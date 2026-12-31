package io.github.cjdcordeiro.lacinho

import android.app.AlarmManager
import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import android.view.View
import android.view.View.MeasureSpec.EXACTLY
import android.view.View.MeasureSpec.makeMeasureSpec
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate
import java.time.MonthDay
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xhdpi")
class WidgetTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val manager = AppWidgetManager.getInstance(app)
    private val soon = LocalDate.now().plusDays(3)
    private fun birthday(day: LocalDate, year: Int? = null) = listOf(Celebration(Occasion.BIRTHDAY, MonthDay.from(day), year))
    private val ana = Person(id = "ana", name = "Ana", celebrations = birthday(soon, 1990))
    private val rui = Person(id = "rui", name = "Rui Tavares", celebrations = birthday(soon))
    private val ze = Person(id = "ze", name = "Zé", celebrations = birthday(soon.plusDays(20)))
    private val lamp = Gift(personIds = setOf("ana"), name = "Reading lamp")

    private fun add(height: Int = 220) = shadowOf(manager).createWidget(Widget::class.java, R.layout.widget).also { resize(it, height) }

    private fun resize(id: Int, height: Int) {
        manager.updateAppWidgetOptions(id, Bundle().apply {
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, height)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, height)
        })
        refreshWidgets(app)
    }

    private fun texts(view: View): List<String> = when {
        view.visibility != View.VISIBLE -> emptyList()
        view is ViewGroup -> (0 until view.childCount).flatMap { texts(view.getChildAt(it)) }
        else -> listOfNotNull((view as? TextView)?.text?.toString()?.ifEmpty { null })
    }

    private fun shown(id: Int) = texts(shadowOf(manager).getViewFor(id))

    /** Draws the widget at its size, and checks that every row is whole. */
    private fun draw(id: Int, height: Int, name: String) {
        val view = shadowOf(manager).getViewFor(id)
        val density = app.resources.displayMetrics.density
        val (w, h) = (300 * density).toInt() to (height * density).toInt()
        view.measure(makeMeasureSpec(w, EXACTLY), makeMeasureSpec(h, EXACTLY))
        view.layout(0, 0, w, h)
        val rows = view.findViewById<View>(R.id.widget_rows)
        assertTrue("$name: rows end at ${rows.bottom} of $h", rows.bottom <= h - view.paddingBottom)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        val file = File("build/reports/screenshots/$name.png").apply { parentFile!!.mkdirs() }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun showsWhatFits() {
        Store.update { Data(listOf(ze, rui, ana), listOf(lamp)) }
        val id = add()
        val (day, month) = soon.format(app.resources, "d") to soon.format(app.resources, "MMM")
        val turns = "Birthday, turns ${soon.year - 1990}"
        val later = soon.plusDays(20)
        assertEquals(
            // Rui's date is the same as Ana's, so it isn't said again.
            listOf(day, month, "Ana", turns, "In 3 days, 1 gift idea", "Rui Tavares", "Birthday · in 3 days") +
                listOf(later.format(app.resources, "d"), later.format(app.resources, "MMM"), "Zé", "Birthday · in 23 days"),
            shown(id),
        )
        draw(id, 220, "widget")
        resize(id, 110)
        assertEquals(listOf(day, month, "Ana", turns, "In 3 days, 1 gift idea"), shown(id))
        draw(id, 110, "widget-medium")
        resize(id, 70)
        assertEquals(listOf(day, month, "Ana", "$turns · in 3 days"), shown(id))
        draw(id, 70, "widget-small")
    }

    @Test @Config(qualifiers = "+night") fun darkTheme() {
        Store.update { Data(listOf(ze, rui, ana), listOf(lamp)) }
        draw(add(), 220, "widget-dark")
    }

    @Test @Config(fontScale = 1.5f) fun largeTextShowsFewerRows() {
        Store.update { Data(listOf(ze, rui, ana), listOf(lamp)) }
        for (height in listOf(110, 220, 400)) draw(add(height), height, "widget-large-text-$height")
    }

    @Test fun followsTheListAndTheLock() {
        val id = add()
        assertEquals(listOf("Who do you give gifts to?"), shown(id))
        Store.update { withPerson(ana.copy(celebrations = emptyList())) }
        assertEquals(listOf("No dates yet"), shown(id))
        Store.update { withPerson(ana).withGift(lamp) }
        assertTrue("In 3 days, 1 gift idea" in shown(id))
        Lock.enable(true)
        assertTrue("$id: ${shown(id)}", "In 3 days" in shown(id) && shown(id).none { "gift" in it })
        Lock.enable(false)
        assertTrue("In 3 days, 1 gift idea" in shown(id))
    }

    @Test fun tappingOpensThePerson() {
        Store.update { Data(listOf(ana, ze)) }
        val rows = shadowOf(manager).getViewFor(add()).findViewById<ViewGroup>(R.id.widget_rows)
        rows.getChildAt(1).performClick()
        assertEquals("ze", shadowOf(app).nextStartedActivity.getStringExtra(EXTRA_PERSON))
        rows.getChildAt(0).performClick()
        assertEquals("ana", shadowOf(app).nextStartedActivity.getStringExtra(EXTRA_PERSON))
    }

    @Test fun refreshesAfterMidnight() {
        add()
        val midnight = LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        fun alarms() = shadowOf(app.getSystemService(AlarmManager::class.java)).scheduledAlarms.filter { it.triggerAtMs == midnight }
        assertEquals(AlarmManager.RTC, alarms().single().type)
        Widget().onReceive(app, Intent(Intent.ACTION_TIMEZONE_CHANGED))
        assertEquals(1, alarms().size)
    }
}
