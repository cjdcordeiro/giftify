package io.github.cjdcordeiro.lacinho

import android.content.res.Resources
import android.icu.util.HebrewCalendar
import android.icu.util.TimeZone
import java.io.Serializable
import java.time.DayOfWeek.SUNDAY
import java.time.LocalDate
import java.time.Month
import java.time.Month.*
import java.time.MonthDay
import java.time.Period
import java.time.ZoneOffset
import java.time.chrono.HijrahDate
import java.time.temporal.ChronoField
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters.dayOfWeekInMonth
import java.time.temporal.TemporalAdjusters.lastInMonth
import java.util.Locale
import java.util.UUID
import androidx.annotation.StringRes

/** The phone's region, whatever language the app is in. */
var phoneCountry = Locale.getDefault().country

fun newId() = UUID.randomUUID().toString()

data class Person(
    val id: String = newId(),
    val name: String,
    val celebrations: List<Celebration>,
    val photo: String? = null, // a small image as a data: URI
)

/** The user removed the picture, so don't look for one again. */
const val NO_PICTURE = ""

data class Gift(
    val id: String = newId(),
    val personIds: Set<String>, // empty: an idea that isn't for anyone yet
    val name: String,
    val url: String? = null,
    val price: String? = null,
    val image: String? = null, // a small image as a data: URI, or NO_PICTURE
    val boughtOn: Map<String, LocalDate> = emptyMap(), // by person, since a shared gift can be bought for one of them
)

/** Days when gifts are common. Any other day is OTHER, with a name. [asksDate] marks the occasions whose day only the user knows. */
enum class Occasion(@param:StringRes val label: Int, val asksDate: Boolean = false) {
    BIRTHDAY(R.string.occasion_birthday, true),
    CHRISTMAS(R.string.occasion_christmas),
    VALENTINES(R.string.occasion_valentines),
    MOTHERS_DAY(R.string.occasion_mothers_day),
    FATHERS_DAY(R.string.occasion_fathers_day),
    ANNIVERSARY(R.string.occasion_anniversary, true),
    EASTER(R.string.occasion_easter),
    HANUKKAH(R.string.occasion_hanukkah),
    EID_AL_FITR(R.string.occasion_eid_al_fitr),
    EID_AL_ADHA(R.string.occasion_eid_al_adha),
    DIWALI(R.string.occasion_diwali),
    LUNAR_NEW_YEAR(R.string.occasion_lunar_new_year),
    OTHER(R.string.occasion_other, true),
}

data class Celebration(
    val occasion: Occasion,
    val day: MonthDay? = null,
    val year: Int? = null, // birth year, only for birthdays
    val name: String? = null, // only for OTHER
) : Serializable {
    fun label(res: Resources) = name ?: res.getString(occasion.label)

    /** The next time this happens, [from] included. Null when the date isn't known. */
    fun next(from: LocalDate, country: String = phoneCountry): LocalDate? =
        if (day != null) yearly(from) { day.atYear(it) } else occasion.next(from, country)

    fun age(on: LocalDate): Int? {
        if (occasion != Occasion.BIRTHDAY || day == null || year == null) return null
        return Period.between(day.atYear(year), on).years.takeIf { it >= 0 }
    }
}

private fun yearly(from: LocalDate, dateIn: (Int) -> LocalDate?): LocalDate? =
    (from.year..from.year + 1).firstNotNullOfOrNull { y -> dateIn(y)?.takeIf { it >= from } }

/** For calendars that drift against ours: walk forward to the first day that matches. */
private fun firstDay(from: LocalDate, matches: (LocalDate) -> Boolean): LocalDate? =
    generateSequence(from) { it.plusDays(1) }.take(400).firstOrNull(matches)

