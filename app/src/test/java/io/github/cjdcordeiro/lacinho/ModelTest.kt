package io.github.cjdcordeiro.lacinho

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import io.github.cjdcordeiro.lacinho.Occasion.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate
import java.time.MonthDay

@RunWith(RobolectricTestRunner::class)
class ModelTest {
    private val today = LocalDate.of(2027, 1, 10)
    private val res = ApplicationProvider.getApplicationContext<Application>().resources
    private fun next(o: Occasion, country: String = "US", from: LocalDate = today) =
        Celebration(o).next(from, country).toString()

    @Test fun yearlyDatesRollOver() {
        assertEquals("2027-12-25", next(CHRISTMAS))
        assertEquals("2027-01-10", Celebration(OTHER, MonthDay.of(1, 10), name = "Today").next(today).toString())
        assertEquals("2028-01-09", Celebration(OTHER, MonthDay.of(1, 9), name = "Gone").next(today).toString())
    }

    @Test fun movingDatesAreRight() {
        assertEquals("2027-03-28", next(EASTER))
        assertEquals("2027-02-06", next(LUNAR_NEW_YEAR))
        assertEquals("2027-12-24", next(HANUKKAH))
        assertEquals("2026-12-04", next(HANUKKAH, from = LocalDate.of(2026, 1, 1)))
        assertEquals("2027-03-09", next(EID_AL_FITR))
        assertEquals("2027-05-16", next(EID_AL_ADHA))
        assertEquals("2027-10-29", next(DIWALI))
    }

    @Test fun parentsDaysFollowTheCountry() {
        assertEquals("2027-05-02", next(MOTHERS_DAY, "PT"))
        assertEquals("2027-05-09", next(MOTHERS_DAY, "CH"))
        assertEquals("2027-03-07", next(MOTHERS_DAY, "GB"))
        assertEquals("2027-05-30", next(MOTHERS_DAY, "FR"))
        assertEquals("2027-03-19", next(FATHERS_DAY, "PT"))
        assertEquals("2027-06-06", next(FATHERS_DAY, "CH"))
        assertEquals("2027-06-20", next(FATHERS_DAY, "US"))
    }

    @Test fun everyOccasionHasADateUnlessItAsksForOne() {
        entries.forEach { assertEquals(it.name, it.asksDate, Celebration(it).next(today) == null) }
    }

    @Test fun leapDayBirthday() {
        val c = Celebration(BIRTHDAY, MonthDay.of(2, 29), 2000)
        assertEquals("2027-02-28", c.next(today).toString())
        assertEquals("2028-02-29", c.next(LocalDate.of(2028, 1, 1)).toString())
    }

    @Test fun ageNeedsABirthYear() {
        val c = Celebration(BIRTHDAY, MonthDay.of(5, 12), 1990)
        assertEquals(36, c.age(today))
        assertEquals(37, c.age(LocalDate.of(2027, 5, 12)))
        assertNull(c.copy(year = null).age(today))
    }

    @Test fun timelineIsSoonestFirst() {
        val ana = Person(name = "Ana", celebrations = listOf(Celebration(CHRISTMAS), Celebration(BIRTHDAY, MonthDay.of(5, 12))))
        val rui = Person(name = "Rui", celebrations = listOf(Celebration(CHRISTMAS), Celebration(VALENTINES)))
        assertEquals(
            listOf("Rui 2027-02-14", "Ana 2027-05-12", "Ana 2027-12-25", "Rui 2027-12-25"),
            Data(listOf(rui, ana)).upcoming(today).map { "${it.person.name} ${it.date}" },
        )
    }

    @Test fun remindersFireOnceAndCatchUp() {
        val data = Data(listOf(Person(name = "Ana", celebrations = listOf(Celebration(BIRTHDAY, MonthDay.of(1, 20))))))
        fun due(last: String, now: String) = dueReminders(data, LocalDate.parse(last), LocalDate.parse(now)).size
        assertEquals(1, due("2027-01-09", "2027-01-10")) // 10 days before
        assertEquals(0, due("2027-01-10", "2027-01-10")) // already told
        assertEquals(0, due("2027-01-10", "2027-01-11"))
        assertEquals(1, due("2027-01-08", "2027-01-13")) // phone was off on the 10th
        assertEquals(1, due("2027-01-16", "2027-01-17")) // 3 days before
        assertEquals(1, due("2027-01-19", "2027-01-20")) // the day itself
    }

