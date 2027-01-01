package io.github.cjdcordeiro.lacinho

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import org.jsoup.Connection
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer

/** What a product page says about itself. [image] is a URL after parsing and a data: URI after fetching. */
data class Page(val name: String?, val price: String?, val image: String?)

/** The first web address in some text, since apps often share "Look at this! https://..." */
fun findUrl(text: String): String? = (
    Regex("""https?://[^\s<>"]+""", RegexOption.IGNORE_CASE).find(text)?.value?.trimEnd('.', ',', ')', '!', '?', ';')
        ?: text.trim().takeIf { Regex("""([\w-]+\.){1,10}[a-z]{2,}(/\S*)?""", RegexOption.IGNORE_CASE).matches(it) }?.let { "https://$it" }
    )?.takeIf { it.length <= MAX_URL }

fun parsePage(doc: Document): Page {
    fun meta(vararg names: String) = names.firstNotNullOfOrNull { n ->
        doc.selectFirst("meta[property=$n], meta[name=$n]")?.attr("content")?.trim()?.ifEmpty { null }
    }
    val product = doc.select("script[type=application/ld+json]").asSequence()
        .mapNotNull { runCatching { JSONTokener(it.data()).nextValue() }.getOrNull() }
        .flatMap(::objects)
        .firstOrNull { it.text("@type") in setOf("Product", "ProductGroup") }
    val offer = product?.let(::objects)?.firstOrNull { it.text("price") != null || it.text("lowPrice") != null }

    val amount = offer?.text("price") ?: offer?.text("lowPrice")
        ?: meta("product:price:amount", "og:price:amount")
        ?: doc.selectFirst("[itemprop=price]")?.let { it.attr("content").ifEmpty { it.text() } }?.ifBlank { null }
    val currency = offer?.text("priceCurrency")
        ?: meta("product:price:currency", "og:price:currency")
        ?: doc.selectFirst("[itemprop=priceCurrency]")?.let { it.attr("content").ifEmpty { it.text() } }

    return Page(
        name = (product?.text("name")?.let { Jsoup.parse(it).text() }
            ?: meta("og:title", "twitter:title")
            ?: doc.title().trim().ifEmpty { null })?.take(MAX_TEXT),
        price = amount?.let { if (it.any(Char::isDigit)) "$it ${currency.orEmpty()}".trim().take(MAX_TEXT) else null },
        image = (product?.text("image") ?: meta("og:image:secure_url", "og:image", "twitter:image"))
            ?.let { org.jsoup.internal.StringUtil.resolve(doc.baseUri(), it) }?.ifEmpty { null },
    )
}

/** This JSON value and everything nested in it, outermost first. */
private fun objects(json: Any?): Sequence<JSONObject> = when (json) {
    is JSONObject -> sequenceOf(json) + json.keys().asSequence().flatMap { objects(json.opt(it)) }
    is JSONArray -> (0 until json.length()).asSequence().flatMap { objects(json.opt(it)) }
    else -> emptySequence()
}

/** schema.org fields can be a value, a list of values, or an object holding the URL. */
private fun JSONObject.text(key: String): String? = when (val v = opt(key).takeIf { it != JSONObject.NULL }) {
    null -> null
    is JSONArray -> v.optJSONObject(0)?.text("url") ?: v.optString(0)
    is JSONObject -> v.text("url")
    else -> v.toString()
}?.trim()?.ifEmpty { null }

/** The site's own icons, sharpest first. Every site can also have one at /favicon.ico, whether its pages say so or not. */
internal fun iconUrls(doc: Document): List<String> = doc.select("link[rel~=(?i)^(shortcut )?icon$], link[rel~=(?i)^apple-touch-icon]")
    .filterNot { it.attr("type").contains("svg", ignoreCase = true) || it.attr("href").contains(".svg", ignoreCase = true) } // Android can't read those
    .sortedByDescending {
        it.attr("sizes").split(' ').maxOf { size -> size.substringBefore('x').toIntOrNull() ?: 0 }
            .takeIf { px -> px > 0 } ?: if (it.attr("rel").startsWith("apple", ignoreCase = true)) 180 else 0
    }
    .map { it.absUrl("href") }.filter(::isWebUrl).distinct().take(2) + listOfNotNull(faviconUrl(doc.location()))

