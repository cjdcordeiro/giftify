package io.github.cjdcordeiro.lacinho

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate
import java.time.MonthDay

@RunWith(RobolectricTestRunner::class)
class BookmarksTest {
    private val ana = Person(
        name = "Ana <3 & \"Zé\"",
        celebrations = listOf(
            Celebration(Occasion.BIRTHDAY, MonthDay.of(2, 29), 1992),
            Celebration(Occasion.CHRISTMAS),
            Celebration(Occasion.OTHER, MonthDay.of(9, 3), name = "First day; of, school"),
        ),
        photo = "data:image/webp;base64,AAAA",
    )
    private val rui = Person(name = "Rui", celebrations = listOf(Celebration(Occasion.EASTER)))
    private val data = Data(
        listOf(ana, rui),
        listOf(
            Gift(personIds = setOf(ana.id), name = "Lamp & shade", url = "https://shop.example/l?a=1&b=2", price = "24.90 EUR", image = "data:image/webp;base64,BBBB"),
            Gift(personIds = setOf(ana.id), name = "Pottery class"),
            Gift(personIds = setOf(ana.id, rui.id), name = "Theatre tickets", price = "60 EUR", image = "data:image/webp;base64,CCCC", boughtOn = mapOf(rui.id to LocalDate.of(2026, 12, 30))),
            Gift(personIds = emptySet(), name = "Board game"),
        ),
    )

    @Test fun nothingIsLostInARoundTrip() {
        val read = parseBookmarks(data.toBookmarks())
        assertEquals(data.people, read.people)
        assertEquals(data.gifts.map { it.copy(id = "") }, read.gifts.map { it.copy(id = "") })
    }

    @Test fun aSharedGiftIsInEveryonesFolderOnce() {
        val html = data.toBookmarks()
        assertEquals(2, html.split(">Theatre tickets</A>").size - 1)
        assertEquals(1, html.split("CCCC").size - 1)
        assertEquals(data.toBookmarks(), parseBookmarks(html).let { read -> Data(read.people, read.gifts.zip(data.gifts) { r, d -> r.copy(id = d.id) }) }.toBookmarks())
    }