    @Test fun mergeAddsWithoutDuplicating() {
        val ana = Person(id = "a", name = "Ana", celebrations = listOf(Celebration(CHRISTMAS)))
        val mine = Data(listOf(ana), listOf(Gift(personIds = setOf("a"), name = "Scarf")))
        val other = Data(
            listOf(Person(id = "x", name = "ana", celebrations = listOf(Celebration(EASTER))), Person(id = "r", name = "Rui", celebrations = emptyList())),
            listOf(Gift(personIds = setOf("x"), name = "Scarf"), Gift(personIds = setOf("x"), name = "Book"), Gift(personIds = emptySet(), name = "Mug")),
        )
        val merged = mine.merge(other)
        assertEquals(listOf("Ana", "Rui"), merged.people.map { it.name })
        assertEquals(listOf(CHRISTMAS, EASTER), merged.person("a")!!.celebrations.map { it.occasion })
        assertEquals(listOf("Scarf", "Book"), merged.giftsFor("a").map { it.name })
        assertEquals(listOf("Mug"), merged.giftsFor(null).map { it.name })
        assertEquals(merged, merged.merge(other))
        assertTrue(merged.withoutPerson("a").giftsFor("a").isEmpty())
    }

    @Test fun sharedGiftsMergeByPerson() {
        fun person(id: String) = Person(id, id, emptyList())
        fun gift(vararg ids: String) = Gift(personIds = ids.toSet(), name = "Game")
        fun merge(mine: List<Gift>, theirs: Gift) =
            Data(listOf(person("a"), person("b")), mine).merge(Data(listOf(person("a"), person("b"), person("c")), listOf(theirs))).gifts.map { it.personIds }
        assertEquals(listOf(setOf("a", "b")), merge(listOf(gift("a", "b")), gift("a")))
        assertEquals(listOf(setOf("a", "b", "c")), merge(listOf(gift("a", "b")), gift("b", "c")))
        assertEquals(listOf(setOf("a"), setOf("b")), merge(listOf(gift("a"), gift("b")), gift("a", "b")))
        assertEquals(listOf(setOf("a"), setOf("b")), merge(listOf(gift("a")), gift("b")))
        assertEquals(listOf(setOf("a"), emptySet()), merge(listOf(gift("a")), gift()))
        assertEquals(listOf(emptySet<String>()), merge(listOf(gift()), gift()))
    }

    @Test fun deletingAPersonKeepsGiftsForOthers() {
        val people = listOf("a", "b").map { Person(it, it, emptyList()) }
        val left = Data(people, listOf(Gift(personIds = setOf("a"), name = "Only a"), Gift(personIds = setOf("a", "b"), name = "Both"))).withoutPerson("a")
        assertEquals(listOf("Both" to setOf("b")), left.gifts.map { it.name to it.personIds })
    }

    @Test fun boughtGiftsCountUntilTheyreGiven() {
        val ana = Person("a", "Ana", listOf(Celebration(BIRTHDAY, MonthDay.of(5, 12))))
        fun gift(day: String?) = Gift(personIds = setOf("a"), name = "$day", boughtOn = if (day == null) emptyMap() else mapOf("a" to LocalDate.parse(day)))
        fun summary(on: String, vararg days: String?) = Data(listOf(ana), days.map(::gift)).giftSummary(res, ana, LocalDate.parse(on))
        assertEquals("No gift ideas yet", summary("2027-05-01"))
        assertEquals("1 gift bought, 1 gift idea", summary("2027-05-01", "2027-04-20", null))
        assertEquals("2 gifts bought", summary("2027-05-12", "2027-04-20", "2027-05-12"))
        assertEquals("1 gift idea", summary("2027-05-13", "2027-04-20", null))
        assertEquals("No gift ideas yet", summary("2028-05-01", "2027-04-20"))
    }

