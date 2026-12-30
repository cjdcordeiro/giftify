package io.github.cjdcordeiro.lacinho

import android.net.Uri
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.net.URLDecoder
import java.net.URLEncoder
import java.time.MonthDay

/*
 * Everything the app knows lives in one Netscape bookmark file, the format every browser imports.
 * Each person is a folder and each gift a bookmark. Browsers ignore the DATA-* attributes.
 */

private const val SEARCH = "https://www.google.com/search?udm=28&q="

/** Google's Shopping results for this gift. */
fun searchUrl(giftName: String) = SEARCH + URLEncoder.encode(giftName, "UTF-8")

fun Data.toBookmarks(): String = buildString {
    appendLine("<!DOCTYPE NETSCAPE-Bookmark-file-1>")
    appendLine("""<META HTTP-EQUIV="Content-Type" CONTENT="text/html; charset=UTF-8">""")
    appendLine("<TITLE>Lacinho</TITLE>")
    appendLine("<H1>Lacinho</H1>")
    appendLine("<DL><p>")
    for (p in people) {
        val celebrations = p.celebrations.joinToString(";", transform = ::encode)
        appendLine("""<DT><H3${attr("DATA-ID", p.id)}${attr("DATA-CELEBRATIONS", celebrations)}${attr("DATA-PHOTO", p.photo)}>${escape(p.name)}</H3>""")
        appendLine("<DL><p>")
        giftsFor(p.id).forEach { appendLine(bookmark(it)) }
        appendLine("</DL><p>")
    }
    giftsFor(null).forEach { appendLine(bookmark(it)) }
    appendLine("</DL><p>")
}

private fun bookmark(g: Gift) =
    """<DT><A${attr("HREF", g.url ?: searchUrl(g.name))}${attr("DATA-PRICE", g.price)}${attr("ICON", g.image)}>${escape(g.name)}</A>"""

private fun escape(s: String) =
    s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

private fun attr(name: String, value: String?) = if (value == null) "" else " $name=\"${escape(value)}\""

private fun encode(c: Celebration) =
    listOf(c.occasion.name, c.day ?: "", c.year ?: "", URLEncoder.encode(c.name ?: "", "UTF-8")).joinToString(",")

private fun decode(s: String): Celebration? = runCatching {
    val (occasion, day, year, name) = s.split(",")
    Celebration(
        Occasion.valueOf(occasion),
        day.ifEmpty { null }?.let(MonthDay::parse),
        year.toIntOrNull(),
        URLDecoder.decode(name, "UTF-8").ifEmpty { null },
    )
}.getOrNull()

/** Reads our own file, or bookmarks exported from a browser: folders that hold links become people. */
fun parseBookmarks(html: String): Data {
    val doc = Jsoup.parse(html)
    val links = doc.select("a[href]").groupBy(::folderOf)
    val people = mutableListOf<Person>()
    val gifts = mutableListOf<Gift>()
    fun addGifts(personId: String?, elements: List<Element>?) = elements.orEmpty().forEach { a ->
        val url = a.attr("href")
        val name = a.text().ifBlank { url }
        gifts += Gift(
            personId = personId,
            name = name,
            url = url.takeIf { isWebUrl(it) && !it.startsWith(SEARCH) },
            price = a.attr("data-price").ifEmpty { null },
            image = a.attr("icon").takeIf { it.startsWith("data:image/") },
        )
    }
    for (folder in doc.select("h3")) {
        if (!folder.hasAttr("data-celebrations") && folder !in links) continue
        val person = Person(
            id = folder.attr("data-id").ifEmpty { newId() },
            name = folder.text(),
            celebrations = folder.attr("data-celebrations").split(";").mapNotNull(::decode),
            photo = folder.attr("data-photo").takeIf { it.startsWith("data:image/") },
        )
        people += person
        addGifts(person.id, links[folder])
    }
    addGifts(null, links[null])
    return Data(people, gifts)
}

private fun folderOf(link: Element): Element? = link.parents()
    .firstOrNull { it.normalName() == "dl" }
    ?.previousElementSibling()?.takeIf { it.normalName() == "h3" }

fun isWebUrl(url: String) = Uri.parse(url).let { it.scheme?.lowercase() in setOf("http", "https") && !it.host.isNullOrEmpty() }
