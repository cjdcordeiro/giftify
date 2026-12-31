package io.github.cjdcordeiro.lacinho

import android.content.ContentProvider
import android.content.ContentValues
import android.database.MatrixCursor
import android.net.Uri
import android.provider.ContactsContract.CommonDataKinds.Event
import io.github.cjdcordeiro.lacinho.Occasion.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.MonthDay

/** Stands in for the phone's contacts, which tests don't have. Rows are in the order readContacts() asks for. */
class FakeContacts : ContentProvider() {
    override fun onCreate() = true
    override fun query(uri: Uri, columns: Array<out String>?, where: String?, args: Array<out String>?, order: String?) =
        MatrixCursor(columns!!).apply {
            assertEquals(listOf(Event.CONTENT_ITEM_TYPE), args!!.toList())
            rows.forEach { addRow(it) }
        }
    override fun getType(uri: Uri) = null
    override fun insert(uri: Uri, values: ContentValues?) = error("Contacts must never be changed")
    override fun delete(uri: Uri, where: String?, args: Array<out String>?) = error("Contacts must never be changed")
    override fun update(uri: Uri, values: ContentValues?, where: String?, args: Array<out String>?) = error("Contacts must never be changed")

    companion object { var rows = listOf<Array<Any?>>() }
}

@RunWith(RobolectricTestRunner::class)
class ContactsTest {
    private val may12 = MonthDay.of(5, 12)
    private fun birthday(date: String) = contactCelebration(date, Event.TYPE_BIRTHDAY, "")
    private fun contact(id: Long, name: String, vararg c: Celebration) = PhoneContact(id, name, c.toList())

    @Test fun readsEveryWayADateIsWritten() {
        val known = Celebration(BIRTHDAY, may12, 1990)
        for (date in listOf("1990-05-12", "19900512", "1990-05-12T00:00:00.000Z", " 1990-05-12 ")) assertEquals(date, known, birthday(date))
        for (date in listOf("--05-12", "--0512", "1604-05-12", "2999-05-12")) assertEquals(date, Celebration(BIRTHDAY, may12), birthday(date))
        for (date in listOf("", "12 May", "1990-13-12", "1990-05-32", "1990-05")) assertEquals(date, null, birthday(date))
        assertEquals(Celebration(BIRTHDAY, MonthDay.of(2, 29)), birthday("--02-29"))
    }

    @Test fun keepsWhatKindOfDateItIs() {
        assertEquals(Celebration(ANNIVERSARY, may12), contactCelebration("2015-05-12", Event.TYPE_ANNIVERSARY, ""))
        assertEquals(Celebration(OTHER, may12, name = "Name day"), contactCelebration("--05-12", Event.TYPE_CUSTOM, "Name day"))
    }

    @Test fun addsOnlyWhatIsMissing() {
        val ana = Person(id = "ana", name = "Ana", celebrations = listOf(Celebration(CHRISTMAS), Celebration(BIRTHDAY, may12)), photo = "mine")
        val data = Data(listOf(ana))
        val same = contact(1, "ana", Celebration(BIRTHDAY, may12))
        val more = contact(2, "Ana", Celebration(BIRTHDAY, may12, 1990), Celebration(ANNIVERSARY, may12))
        val another = contact(3, "Ana", Celebration(BIRTHDAY, MonthDay.of(1, 1)))
        assertEquals(listOf(more, another), data.newIn(listOf(same, more, another)))

        val after = data.withContacts(listOf(more, another), mapOf(2L to "theirs", 3L to "theirs"))
        assertEquals(ana.copy(celebrations = listOf(Celebration(CHRISTMAS)) + more.celebrations), after.people[0])
        assertEquals(listOf("Ana", "theirs"), after.people[1].let { listOf(it.name, it.photo) })
        assertEquals(2, after.people.size)
        assertTrue(after.newIn(listOf(same, more, another)).isEmpty())
        assertEquals(after, parseBookmarks(after.toBookmarks()).let { r -> r.copy(people = r.people.mapIndexed { i, p -> p.copy(photo = after.people[i].photo) }) })
    }

    @Test fun twoNewContactsWithOneNameStayTwoPeople() {
        val anas = listOf(contact(1, "Ana", Celebration(BIRTHDAY, may12)), contact(2, "Ana", Celebration(ANNIVERSARY, may12)))
        assertEquals(2, Data().withContacts(anas, emptyMap()).people.size)
    }
}
