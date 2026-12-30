package io.github.cjdcordeiro.lacinho

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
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
            Gift(personId = ana.id, name = "Lamp & shade", url = "https://shop.example/l?a=1&b=2", price = "24.90 EUR", image = "data:image/webp;base64,BBBB"),
            Gift(personId = ana.id, name = "Pottery class"),
            Gift(personId = null, name = "Board game"),
        ),
    )

    @Test fun nothingIsLostInARoundTrip() {
        val read = parseBookmarks(data.toBookmarks())
        assertEquals(data.people, read.people)
        assertEquals(data.gifts.map { it.copy(id = "") }, read.gifts.map { it.copy(id = "") })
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

    @Test fun rubbishIsNotAnError() = assertEquals(Data(), parseBookmarks("not <bookmarks"))
}