    @Test fun fileIsAValidBookmarkFile() {
        val html = data.toBookmarks()
        assertTrue(html.startsWith("<!DOCTYPE NETSCAPE-Bookmark-file-1>"))
        assertTrue(html.contains("""HREF="https://shop.example/l?a=1&amp;b=2""""))
        // A gift without a link still opens something useful from the browser.
        assertTrue(html.contains("""HREF="https://www.google.com/search?udm=28&amp;q=Pottery+class""""))
    }

    @Test fun readsBookmarksExportedByABrowser() {
        val read = parseBookmarks(
            """
            <!DOCTYPE NETSCAPE-Bookmark-file-1>
            <TITLE>Bookmarks</TITLE><H1>Bookmarks</H1>
            <DL><p>
                <DT><H3 ADD_DATE="1" PERSONAL_TOOLBAR_FOLDER="true">Bookmarks bar</H3>
                <DL><p>
                    <DT><H3 ADD_DATE="1">Ana</H3>
                    <DL><p>
                        <DT><A HREF="https://shop.example/lamp" ADD_DATE="1" ICON="data:image/png;base64,CC">Lamp</A>
                        <DT><A HREF="javascript:alert(1)">Script</A>
                        <DT><A HREF="https://www.google.com/search?udm=28&q=Pottery+class">Pottery class</A>
                    </DL><p>
                </DL><p>
                <DT><A HREF="https://shop.example/mug">Mug</A>
            </DL><p>
            """.trimIndent(),
        )
        assertEquals(listOf("Ana"), read.people.map { it.name })
        assertEquals(
            listOf("Lamp" to "https://shop.example/lamp", "Script" to null, "Pottery class" to null),
            read.giftsFor(read.people[0].id).map { it.name to it.url },
        )
        assertEquals(listOf("Mug"), read.giftsFor(null).map { it.name })
    }

    @Test fun aHostileFileIsCutDownToWhatTheAppCanShow() {
        val long = "x".repeat(600_000)
        val p = parseBookmarks(
            """<DL><DT><H3 DATA-ID="$long" DATA-PHOTO="data:image/png;base64,$long"
            DATA-CELEBRATIONS="BIRTHDAY,--05-12,2147483647,;HANUKKAH,--01-01,5,a;HANUKKAH,,,b;OTHER,--01-02,,$long">$long</H3>
            <DL><DT><A HREF="https://shop.example/$long" DATA-PRICE="$long" ICON="data:image/png;base64,$long">$long</A></DL></DL>""",
        )
        val person = p.people.single()
        assertEquals(36, person.id.length)
        assertEquals(null, person.photo)
        assertEquals(MAX_TEXT, person.name.length)
        assertEquals(
            listOf(Celebration(Occasion.BIRTHDAY, MonthDay.of(5, 12)), Celebration(Occasion.HANUKKAH), Celebration(Occasion.OTHER, MonthDay.of(1, 2), name = "x".repeat(MAX_TEXT))),
            person.celebrations,
        )
        val gift = p.gifts.single()
        assertEquals(listOf(MAX_TEXT, MAX_TEXT), listOf(gift.name.length, gift.price!!.length))
        assertEquals(listOf(null, null), listOf(gift.url, gift.image))
    }

    @Test fun retiredOccasionsKeepTheirDay() = assertEquals(
        listOf(
            Celebration(Occasion.OTHER, MonthDay.of(1, 6), name = "Three Kings' Day"),
            Celebration(Occasion.OTHER, MonthDay.of(6, 24), name = "Name day"),
        ),
        parseBookmarks("""<H3 DATA-CELEBRATIONS="THREE_KINGS,,,;NAME_DAY,--06-24,,">Ana</H3>""").people.single().celebrations,
    )

    @Test fun impossibleBuyingDatesAreIgnored() = assertEquals(
        emptyMap<String, LocalDate>(),
        parseBookmarks("""<H3 DATA-CELEBRATIONS="">Ana</H3><DL><A HREF="https://shop.example" DATA-BOUGHT="+999999999-12-31">Mug</A></DL>""").gifts.single().boughtOn,
    )

    @Test fun tooMuchIsRefused() {
        fun read(html: String) = readCopy(html.byteInputStream())
        assertEquals(1, read("""<DL><DT><H3 DATA-CELEBRATIONS="CHRISTMAS,,,">Ana</H3></DL>""").people.size)
        assertThrows(TooBig::class.java) { read((1..501).joinToString("") { """<H3 DATA-CELEBRATIONS="">$it</H3>""" }) }
        assertThrows(TooBig::class.java) { read((1..5_001).joinToString("") { """<A HREF="https://shop.example/$it">$it</A>""" }) }
        assertThrows(TooBig::class.java) { read("""<H3 DATA-CELEBRATIONS="${(1..51).joinToString(";") { "OTHER,,,$it" }}">Ana</H3>""") }
        // Three links that are short to send once, but not once for each of 500 people.
        val shared = (1..3).joinToString("") { """<DT><A HREF="https://shop.example/$it?${"&".repeat(3_900)}" DATA-SHARED="$it">$it</A>""" }
        val again = (1..3).joinToString("") { """<DT><A HREF="" DATA-SHARED="$it">$it</A>""" }
        fun people(n: Int) = (1..n).joinToString("") { """<DT><H3 DATA-ID="$it" DATA-CELEBRATIONS="">$it</H3><DL>${if (it == 1) shared else again}</DL>""" }
        assertEquals(3, read("<DL>${people(2)}</DL>").gifts.size)
        assertThrows(TooBig::class.java) { read("<DL>${people(500)}</DL>") }
        assertThrows(TooBig::class.java) { read(" ".repeat(25 * 1024 * 1024 + 1)) }
    }

    @Test fun rubbishIsNotAnError() = assertEquals(Data(), parseBookmarks("not <bookmarks"))
}
