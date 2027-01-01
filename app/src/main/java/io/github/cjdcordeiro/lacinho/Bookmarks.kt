package io.github.cjdcordeiro.lacinho

import android.net.Uri
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.URLDecoder
import java.net.URLEncoder
import java.time.LocalDate
import java.time.MonthDay
import java.time.Year

/*
 * Everything the app knows lives in one Netscape bookmark file, the format every browser imports.
 * Each person is a folder and each gift a bookmark. Browsers ignore the DATA-* attributes.
 */

private const val SEARCH = "https://www.google.com/search?udm=28&q="

// Files and pages come from strangers. These limits are far above real use and keep the screens working.
const val MAX_TEXT = 300
const val MAX_URL = 4_000
private const val MAX_ID = 64
private const val MAX_PICTURE = 200_000 // a thumbnail() is far smaller
private const val MAX_FILE = 25 * 1024 * 1024 // also the most that Google backup keeps

class TooBig : Exception()

/** Reads a file the user picked. Too much is refused, not cut, so nothing goes missing quietly. */
fun readCopy(input: InputStream): Data {
    val bytes = ByteArrayOutputStream()
    val buffer = ByteArray(64 * 1024)
    while (true) {
        val n = input.read(buffer)
        if (n < 0) break
        bytes.write(buffer, 0, n)
        if (bytes.size() > MAX_FILE) throw TooBig()
    }
    return parseBookmarks(bytes.toByteArray().decodeToString()).checkSize()
}

fun Data.checkSize() = apply {
    if (people.size > 500 || gifts.sumOf { maxOf(1, it.personIds.size) } > 5_000 || people.any { it.celebrations.size > 50 }) throw TooBig()
    // A small file can become a big one: a shared gift is written once for every person.
    if (toBookmarks().encodeToByteArray().size > MAX_FILE) throw TooBig()
}

/** Google's Shopping results for this gift. */
fun searchUrl(giftName: String) = SEARCH + URLEncoder.encode(giftName, "UTF-8")

fun Data.toBookmarks(): String = buildString {
    appendLine("<!DOCTYPE NETSCAPE-Bookmark-file-1>")
    appendLine("""<META HTTP-EQUIV="Content-Type" CONTENT="text/html; charset=UTF-8">""")
    appendLine("<TITLE>Lacinho</TITLE>")
    appendLine("<H1>Lacinho</H1>")
    appendLine("<DL><p>")
    val written = mutableSetOf<String>()
    for (p in people) {
        val celebrations = p.celebrations.joinToString(";", transform = ::encode)
        appendLine("""<DT><H3${attr("DATA-ID", p.id)}${attr("DATA-CELEBRATIONS", celebrations)}${attr("DATA-PHOTO", p.photo)}>${escape(p.name)}</H3>""")
        appendLine("<DL><p>")
        giftsFor(p.id).forEach { appendLine(bookmark(it, p.id, first = it.id !in written)); written += it.id }
        appendLine("</DL><p>")
    }
    giftsFor(null).forEach { appendLine(bookmark(it, null, first = true)) }
    appendLine("</DL><p>")
}

/** A gift for several people is in each of their folders. DATA-SHARED says it's one gift, and only the first has the picture. */
private fun bookmark(g: Gift, personId: String?, first: Boolean) =
    "<DT><A${attr("HREF", g.url ?: searchUrl(g.name))}${attr("DATA-SHARED", g.id.takeIf { g.personIds.size > 1 })}" +
        "${attr("DATA-BOUGHT", g.boughtOn[personId]?.toString())}${attr("DATA-PRICE", g.price)}${attr("ICON", g.image.takeIf { first })}>${escape(g.name)}</A>"

private fun escape(s: String) =
    s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

private fun attr(name: String, value: String?) = if (value == null) "" else " $name=\"${escape(value)}\""

private fun encode(c: Celebration) =
    listOf(c.occasion.name, c.day ?: "", c.year ?: "", URLEncoder.encode(c.name ?: "", "UTF-8")).joinToString(",")