private fun faviconUrl(url: String) = org.jsoup.internal.StringUtil.resolve(url, "/favicon.ico").ifEmpty { null }

/**
 * Reads a product page. Its picture is the site's icon when the product's own can't be had, even if the site refuses to show the page.
 * Throws when the site gives nothing at all. Tests replace it.
 */
var fetchPage: suspend (String) -> Page = { url ->
    withContext(Dispatchers.IO) {
        val doc = runCatching { request(url).get() }
        val page = doc.mapCatching(::parsePage)
        val icons = doc.mapCatching(::iconUrls).getOrNull() ?: listOfNotNull(faviconUrl(url))
        val image = page.getOrNull()?.image?.let { fetchPicture(it, 15_000) } ?: icons.firstNotNullOfOrNull { fetchPicture(it, 5_000) }
        if (image == null) page.getOrThrow()
        Page(page.getOrNull()?.takeIf { it.isNamed(url) }?.name, page.getOrNull()?.price, image)
    }
}

private fun fetchPicture(url: String, timeout: Int): String? =
    runCatching { thumbnail(request(url).timeout(timeout).ignoreContentType(true).execute().bodyAsBytes()) }.getOrNull()

/** Links that were already tried since the app started, so that a site without a picture isn't asked again and again. */
private val tried = mutableSetOf<String>()

/** Looks for the pictures that gifts with a link don't have yet, like those loaded from a file, and saves each as it arrives. */
suspend fun findPictures(gifts: List<Gift>) = coroutineScope {
    val turns = Semaphore(4)
    gifts.filter { it.image == null }.mapNotNullTo(LinkedHashSet()) { it.url }.filter { it !in tried }.forEach { url ->
        launch {
            val image = turns.withPermit {
                try {
                    fetchPage(url).image
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) { // a badly nested page can overflow the stack
                    null
                }
            }
            tried += url
            if (image != null) try {
                Store.update { withPicture(url, image).checkSize() }
            } catch (_: TooBig) { // the list matters more than its pictures
            }
        }
    }
}

/** Robot checks are often titled with just the site's address, like "Amazon.com". */
internal fun Page.isNamed(url: String) =
    name != null && !name.equals(Uri.parse(url).host?.removePrefix("www."), ignoreCase = true)

/** The readable part of an address: ".../listing/123/blue-ceramic-mug" is "Blue ceramic mug". */
fun nameFromUrl(url: String): String? = Uri.parse(url).pathSegments
    .map { it.substringBeforeLast(".htm").split('-', '_', ' ', '+').filter { word -> word.any(Char::isLetter) } }
    .lastOrNull { it.size > 1 && it.sumOf(String::length) > 5 } // not "en-us"
    ?.joinToString(" ")?.replaceFirstChar(Char::uppercase)

private fun request(url: String): Connection = Jsoup.connect(url.replaceFirst(Regex("^http:", RegexOption.IGNORE_CASE), "https:"))
    .userAgent("Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0 Mobile Safari/537.36")
    .timeout(15_000)
    .maxBodySize(8 * 1024 * 1024)

private const val THUMBNAIL_PX = 256

/** Shrinks an image to a small data: URI, so pictures travel inside the bookmark file. */
fun thumbnail(bytes: ByteArray): String {
    val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val scale = THUMBNAIL_PX.toFloat() / maxOf(info.size.width, info.size.height)
        if (scale < 1) decoder.setTargetSize(
            maxOf(1, (info.size.width * scale).toInt()),
            maxOf(1, (info.size.height * scale).toInt()),
        )
    }
    val out = ByteArrayOutputStream()
    @Suppress("DEPRECATION") // WEBP_LOSSY needs Android 11
    bitmap.compress(Bitmap.CompressFormat.WEBP, 80, out)
    return "data:image/webp;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
}
