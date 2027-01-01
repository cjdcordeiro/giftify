package io.github.cjdcordeiro.lacinho

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import io.github.cjdcordeiro.lacinho.Occasion.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant
import java.time.LocalDate
import java.time.MonthDay

@RunWith(RobolectricTestRunner::class)
class CalendarTest {
    private val res = ApplicationProvider.getApplicationContext<Application>().resources
    private val today = LocalDate.of(2027, 1, 10)
    private fun export(vararg people: Person, on: LocalDate = today) =
        Data(people.toList(), listOf(Gift(personIds = setOf("a"), name = "Scarf"))).toCalendar(res, on, Instant.parse("2027-01-10T09:30:00Z"))
    private fun ana(vararg c: Celebration, name: String = "Ana") = Person("a", name, c.toList())
    private fun String.values(key: String) = replace("\r\n ", "").split("\r\n").filter { it.startsWith(key) }.map { it.removePrefix(key) }

    @Test fun aBirthdayRepeatsEveryYear() {
        val lines = export(ana(Celebration(BIRTHDAY, MonthDay.of(5, 12), 1990))).split("\r\n")
        assertTrue(lines[5].matches(Regex("UID:[0-9a-f-]{36}@lacinho")))
        assertEquals(
            listOf(
                "BEGIN:VCALENDAR", "VERSION:2.0", "PRODID:-//Lacinho//Lacinho//EN", "CALSCALE:GREGORIAN",
                "BEGIN:VEVENT", "DTSTAMP:20270110T093000Z", "DTSTART;VALUE=DATE:20270512", "RRULE:FREQ=YEARLY",
                "SUMMARY:Ana: Birthday", "TRANSP:TRANSPARENT", "END:VEVENT", "END:VCALENDAR", "",
            ),
            lines.filterNot { it.startsWith("UID:") },
        )
    }

    @Test fun leapDaysFallOnTheLastOfFebruary() {
        val file = export(ana(Celebration(BIRTHDAY, MonthDay.of(2, 29))))
        assertEquals(listOf("20270228"), file.values("DTSTART;VALUE=DATE:"))
        assertEquals(listOf("FREQ=YEARLY;BYMONTH=2;BYMONTHDAY=-1"), file.values("RRULE:"))
    }

    @Test fun movingDaysAreWrittenOneByOne() {
        val file = export(ana(Celebration(EASTER)))
        assertEquals(listOf("20270328", "20280416", "20290401", "20300421", "20310413"), file.values("DTSTART;VALUE=DATE:"))
        assertTrue(file.values("RRULE:").isEmpty())
        // Eid al-Fitr comes twice in 2033.
        val eid = export(ana(Celebration(EID_AL_FITR)), on = LocalDate.of(2032, 6, 1))
        assertEquals(2, eid.values("DTSTART;VALUE=DATE:2033").size)
        assertEquals(5, eid.values("UID:").distinct().size)
    }

    @Test fun everyOccasionIsExported() {
        for (o in entries) {
            val c = Celebration(o, MonthDay.of(6, 1).takeIf { o.asksDate })
            assertEquals(o.name, if (o.asksDate || o == CHRISTMAS || o == VALENTINES) 1 else CALENDAR_YEARS, export(ana(c)).values("UID:").size)
        }
    }

    @Test fun exportingAgainKeepsTheSameEvents() {
        val people = arrayOf(ana(Celebration(CHRISTMAS), Celebration(EASTER)), Person("b", "Ana", listOf(Celebration(CHRISTMAS))))
        val first = export(*people).values("UID:")
        assertEquals(first.size, first.distinct().size)
        val nextYear = export(*people, on = today.plusYears(1)).values("UID:")
        assertEquals(first.size - 1, nextYear.count { it in first }) // one Easter has passed
    }

    @Test fun namesAreEscapedAndLongLinesFolded() {
        val name = "Zoë, \\; \n" + "🎁".repeat(40)
        val file = export(ana(Celebration(CHRISTMAS), name = name))
        assertTrue(file.split("\r\n").all { it.encodeToByteArray().size <= 75 })
        assertEquals(listOf("Zoë\\, \\\\\\; \\n" + "🎁".repeat(40) + ": Christmas"), file.values("SUMMARY:"))
    }
}
