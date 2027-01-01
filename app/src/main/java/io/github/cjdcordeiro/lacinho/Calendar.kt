package io.github.cjdcordeiro.lacinho

import android.content.res.Resources
import java.time.Instant
import java.time.LocalDate
import java.time.MonthDay
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.UUID

/** How far ahead days that move, such as Easter, are written. */
const val CALENDAR_YEARS = 5

private val stamp = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC)

/**
 * Everyone's celebrations as an iCalendar file (RFC 5545), for calendar apps to import. It has names and dates only, no gifts.
 * An event keeps its UID from one export to the next, so that importing again can update it instead of adding another.
 */
fun Data.toCalendar(res: Resources, today: LocalDate, now: Instant = Instant.now()): String {
    val events = people.flatMap { it.celebrations }.distinct().associateWith { it.events(today) } // walking a calendar is slow
    val lines = mutableListOf("BEGIN:VCALENDAR", "VERSION:2.0", "PRODID:-//Lacinho//Lacinho//EN", "CALSCALE:GREGORIAN")
    for (p in people) for (c in p.celebrations.distinct()) for (e in events.getValue(c)) {
        val id = listOf(p.id, c.occasion, c.name.orEmpty(), e.key).joinToString("\n")
        lines += listOf(
            "BEGIN:VEVENT",
            "UID:${UUID.nameUUIDFromBytes(id.encodeToByteArray())}@lacinho",
            "DTSTAMP:${stamp.format(now)}",
            "DTSTART;VALUE=DATE:${e.date.format(DateTimeFormatter.BASIC_ISO_DATE)}",
        )
        e.repeat?.let { lines += "RRULE:$it" }
        lines += "SUMMARY:${escapeText(res.getString(R.string.calendar_event, p.name, c.label(res)))}"
        lines += "TRANSP:TRANSPARENT" // the day isn't busy
        lines += "END:VEVENT"
    }
    lines += "END:VCALENDAR"
    return lines.joinToString("") { fold(it) + "\r\n" }
}

private class Event(val date: LocalDate, val key: String, val repeat: String? = null)

private fun Celebration.events(today: LocalDate): List<Event> {
    val first = next(today) ?: return emptyList()
    val fixed = day ?: MonthDay.from(first).takeIf { occasion == Occasion.CHRISTMAS || occasion == Occasion.VALENTINES }
    if (fixed != null) {
        // 29 February is kept on the 28th in other years, as in the app. Calendars would skip those years.
        val repeat = if (fixed == MonthDay.of(2, 29)) "FREQ=YEARLY;BYMONTH=2;BYMONTHDAY=-1" else "FREQ=YEARLY"
        return listOf(Event(first, fixed.toString(), repeat))
    }
    val end = today.plusYears(CALENDAR_YEARS.toLong())
    // No occasion comes back within 300 days. A moving day's date is its key, since an Eid can come twice in a year.
    return generateSequence(first) { next(it.plus(300, ChronoUnit.DAYS)) }.takeWhile { it < end }.map { Event(it, it.toString()) }.toList()
}

private fun escapeText(text: String) = text
    .replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,")
    .replace(Regex("\\R"), "\\\\n").replace(Regex("\\p{Cntrl}"), "")

/** Lines can't be longer than 75 bytes. The rest goes on the next line, after a space. */
private fun fold(line: String) = buildString {
    var used = 0
    var i = 0
    while (i < line.length) {
        val char = String(Character.toChars(line.codePointAt(i)))
        val size = char.encodeToByteArray().size
        if (used + size > 75) {
            append("\r\n ")
            used = 1
        }
        append(char)
        used += size
        i += char.length
    }
}
