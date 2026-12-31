package io.github.cjdcordeiro.lacinho

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract.CommonDataKinds.Event
import android.provider.ContactsContract.Data as ContactData
import java.time.MonthDay
import java.time.Year

/** Someone in the phone's contacts who has a birthday or another date saved. */
data class PhoneContact(
    val id: Long,
    val name: String,
    val celebrations: List<Celebration>,
    val photo: String? = null, // a content: address, not the picture itself
)

fun canReadContacts(context: Context) =
    context.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

/** Everyone in the phone's contacts with a date, by name. Slow, so not for the main thread. */
fun readContacts(context: Context): List<PhoneContact> {
    val found = linkedMapOf<Long, PhoneContact>()
    context.contentResolver.query(
        ContactData.CONTENT_URI,
        arrayOf(ContactData.CONTACT_ID, ContactData.DISPLAY_NAME_PRIMARY, ContactData.PHOTO_URI, Event.START_DATE, Event.TYPE, Event.LABEL),
        "${ContactData.MIMETYPE} = ?", arrayOf(Event.CONTENT_ITEM_TYPE), null,
    )?.use { row ->
        while (row.moveToNext()) {
            val name = row.getString(1)?.trim()?.take(MAX_TEXT)?.ifEmpty { null } ?: continue
            val type = if (row.isNull(4)) Event.TYPE_CUSTOM else row.getInt(4)
            val label = row.getString(5)?.trim()?.take(MAX_TEXT)?.ifEmpty { null } ?: context.getString(R.string.contact_other_date)
            val celebration = contactCelebration(row.getString(3).orEmpty(), type, label) ?: continue
            val contact = found[row.getLong(0)] ?: PhoneContact(row.getLong(0), name, emptyList(), row.getString(2))
            found[contact.id] = contact.copy(celebrations = contact.celebrations.adding(listOf(celebration)))
        }
    }
    return found.values.sortedBy { it.name.lowercase() }
}

/** Contacts keep dates as text: 1990-05-12, 19900512, or --05-12 when the year isn't known. */
private val contactDate = Regex("""(\d{4}|-)-?(\d{2})-?(\d{2})(?:[T ].*)?""")

fun contactCelebration(date: String, type: Int, label: String): Celebration? {
    val (year, month, day) = contactDate.matchEntire(date.trim())?.destructured ?: return null
    val on = runCatching { MonthDay.of(month.toInt(), day.toInt()) }.getOrNull() ?: return null
    return when (type) {
        // Some phones write a made-up year, such as 1604, when they don't know it.
        Event.TYPE_BIRTHDAY -> Celebration(Occasion.BIRTHDAY, on, year.toIntOrNull()?.takeIf { it in 1900..Year.now().value })
        Event.TYPE_ANNIVERSARY -> Celebration(Occasion.ANNIVERSARY, on)
        else -> Celebration(Occasion.OTHER, on, name = label)
    }
}

/** The same birthday can come from two accounts, or already be here, so only what's missing is added. */
private fun List<Celebration>.adding(more: List<Celebration>) = more.fold(this) { all, new ->
    val same = all.find { it.occasion == new.occasion && it.name == new.name }
    when {
        same == null -> all + new
        same.day == new.day && same.year == null && new.year != null -> all.map { if (it == same) new else it }
        else -> all
    }
}

/** The person this contact already is. Two people can share a name, but then their birthdays differ. */
private fun Data.personFor(c: PhoneContact): Person? {
    fun birthday(all: List<Celebration>) = all.find { it.occasion == Occasion.BIRTHDAY }?.day
    val born = birthday(c.celebrations)
    return people.find { p ->
        p.name.equals(c.name, ignoreCase = true) && birthday(p.celebrations).let { it == null || born == null || it == born }
    }
}

/** Leaves out contacts that would change nothing. */
fun Data.newIn(contacts: List<PhoneContact>) = contacts.filter { c ->
    personFor(c)?.let { it.celebrations.adding(c.celebrations) != it.celebrations } ?: true
}

/** Adds contacts as people, with their [photos] by contact. Someone already here gets the dates and photo they lack. */
fun Data.withContacts(contacts: List<PhoneContact>, photos: Map<Long, String>): Data = contacts.fold(this) { data, c ->
    // Matched against the list as it was, so two contacts with one name stay two people.
    val mine = personFor(c)?.let { data.person(it.id) }
    data.withPerson(
        mine?.copy(celebrations = mine.celebrations.adding(c.celebrations), photo = mine.photo ?: photos[c.id])
            ?: Person(name = c.name, celebrations = c.celebrations, photo = photos[c.id]),
    )
}

fun contactPhoto(context: Context, address: String): String? = runCatching {
    context.contentResolver.openInputStream(Uri.parse(address))!!.use { thumbnail(it.readBytes()) }
}.getOrNull()