/** Occasions the app used to offer. Lists saved with them keep the day, under its name. */
private val retired = mapOf(
    "NAME_DAY" to ("Name day" to null), "NEW_YEAR" to ("New Year" to MonthDay.of(1, 1)),
    "THREE_KINGS" to ("Three Kings' Day" to MonthDay.of(1, 6)), "WOMENS_DAY" to ("Women's Day" to MonthDay.of(3, 8)),
    "CHILDRENS_DAY" to ("Children's Day" to MonthDay.of(6, 1)), "HALLOWEEN" to ("Halloween" to MonthDay.of(10, 31)),
    "ST_NICHOLAS" to ("St Nicholas" to MonthDay.of(12, 6)),
)

private fun decode(s: String): Celebration? = runCatching {
    val (kind, day, year, name) = s.split(",")
    retired[kind]?.let { (label, on) -> return Celebration(Occasion.OTHER, on ?: MonthDay.parse(day), name = label) }
    val occasion = Occasion.valueOf(kind)
    if (!occasion.asksDate) return Celebration(occasion)
    Celebration(
        occasion,
        day.ifEmpty { null }?.let(MonthDay::parse),
        year.toIntOrNull()?.takeIf { it in 1900..Year.now().value },
        URLDecoder.decode(name, "UTF-8").take(MAX_TEXT).ifEmpty { null },
    )
}.getOrNull()

/** Reads our own file, or bookmarks exported from a browser: folders that hold links become people. */
fun parseBookmarks(html: String): Data {
    val doc = Jsoup.parse(html)
    val links = doc.select("a[href]").groupBy(::folderOf)
    val people = mutableListOf<Person>()
    val gifts = mutableListOf<Gift>()
    val shared = mutableMapOf<String, Int>() // where in gifts
    fun addGifts(personId: String?, elements: List<Element>?) = elements.orEmpty().forEach { a ->
        val sharedId = a.attr("data-shared")
        val bought = runCatching { LocalDate.parse(a.attr("data-bought")) }.getOrNull()?.takeIf { it.year in 2000..Year.now().value + 1 }
        val boughtOn = if (bought != null && personId != null) mapOf(personId to bought) else emptyMap()
        shared[sharedId]?.let { i ->
            gifts[i] = gifts[i].copy(personIds = gifts[i].personIds + listOfNotNull(personId), boughtOn = gifts[i].boughtOn + boughtOn)
            return@forEach
        }
        if (sharedId.isNotEmpty()) shared[sharedId] = gifts.size
        val url = a.attr("href")
        val name = a.text().ifBlank { url }.take(MAX_TEXT)
        gifts += Gift(
            personIds = setOfNotNull(personId),
            boughtOn = boughtOn,
            name = name,
            url = url.takeIf { isWebUrl(it) && !it.startsWith(SEARCH) },
            price = a.attr("data-price").take(MAX_TEXT).ifEmpty { null },
            image = if (a.hasAttr("icon") && a.attr("icon") == NO_PICTURE) NO_PICTURE else picture(a.attr("icon")),
        )
    }
    for (folder in doc.select("h3")) {
        if (!folder.hasAttr("data-celebrations") && folder !in links) continue
        val person = Person(
            id = folder.attr("data-id").takeIf { it.length in 1..MAX_ID } ?: newId(),
            name = folder.text().take(MAX_TEXT),
            celebrations = folder.attr("data-celebrations").split(";").mapNotNull(::decode).distinct(),
            photo = picture(folder.attr("data-photo")),
        )
        people += person
        addGifts(person.id, links[folder])
    }
    addGifts(null, links[null])
    return Data(people, gifts)
}

private fun picture(uri: String) = uri.takeIf { it.startsWith("data:image/") && it.length <= MAX_PICTURE }

private fun folderOf(link: Element): Element? = link.parents()
    .firstOrNull { it.normalName() == "dl" }
    ?.previousElementSibling()?.takeIf { it.normalName() == "h3" }

fun isWebUrl(url: String) = url.length <= MAX_URL &&
    Uri.parse(url).let { it.scheme?.lowercase() in setOf("http", "https") && !it.host.isNullOrEmpty() }
