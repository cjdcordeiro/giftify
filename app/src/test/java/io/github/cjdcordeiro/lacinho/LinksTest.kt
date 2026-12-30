package io.github.cjdcordeiro.lacinho

import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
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
