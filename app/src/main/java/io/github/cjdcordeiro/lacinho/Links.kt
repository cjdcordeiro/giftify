package io.github.cjdcordeiro.lacinho

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.Base64
import kotlinx.coroutines.Dispatchers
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

/** Reads a product page. Throws when the site refuses or can't be reached. Tests replace it. */
var fetchPage: suspend (String) -> Page = { url ->
    withContext(Dispatchers.IO) {
        val page = parsePage(request(url).get())
        page.copy(
            name = page.name.takeIf { page.isNamed(url) },
            image = page.image?.let { runCatching { thumbnail(request(it).ignoreContentType(true).execute().bodyAsBytes()) }.getOrNull() },
        )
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