private fun Occasion.next(from: LocalDate, country: String): LocalDate? = when (this) {
    Occasion.CHRISTMAS -> yearly(from) { LocalDate.of(it, 12, 25) }
    Occasion.VALENTINES -> yearly(from) { LocalDate.of(it, 2, 14) }
    Occasion.EASTER -> yearly(from, ::easter)
    Occasion.MOTHERS_DAY -> yearly(from) { mothersDay(it, country) }
    Occasion.FATHERS_DAY -> yearly(from) { fathersDay(it, country) }
    // Hanukkah starts on the evening before 25 Kislev.
    Occasion.HANUKKAH -> HebrewCalendar(TimeZone.getTimeZone("UTC")).let { c ->
        firstDay(from) {
            c.timeInMillis = it.atTime(12, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
            c.get(HebrewCalendar.MONTH) == HebrewCalendar.KISLEV && c.get(HebrewCalendar.DAY_OF_MONTH) == 24
        }
    }
    // Umm al-Qura calendar; countries that sight the moon can differ by a day.
    Occasion.EID_AL_FITR -> firstDay(from) { it.isHijri(10, 1) }
    Occasion.EID_AL_ADHA -> firstDay(from) { it.isHijri(12, 10) }
    Occasion.LUNAR_NEW_YEAR -> lunarNewYear.firstOrNull { it >= from }
    Occasion.DIWALI -> diwali.firstOrNull { it >= from }
    Occasion.BIRTHDAY, Occasion.ANNIVERSARY, Occasion.OTHER -> null
}

private fun LocalDate.isHijri(month: Int, day: Int) = HijrahDate.from(this).let {
    it.get(ChronoField.MONTH_OF_YEAR) == month && it.get(ChronoField.DAY_OF_MONTH) == day
}

// shortcut: Android has no Hindu calendar and its Chinese one is a day off in 2027, extend these lists before 2035 ends.
private val lunarNewYear = listOf(
    "2026-02-17", "2027-02-06", "2028-01-26", "2029-02-13", "2030-02-03", "2031-01-23",
    "2032-02-11", "2033-01-31", "2034-02-19", "2035-02-08", "2036-01-28",
).map(LocalDate::parse)
private val diwali = listOf(
    "2026-11-08", "2027-10-29", "2028-10-17", "2029-11-05", "2030-10-26",
    "2031-11-14", "2032-11-02", "2033-10-22", "2034-11-10", "2035-10-30",
).map(LocalDate::parse)

/** Western Easter Sunday (anonymous Gregorian algorithm). */
internal fun easter(year: Int): LocalDate {
    val a = year % 19
    val b = year / 100
    val c = year % 100
    val h = (19 * a + b - b / 4 - (b - (b + 8) / 25 + 1) / 3 + 15) % 30
    val l = (32 + 2 * (b % 4) + 2 * (c / 4) - h - c % 4) % 7
    val m = (a + 11 * h + 22 * l) / 451
    val n = h + l - 7 * m + 114
    return LocalDate.of(year, n / 31, n % 31 + 1)
}

private fun sunday(year: Int, month: Month, nth: Int) =
    LocalDate.of(year, month, 1).with(dayOfWeekInMonth(nth, SUNDAY))

private fun lastSunday(year: Int, month: Month) =
    LocalDate.of(year, month, 1).with(lastInMonth(SUNDAY))

// shortcut: countries not listed get the most common date, add them here when someone needs one.
private fun mothersDay(year: Int, country: String): LocalDate = when (country) {
    "PT", "ES", "HU", "LT", "RO" -> sunday(year, MAY, 1)
    "GB", "IE" -> easter(year).minusDays(21)
    "FR" -> lastSunday(year, MAY).let { if (it == easter(year).plusDays(49)) it.plusDays(7) else it }
    "SE", "DO" -> lastSunday(year, MAY)
    "MX", "SV", "GT" -> LocalDate.of(year, MAY, 10)
    "PL" -> LocalDate.of(year, MAY, 26)
    "LU" -> sunday(year, JUNE, 2)
    "AR" -> sunday(year, OCTOBER, 3)
    "NO" -> sunday(year, FEBRUARY, 2)
    else -> sunday(year, MAY, 2)
}

private fun fathersDay(year: Int, country: String): LocalDate = when (country) {
    "PT", "ES", "IT", "HN" -> LocalDate.of(year, MARCH, 19)
    "CH", "LT" -> sunday(year, JUNE, 1)
    "AT", "BE" -> sunday(year, JUNE, 2)
    "DE" -> easter(year).plusDays(39) // Ascension Day
    "RO" -> sunday(year, MAY, 2)
    "DK" -> LocalDate.of(year, JUNE, 5)
    "PL" -> LocalDate.of(year, JUNE, 23)
    "BR" -> sunday(year, AUGUST, 2)
    "AU", "NZ" -> sunday(year, SEPTEMBER, 1)
    "LU" -> sunday(year, OCTOBER, 1)
    "SE", "NO", "FI", "EE", "IS" -> sunday(year, NOVEMBER, 2)
    else -> sunday(year, JUNE, 3)
}

data class Upcoming(val person: Person, val celebration: Celebration, val date: LocalDate) {
    /** The age being reached that day. */
    val turning get() = celebration.age(date)

    fun occasion(res: Resources): String =
        celebration.label(res).let { label -> turning?.let { res.getQuantityString(R.plurals.turning, it, label, it) } ?: label }
}

data class Data(val people: List<Person> = emptyList(), val gifts: List<Gift> = emptyList()) {
    fun person(id: String?) = people.find { it.id == id }
    
    /** One person's gifts, or with null, those that aren't for anyone yet. */
    fun giftsFor(personId: String?) = gifts.filter { if (personId == null) it.personIds.isEmpty() else personId in it.personIds }

    /** Everyone's next celebrations, soonest first. */
    fun upcoming(from: LocalDate): List<Upcoming> {
        val next = people.flatMap { it.celebrations }.distinct().associateWith { it.next(from) } // walking a calendar is slow
        return people
            .flatMap { p -> p.celebrations.mapNotNull { c -> next[c]?.let { Upcoming(p, c, it) } } }
            .sortedWith(compareBy({ it.date }, { it.person.name.lowercase() }))
    }

    fun withPerson(p: Person) =
        copy(people = if (person(p.id) == null) people + p else people.map { if (it.id == p.id) p else it })

    fun withGift(g: Gift) =
        copy(gifts = if (gifts.none { it.id == g.id }) gifts + g else gifts.map { if (it.id == g.id) g else it })

    /** Also drops the gifts that were only for them. */
    fun withoutPerson(id: String) = Data(
        people.filter { it.id != id },
        gifts.filter { it.personIds != setOf(id) }.map { it.copy(personIds = it.personIds - id, boughtOn = it.boughtOn - id) },
    )

    /** Gifts that weren't bought for this person, even if they were for someone else. */
    fun ideasFor(p: Person) = giftsFor(p.id).filter { p.id !in it.boughtOn }

    /** How many gifts are bought and waiting. One bought before their last celebration was given then, so it isn't counted. */
    fun giftsReady(p: Person, today: LocalDate): Int {
        val dates = giftsFor(p.id).mapNotNull { it.boughtOn[p.id] }.filter { it > today.minusYears(1) }
        if (dates.isEmpty()) return 0
        // Walking a calendar is slow, so do it once per celebration and not for every gift.
        val lastGiven = p.celebrations.mapNotNull { c ->
            generateSequence(c.next(today.minusYears(1))) { c.next(it.plusDays(1)) }.takeWhile { it < today }.lastOrNull()
        }.maxOrNull()
        return dates.count { lastGiven == null || it > lastGiven }
    }

    /** What's ready and what's left to choose from. */
    fun giftSummary(res: Resources, p: Person, today: LocalDate): String {
        val ideas = ideasFor(p)
        val ready = giftsReady(p, today)
        val readyText = res.getQuantityString(R.plurals.gifts_bought, ready, ready)
        return if (ready == 0) ideasSaved(res, ideas.size) else if (ideas.isEmpty()) readyText else "$readyText, ${ideasSaved(res, ideas.size).lowercase()}"
    }

    /** For every gift with this link that has no picture yet. */
    fun withPicture(url: String, image: String) =
        copy(gifts = gifts.map { if (it.url == url && it.image == null) it.copy(image = image) else it })

    fun withoutGifts(ids: Set<String>) = copy(gifts = gifts.filter { it.id !in ids })

    /** Gives several gifts to the same people, on top of anyone they were already for. */
    fun withGiftsFor(giftIds: Set<String>, people: Set<String>) =
        copy(gifts = gifts.map { if (it.id in giftIds) it.copy(personIds = it.personIds + people) else it })

    /** Adds everything from [other] that isn't here yet. Never removes or overwrites. */
    fun merge(other: Data): Data {
        var result = this
        val ids = mutableMapOf<String, String>()
        for (p in other.people) {
            val mine = result.person(p.id) ?: result.people.find { it.name.equals(p.name, ignoreCase = true) }
            ids[p.id] = mine?.id ?: p.id
            result = result.withPerson(
                mine?.copy(
                    celebrations = (mine.celebrations + p.celebrations).distinct(),
                    photo = mine.photo ?: p.photo,
                ) ?: p,
            )
        }
        for (g in other.gifts) {
            val same = result.gifts.filter { it.name == g.name && it.url == g.url }
            val wanted = g.personIds.mapNotNullTo(mutableSetOf()) { ids[it] }
            val missing = wanted - same.flatMap { it.personIds }.toSet()
            val bought = g.boughtOn.mapKeys { ids[it.key] }.filterKeys { it in missing }.mapKeys { it.key!! }
            val shared = same.find { it.personIds.any(wanted::contains) }
            result = when {
                missing.isEmpty() && (wanted.isNotEmpty() || same.any { it.personIds.isEmpty() }) -> result
                shared != null -> result.withGift(shared.copy(personIds = shared.personIds + missing, boughtOn = shared.boughtOn + bought))
                else -> result.copy(gifts = result.gifts + g.copy(personIds = missing, boughtOn = bought))
            }
        }
        return result
    }
}

fun countdown(res: Resources, today: LocalDate, date: LocalDate): String = when (val days = ChronoUnit.DAYS.between(today, date)) {
    0L -> res.getString(R.string.today)
    1L -> res.getString(R.string.tomorrow)
    else -> res.getQuantityString(R.plurals.in_days, days.toInt(), days.toInt())
}