    @Test fun theFirstReminderCanBeMoved() {
        val data = Data(listOf(Person(name = "Ana", celebrations = listOf(Celebration(BIRTHDAY, MonthDay.of(1, 30))))))
        /** The days in January with a reminder, checking every day from the 2nd. */
        fun days(ahead: Int) = (2..30).filter { dueReminders(data, LocalDate.of(2027, 1, it - 1), LocalDate.of(2027, 1, it), ahead).size == 1 }
        assertEquals(listOf(20, 27, 30), days(10))
        assertEquals(listOf(9, 27, 30), days(21))
        assertEquals(listOf(27, 30), days(3))
        assertEquals(listOf(28, 30), days(2))
        assertEquals(listOf(29, 30), days(1))

        fun changed(then: Int, now: Int, on: Int) =
            dueReminders(data, LocalDate.of(2027, 1, on - 1), LocalDate.of(2027, 1, on), now, then).size
        assertEquals(1, changed(then = 10, now = 21, on = 15)) // its new day has passed, so tell now
        assertEquals(0, changed(then = 10, now = 21, on = 22)) // already told on the 20th
        assertEquals(1, changed(then = 21, now = 10, on = 20))
        assertEquals(0, changed(then = 21, now = 10, on = 15))
    }

    @Test fun remindersListIdeasUntilSomethingIsBoughtForThatPerson() {
        val ana = Person("a", "Ana", listOf(Celebration(BIRTHDAY, MonthDay.of(1, 20))))
        fun gift(name: String, vararg bought: Pair<String, String>) =
            Gift(personIds = setOf("a", "b"), name = name, boughtOn = bought.associate { it.first to LocalDate.parse(it.second) })
        fun text(vararg gifts: Gift) = reminderText(res, Data(listOf(ana), gifts.toList()), ana, today)
        assertEquals("Nothing bought yet, and no gift ideas saved" to emptyList<String>(), text())
        assertEquals("Nothing bought yet. Your ideas: Lamp, Book" to listOf("Lamp", "Book"), text(gift("Lamp"), gift("Book", "b" to "2027-01-05")))
        assertEquals("1 gift bought, 1 gift idea" to emptyList<String>(), text(gift("Lamp"), gift("Book", "a" to "2027-01-05")))
        // Given last year, so there's nothing for this one yet.
        assertEquals("Nothing bought yet. Your ideas: Lamp" to listOf("Lamp"), text(gift("Lamp"), gift("Book", "a" to "2026-01-15")))
        assertEquals(listOf("1", "2", "3", "4", "5", "and 2 more"), text(*(1..7).map { gift("$it") }.toTypedArray()).second)
    }

    /** Eid al-Fitr comes round in 354 days, so a year can hold two. */
    @Test fun aGiftIsReadyUntilTheNextCelebrationAfterItWasBought() {
        val ana = Person("a", "Ana", listOf(Celebration(EID_AL_FITR), Celebration(HANUKKAH)))
        for (today in listOf("2027-02-20", "2027-03-12", "2027-12-31", "2030-12-30").map(LocalDate::parse)) {
            val days = (-400L..20L step 7).map(today::plusDays)
            val data = Data(listOf(ana), days.map { Gift(personIds = setOf("a"), name = "$it", boughtOn = mapOf("a" to it)) })
            val ready = days.count { day -> day > today.minusYears(1) && ana.celebrations.none { it.next(day)!! < today } }
            assertEquals("$today", ready, data.giftsReady(ana, today))
        }
    }

    @Test fun boughtFollowsThePersonInAMerge() {
        val day = LocalDate.of(2027, 1, 1)
        val merged = Data(listOf(Person("a", "Ana", emptyList())))
            .merge(Data(listOf(Person("x", "Ana", emptyList())), listOf(Gift(personIds = setOf("x"), name = "Book", boughtOn = mapOf("x" to day)))))
        assertEquals(mapOf("a" to day), merged.gifts.single().boughtOn)
        assertTrue(merged.withoutPerson("a").gifts.isEmpty())
    }
}
