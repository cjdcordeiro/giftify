package io.github.cjdcordeiro.lacinho

import android.graphics.Bitmap
import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.nio.ByteBuffer
import java.nio.ByteOrder

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LinksTest {
    private fun parse(html: String) = parsePage(Jsoup.parse(html, "https://shop.example/p/1"))

    @Test fun structuredDataWins() = assertEquals(
        Page("Olive & fig candle", "24.90 EUR", "https://shop.example/candle.jpg"),
        parse(
            """<title>Shop</title><meta property="og:title" content="Buy now!">
            <script type="application/ld+json">not json</script>
            <script type="application/ld+json">{"@graph":[{"@type":"BreadcrumbList","name":"x"},
              {"@type":["Product"],"name":"Olive &amp; fig candle","image":["/candle.jpg"],
               "offers":[{"@type":"Offer","price":"24.90","priceCurrency":"EUR"}]}]}</script>""",
        ),
    )

    @Test fun imageObjectsAndPriceRanges() = assertEquals(
        Page("Shoes", "50 CHF", "https://cdn.example/s.jpg"),
        parse(
            """<script type="application/ld+json">{"@type":"Product","name":"Shoes","image":{"@type":"ImageObject","url":"https://cdn.example/s.jpg"},
            "offers":{"@type":"AggregateOffer","lowPrice":50,"highPrice":90,"priceCurrency":"CHF"}}</script>""",
        ),
    )

    @Test fun openGraph() = assertEquals(
        Page("Mug", "12 USD", "https://cdn.example/m.png"),
        parse(
            """<meta property="og:title" content="Mug"><meta property="og:image" content="https://cdn.example/m.png">
            <meta property="product:price:amount" content="12"><meta property="product:price:currency" content="USD">""",
        ),
    )

    @Test fun microdata() = assertEquals(
        "9.99 GBP",
        parse("""<span itemprop="price" content="9.99">£9.99</span><meta itemprop="priceCurrency" content="GBP">""").price,
    )

    @Test fun plainPageOnlyHasATitle() = assertEquals(Page("A blog post", null, null), parse("<title> A blog post </title>"))

    @Test fun emptyPageHasNothing() = assertEquals(Page(null, null, null), parse(""))

    @Test fun addressesCanNameAGift() {
        assertEquals("Blue ceramic mug", nameFromUrl("https://shop.example/listing/123/blue-ceramic-mug?ref=1"))
        assertEquals("Bonsai tree", nameFromUrl("https://shop.example/en-us/product/bonsai-tree-10281"))
        assertNull(nameFromUrl("https://shop.example/dp/B08N5"))
        assertNull(nameFromUrl("https://shop.example/en-us/p/123"))
        assertNull(nameFromUrl("https://shop.example"))
    }

    @Test fun aSiteAddressIsNotAName() {
        assertFalse(Page("Amazon.com", null, null).isNamed("https://www.amazon.com/dp/B08N5"))
        assertTrue(Page("Blue mug", null, null).isNamed("https://www.amazon.com/dp/B08N5"))
    }

    @Test fun siteIconsSharpestFirst() {
        fun icons(html: String) = iconUrls(Jsoup.parse(html, "https://shop.example/p/1"))
        assertEquals(listOf("https://shop.example/favicon.ico"), icons("<title>No icons</title>"))
        assertEquals(
            listOf("https://shop.example/touch.png", "https://cdn.example/32.png", "https://shop.example/favicon.ico"),
            icons(
                """<link rel="icon" href="/logo.svg" type="image/svg+xml" sizes="any"><link rel="shortcut icon" href="/16.png" sizes="16x16">
                <link rel="icon" href="//cdn.example/32.png" sizes="16x16 32x32"><link rel="mask-icon" href="/mask.png"><link rel="apple-touch-icon" href="/touch.png">""",
            ),
        )
    }

    @Test fun iconFilesCanBeRead() {
        // A 16 px favicon.ico with a PNG inside.
        val png = java.io.ByteArrayOutputStream().also { Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        val ico = ByteBuffer.allocate(22 + png.size).order(ByteOrder.LITTLE_ENDIAN)
            .putShort(0).putShort(1).putShort(1).put(16).put(16).put(0).put(0).putShort(1).putShort(32).putInt(png.size).putInt(22).put(png).array()
        assertEquals(16, readPicture(thumbnail(ico))!!.width)
    }

    @Test fun endlessTextIsCut() {
        val long = "x".repeat(600_000)
        assertEquals(MAX_TEXT, parse("<title>$long</title>").name!!.length)
        assertNull(findUrl("https://a.example/$long"))
        assertNull(findUrl("a.".repeat(300_000) + "com"))
    }

    @Test fun findsTheLinkInSharedText() {
        assertEquals("https://a.example/x?y=1", findUrl("Look at this! https://a.example/x?y=1."))
        assertEquals("https://shop.example/mug", findUrl(" shop.example/mug "))
        assertNull(findUrl("A nice scarf"))
        assertNull(findUrl("scarf"))
    }
}
