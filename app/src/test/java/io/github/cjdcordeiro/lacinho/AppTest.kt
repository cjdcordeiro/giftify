package io.github.cjdcordeiro.lacinho

import android.Manifest
import android.app.Activity
import android.app.Application
import android.app.KeyguardManager
import android.app.LocaleManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.LocaleList
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Event
import android.view.WindowManager
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowSystemClock as SystemClock
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.time.MonthDay

/** Drives the real app from screen to saved file. Screenshots land in build/reports/screenshots. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xhdpi")
class AppTest {
    @get:Rule val ui = createEmptyComposeRule()
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val soon = LocalDate.now().plusDays(3)
    private val ana = Person(id = "ana", name = "Ana", celebrations = listOf(Celebration(Occasion.BIRTHDAY, MonthDay.from(soon), 1990), Celebration(Occasion.CHRISTMAS)))
    private val rui = Person(id = "rui", name = "Rui Tavares", celebrations = listOf(Celebration(Occasion.CHRISTMAS), Celebration(Occasion.VALENTINES)))
    private val lamp = Gift(personIds = setOf("ana"), name = "Reading lamp", url = "https://www.shop.example/lamp", price = "49.90 EUR", image = picture())

    @Before fun setUp() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        fetchPage = { throw IOException("Tests stay offline") }
    }

    private fun launch(intent: Intent = Intent(app, MainActivity::class.java)) =
        ActivityScenario.launch<MainActivity>(intent.setClass(app, MainActivity::class.java))

    private fun share(text: String) = launch(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text))

    private fun ActivityScenario<MainActivity>.screenshot(name: String) {
        ui.waitForIdle()
        onActivity {
            val view = it.window.decorView
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            val file = File("build/reports/screenshots/$name.png").apply { parentFile!!.mkdirs() }
            file.outputStream().use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
        }
    }

    private fun tap(text: String) = ui.onNodeWithText(text).performClick()
    private fun type(field: String, text: String) = ui.onNode(hasSetTextAction() and hasText(field)).performScrollTo().performTextInput(text)

    @Test fun addsTheFirstPerson() {
        launch().use {
            it.screenshot("welcome")
            tap("Add a person")
            tap("Save person")
            ui.onNodeWithText("Enter a name").assertExists()
            ui.onNodeWithText("Choose at least one celebration").assertExists()

            type("Name", "Ana")
            ui.onNodeWithText("Christmas").performScrollTo().performClick()
            ui.onNodeWithText("Birthday").performScrollTo().performClick()
            tap("Save person")
            ui.onNodeWithText("Enter a valid day and month").assertExists()
            assertTrue(Store.data.people.isEmpty())

            type("Day", "12")
            ui.onNodeWithContentDescription("Month").performScrollTo().performClick()
            ui.onNodeWithText("May").performScrollTo().performClick()
            type("Year", "1990")
            it.screenshot("person-form")
            tap("Save person")
            ui.onNodeWithText("Keep your list safe").assertIsDisplayed()
            tap("Not now")
            ui.onNodeWithText("Birthday, turns", substring = true).assertExists()
        }
        // What's on disk is what a new phone would restore.
        Store.open(File(app.filesDir, "lacinho.html"))
        assertEquals("Ana", Store.data.people.single().name)
        assertEquals(
            listOf(Celebration(Occasion.CHRISTMAS), Celebration(Occasion.BIRTHDAY, MonthDay.of(5, 12), 1990)),
            Store.data.people.single().celebrations,
        )
    }

    @Test fun addsAnotherKindOfCelebration() {
        app.getSharedPreferences("app", Context.MODE_PRIVATE).edit().putBoolean("backupProposed", true).commit()
        launch().use {
            tap("Add a person")
            type("Name", "Rui")
            ui.onNodeWithText("Other").performScrollTo().performClick()
            type("Celebration name", "Graduation")
            type("Day", "31")
            ui.onNodeWithContentDescription("Month").performScrollTo().performClick()
            ui.onNodeWithText("July").performScrollTo().performClick()
            tap("Save person")
            ui.onNodeWithText("Graduation").assertIsDisplayed()
        }
    }

    @Test fun addsPeopleFromContacts() {
        Robolectric.setupContentProvider(FakeContacts::class.java, ContactsContract.AUTHORITY)
        val photo = "content://com.android.contacts/display_photo/1"
        val png = java.io.ByteArrayOutputStream().also { Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF3FBFA3.toInt()) }.compress(Bitmap.CompressFormat.PNG, 100, it) }
        shadowOf(app.contentResolver).registerInputStreamSupplier(android.net.Uri.parse(photo)) { png.toByteArray().inputStream() }
        FakeContacts.rows = listOf(
            arrayOf(2, "Rui Tavares", null, "--11-03", Event.TYPE_BIRTHDAY, null),
            arrayOf(1, "Ana Silva", photo, "1990-05-12", Event.TYPE_BIRTHDAY, null),
            arrayOf(1, "Ana Silva", photo, "--05-12", Event.TYPE_BIRTHDAY, null), // the same one, from another account
            arrayOf(1, "Ana Silva", photo, "2015-09-20", Event.TYPE_ANNIVERSARY, null),
            arrayOf(3, "Zé", null, "--06-24", Event.TYPE_CUSTOM, "Name day"),
            arrayOf(4, "Broken", null, "soon", Event.TYPE_BIRTHDAY, null),
            arrayOf(5, null, null, "--01-01", Event.TYPE_BIRTHDAY, null),
        )
        launch().use {
            tap("Add a person")
            tap("Add from contacts")
            it.screenshot("contacts-why")
            shadowOf(app).grantPermissions(Manifest.permission.READ_CONTACTS)
            it.moveToState(Lifecycle.State.STARTED)
            it.moveToState(Lifecycle.State.RESUMED)
            ui.waitUntil(5_000) { ui.onAllNodes(hasText("Ana Silva")).fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithText("Choose who to add").assertIsNotEnabled()
            ui.onNodeWithText("Broken").assertDoesNotExist()
            tap("Select all")
            ui.onNodeWithText("Add 3 people").assertIsDisplayed()
            tap("Zé")
            it.recreate()
            ui.waitUntil(5_000) { ui.onAllNodes(hasText("Add 2 people")).fetchSemanticsNodes().isNotEmpty() }
            Thread.sleep(300) // the photo
            it.screenshot("contacts")
            tap("Add 2 people")
            ui.waitUntil(5_000) { ui.onAllNodes(hasText("Keep your list safe")).fetchSemanticsNodes().isNotEmpty() }
            tap("Not now")
            ui.onNodeWithText("Birthday, turns", substring = true).assertExists()
            it.screenshot("contacts-added")

            // Coming back offers only who's left.
            ui.onNodeWithContentDescription("Add").performClick()
            tap("Person")
            it.screenshot("person-form-new")
            type("Name", "Zé")
            tap("Add from contacts")
            ui.waitUntil(5_000) { ui.onAllNodes(hasText("Zé")).fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithText("Ana Silva").assertDoesNotExist()
            // Changing your mind goes back to the form as it was.
            ui.onNodeWithContentDescription("Back").performClick()
            ui.onNode(hasSetTextAction() and hasText("Zé")).assertExists()
        }
        val (ana, rui) = Store.data.people
        assertEquals(listOf(Celebration(Occasion.BIRTHDAY, MonthDay.of(5, 12), 1990), Celebration(Occasion.ANNIVERSARY, MonthDay.of(9, 20))), ana.celebrations)
        assertTrue(ana.photo!!.startsWith("data:image/webp;base64,"))
        assertEquals("Rui Tavares", rui.name)
        assertEquals(2, Store.data.people.size)
    }

    @Test fun contactsStayClosedWithoutPermission() {
        launch().use {
            tap("Add a person")
            tap("Add from contacts")
            tap("Look in my contacts")
            it.onActivity { a ->
                val asked = shadowOf(a).lastRequestedPermission
                assertEquals(listOf(Manifest.permission.READ_CONTACTS), asked.requestedPermissions.toList())
                a.onRequestPermissionsResult(asked.requestCode, asked.requestedPermissions, intArrayOf(PackageManager.PERMISSION_DENIED))
            }
            ui.onNodeWithText("Android won't ask again", substring = true).assertIsDisplayed()
            tap("Open app settings")
            assertEquals("android.settings.APPLICATION_DETAILS_SETTINGS", shadowOf(app).nextStartedActivity.action)
        }
    }

    @Test fun plusButtonOffersPersonAndGift() {
        Store.update { withPerson(ana) }
        launch().use {
            ui.onNodeWithContentDescription("Add").performClick()
            ui.onNodeWithText("Person").assertIsDisplayed()
            ui.onNodeWithText("Add from contacts").assertDoesNotExist() // it's in the person form
            tap("Gift")
            tap("Save gift")
            ui.onNodeWithText("Enter a name").assertExists()
            type("Gift name", "Pottery class")
            ui.onNodeWithText("Ana").performScrollTo().performClick()
            tap("Save gift")
            ui.onNodeWithText("Birthday, turns", substring = true).assertExists()
        }
        assertEquals(listOf("Pottery class"), Store.data.giftsFor("ana").map { it.name })
    }

    @Test fun iconShortcutsOpenTheForms() {
        val (person, gift) = app.getSystemService(ShortcutManager::class.java).dynamicShortcuts.sortedBy { it.rank }
        assertEquals(listOf("Add a person", "Add a gift"), listOf(person, gift).map { it.shortLabel })
        Store.update { withPerson(ana) }
        launch(person.intent!!).use {
            fun tapShortcut(intent: Intent) {
                it.onActivity { a -> InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(a, intent) }
                ui.waitForIdle()
            }
            type("Name", "Rui")
            tapShortcut(gift.intent!!)
            type("Gift name", "Pottery class")
            tapShortcut(gift.intent!!)
            ui.onNode(hasSetTextAction() and hasText("Pottery class")).assertExists()

            // Switching between the two loses nothing.
            tapShortcut(person.intent!!)
            ui.onNode(hasSetTextAction() and hasText("Rui")).assertExists()
            ui.onNodeWithContentDescription("Back").performClick()
            tap("Save gift")
            ui.onNodeWithText("Birthday, turns", substring = true).assertExists()

            tapShortcut(gift.intent!!)
            ui.onNode(hasSetTextAction() and hasText("Pottery class")).assertDoesNotExist()
        }
        assertEquals(listOf("Pottery class"), Store.data.giftsFor(null).map { it.name })
    }

    @Test @Config(qualifiers = "+pt-rPT") fun iconShortcutsSpeakThePhonesLanguage() {
        val icons = app.getSystemService(ShortcutManager::class.java).dynamicShortcuts.sortedBy { it.rank }
        assertEquals(listOf("Adicionar uma pessoa", "Adicionar uma prenda"), icons.map { it.shortLabel })
        val bitmap = Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888)
        listOf(R.drawable.shortcut_person, R.drawable.shortcut_gift).forEachIndexed { i, icon ->
            app.getDrawable(icon)!!.apply { setBounds(i * 200, 0, i * 200 + 200, 200) }.draw(Canvas(bitmap))
        }
        File("build/reports/screenshots/shortcuts.png").apply { parentFile!!.mkdirs() }.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun oneGiftForTwoPeople() {
        Store.update { Data(listOf(ana, rui), listOf(lamp)) }
        launch().use {
            ui.onNodeWithText("Birthday, turns", substring = true).performClick()
            ui.onNodeWithContentDescription("Edit Reading lamp").performClick()
            ui.onNodeWithText("Rui Tavares").performScrollTo().performClick()
            it.screenshot("gift-form-people")
            tap("Save gift")
            ui.onNodeWithText("Also for Rui Tavares").assertIsDisplayed()
            it.screenshot("person")
        }
        val gift = Store.data.gifts.single()
        assertEquals(listOf(gift), Store.data.giftsFor("rui"))
        assertEquals(listOf(gift), Store.data.giftsFor("ana"))
    }

    @Test fun swipingMarksAGiftAsBoughtForThatPerson() {
        Store.update { Data(listOf(ana, rui), listOf(lamp.copy(personIds = setOf("ana", "rui")), Gift(personIds = setOf("ana"), name = "Pottery class"))) }
        launch().use {
            ui.onNodeWithText("Birthday, turns", substring = true).performClick()
            ui.onNodeWithText("Reading lamp").performTouchInput { swipeRight() }
            ui.onNodeWithText("Bought", substring = false).assertIsDisplayed()
            it.screenshot("person-bought")
            assertEquals(mapOf("ana" to LocalDate.now()), Store.data.gifts[0].boughtOn)

            // Editing it doesn't forget that.
            ui.onNodeWithContentDescription("Edit Reading lamp").performClick()
            tap("Save gift")
            assertEquals(mapOf("ana" to LocalDate.now()), Store.data.gifts[0].boughtOn)
            ui.onNodeWithContentDescription("Back").performClick()
            ui.onNodeWithText("In 3 days, 1 gift bought, 1 gift idea").assertIsDisplayed()

            ui.onNodeWithText("Birthday, turns", substring = true).performClick()
            ui.onNodeWithText("Reading lamp").performTouchInput { swipeLeft() }
            ui.waitForIdle()
            assertTrue(Store.data.gifts[0].boughtOn.isEmpty())
            ui.onNodeWithText("Reading lamp").assertIsDisplayed()
            ui.onNodeWithText("Bought").assertDoesNotExist()
        }
    }

    private val loose = listOf("Board game", "Fig candle", "Wool socks", "Tea set").map { Gift(id = it, personIds = emptySet(), name = it) } + lamp.copy(id = "lamp", personIds = emptySet())

    @Test fun givesSeveralLooseGiftsToPeople() {
        Store.update { Data(listOf(ana, rui), loose) }
        launch().use {
            ui.onNodeWithText("5 gift ideas").performScrollTo().performClick()
            it.screenshot("loose")
            tap("Select")
            ui.onNodeWithText("Choose people").assertIsNotEnabled()
            ui.onNodeWithText("Delete").assertIsNotEnabled()
            tap("Board game")
            tap("Reading lamp")
            tap("Tea set")
            tap("Tea set")
            it.recreate() // turning the phone keeps the choice
            ui.onNodeWithText("2 selected").assertIsDisplayed()
            it.screenshot("loose-choosing")
            tap("Choose people")
            ui.onNodeWithText("Save").assertIsNotEnabled()
            tap("Ana")
            tap("Rui Tavares")
            tap("Save")
            ui.onNodeWithText("Board game").assertDoesNotExist()
            ui.onNodeWithText("Tea set").assertIsDisplayed()
            ui.onNodeWithText("Select").assertIsDisplayed()

            // Giving away the rest leaves nothing to show here.
            tap("Select")
            tap("Select all")
            tap("Choose people")
            tap("Ana")
            tap("Save")
            ui.onNodeWithText("In 3 days, 5 gift ideas").assertIsDisplayed()
            ui.onNodeWithText("Not for anyone yet").assertDoesNotExist()
        }
        Store.open(File(app.filesDir, "lacinho.html"))
        assertEquals(setOf("Board game", "Reading lamp"), Store.data.giftsFor("rui").map { it.name }.toSet())
        assertEquals(5, Store.data.giftsFor("ana").size)
        assertEquals(5, Store.data.gifts.size)
    }

    @Test fun deletesSeveralLooseGifts() {
        Store.update { Data(listOf(ana), loose + Gift(personIds = setOf("ana"), name = "Pottery class")) }
        launch().use {
            ui.onNodeWithText("5 gift ideas").performScrollTo().performClick()
            ui.onNodeWithText("Wool socks").performTouchInput { longClick() }
            ui.onNodeWithText("1 selected").assertIsDisplayed()
            tap("Tea set")
            tap("Delete")
            ui.onNodeWithText("Delete 2 gifts?").assertIsDisplayed()
            tap("Keep")
            assertEquals(6, Store.data.gifts.size)
            it.onActivity { a -> a.onBackPressedDispatcher.onBackPressed() } // stops choosing, and stays on the page
            ui.onNodeWithText("Select").assertIsDisplayed()

            tap("Select")
            tap("Wool socks")
            tap("Tea set")
            tap("Delete")
            ui.onNode(hasText("Delete") and hasAnyAncestor(isDialog())).performClick()
            ui.onNodeWithText("Wool socks").assertDoesNotExist()
        }
        assertEquals(listOf("Board game", "Fig candle", "Reading lamp", "Pottery class"), Store.data.gifts.map { it.name })
    }

    @Test fun choosingPeopleWithNobodyOnTheList() {
        Store.update { Data(gifts = loose) }
        launch().use {
            tap("5 gift ideas")
            tap("Select")
            tap("Tea set")
            tap("Choose people")
            tap("Add a person")
            ui.onNodeWithText("Save person").assertIsDisplayed()
            ui.onNodeWithContentDescription("Back").performClick()
            ui.onNodeWithText("1 selected").assertIsDisplayed()
        }
    }

    @Test fun sharedPageBecomesAGift() {
        fetchPage = { url ->
            assertEquals("https://shop.example/candle", url)
            Page("Fig candle", "24.90 EUR", picture())
        }
        share("Look! https://shop.example/candle").use {
            ui.waitUntil(5_000) { ui.onAllNodes(hasText("Fig candle")).fetchSemanticsNodes().isNotEmpty() }
            it.screenshot("gift-form-shared")
            tap("Save gift")
            ui.onNodeWithText("Not for anyone yet").assertExists()
        }
        val gift = Store.data.giftsFor(null).single()
        assertEquals("https://shop.example/candle", gift.url)
        assertEquals("24.90 EUR", gift.price)
        assertTrue(gift.image!!.startsWith("data:image/webp;base64,"))
    }

    @Test fun loadedGiftsGetTheirPictures() {
        val asked = java.util.Collections.synchronizedList(mutableListOf<String>())
        fetchPage = { url ->
            asked += url
            if ("closed" in url) throw IOException("refused")
            Page("Shop", null, icon())
        }
        fun gift(name: String, url: String?, image: String? = null) = Gift(id = name, personIds = emptySet(), name = name, url = url, image = image)
        Store.update {
            Data(
                gifts = listOf(
                    gift("Trekking with llamas in the mountains above the lake", "https://icons.example/"), gift("Cheese bath", "https://icons.example/"),
                    gift("Lamp", "https://photo.example/", picture()), gift("Plain", "https://plain.example/", NO_PICTURE),
                    gift("Closed", "https://closed.example/"), gift("No link", null),
                ),
            )
        }
        launch().use {
            tap("6 gift ideas")
            ui.waitUntil(5_000) { Store.data.gifts[1].image != null && asked.size == 2 }
            it.screenshot("loose-icons")
            ui.onNodeWithContentDescription("Back").performClick()
            tap("6 gift ideas")
            ui.waitForIdle()

            // A removed picture stays removed.
            ui.onNodeWithContentDescription("Edit Cheese bath").performClick()
            tap("Remove picture")
            tap("Save gift")
            ui.waitForIdle()
        }
        assertEquals(setOf("https://icons.example/", "https://closed.example/"), asked.toSet())
        assertEquals(2, asked.size)
        Store.open(File(app.filesDir, "lacinho.html"))
        assertEquals(listOf(icon(), NO_PICTURE, picture(), NO_PICTURE, null, null), Store.data.gifts.map { it.image })
    }

    private fun icon() = java.io.ByteArrayOutputStream().also { Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFFD0342C.toInt()) }.compress(Bitmap.CompressFormat.PNG, 100, it) }
        .let { thumbnail(it.toByteArray()) }

    @Test fun unreadablePageStillSavesWithATypedName() {
        share("https://shop.example/secret").use {
            ui.waitUntil(5_000) { ui.onAllNodes(hasText("Type the name yourself", substring = true)).fetchSemanticsNodes().isNotEmpty() }
            type("Gift name", "Secret thing")
            tap("Save gift")
        }
        assertEquals("Secret thing", Store.data.gifts.single().name)
    }

    @Test fun aPageThatBreaksTheReaderIsJustUnreadable() {
        val deep = "[".repeat(200_000)
        fetchPage = { parsePage(org.jsoup.Jsoup.parse("""<script type="application/ld+json">$deep</script>""", it)); throw StackOverflowError() }
        share("https://shop.example/secret").use {
            ui.waitUntil(5_000) { ui.onAllNodes(hasText("Type the name yourself", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        }
    }

    @Test fun aCrowdedDayStillOpens() {
        val christmas = listOf(Celebration(Occasion.CHRISTMAS), Celebration(Occasion.HANUKKAH))
        Store.update { Data((1..500).map { Person(name = "$it " + "long name ".repeat(29), celebrations = christmas) }) }
        launch().use {
            ui.onAllNodes(hasText("long name", substring = true))[0].assertIsDisplayed()
            it.screenshot("timeline-crowded")
        }
    }

    @Test fun onlySmallPicturesAreUnpacked() {
        fun png(px: Int) = java.io.ByteArrayOutputStream().also { Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }
            .let { "data:image/png;base64," + java.util.Base64.getEncoder().encodeToString(it.toByteArray()) }
        assertTrue(readPicture(png(256)) != null)
        assertNull(readPicture(png(3_000)))
        assertTrue(readPicture(picture()) != null)
    }

    @Test fun unreadablePageIsNamedByItsTitleOrAddress() {
        val link = "https://shop.example/listing/123/blue-ceramic-mug"
        share(link).use {
            ui.waitUntil(5_000) { ui.onAllNodes(hasText("Check the name", substring = true)).fetchSemanticsNodes().isNotEmpty() }
            tap("Save gift")
        }
        launch(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, link).putExtra(Intent.EXTRA_SUBJECT, "Blue mug - Shop")).use {
            ui.waitUntil(5_000) { ui.onAllNodes(hasText("Check the name", substring = true)).fetchSemanticsNodes().isNotEmpty() }
            tap("Save gift")
        }
        assertEquals(listOf("Blue ceramic mug", "Blue mug - Shop"), Store.data.gifts.map { it.name })
    }

    @Test fun sharedPlainTextIsTheIdea() {
        share("A warm scarf").use { tap("Save gift") }
        assertEquals("A warm scarf", Store.data.gifts.single().name)
        assertNull(Store.data.gifts.single().url)
    }

    @Test fun personShowsDatesAndGiftsAndSearchesShops() {
        Store.update { Data(listOf(ana, rui), listOf(lamp, Gift(personIds = setOf("ana"), name = "Pottery class"))) }
        launch().use {
            it.screenshot("timeline")
            ui.onNodeWithText("Birthday, turns", substring = true).performClick()
            ui.onNodeWithText("in 3 days").assertIsDisplayed()
            ui.onNodeWithText("years old", substring = true).assertIsDisplayed()
            ui.onNodeWithText("49.90 EUR").assertIsDisplayed()
            it.screenshot("person")

            tap("Reading lamp")
            assertEquals("https://www.google.com/search?udm=28&q=Reading+lamp", shadowOf(app).nextStartedActivity.dataString)
            ui.onNodeWithContentDescription("Open saved page for Reading lamp").performClick()
            assertEquals("https://www.shop.example/lamp", shadowOf(app).nextStartedActivity.dataString)

            ui.onNodeWithContentDescription("Edit Reading lamp").performClick()
            ui.onNodeWithText("Delete gift").performScrollTo().performClick()
            tap("Delete")
            ui.onNodeWithText("Reading lamp").assertDoesNotExist()
            ui.onNodeWithText("Pottery class").assertIsDisplayed()
        }
    }

    @Test fun initialsComeFromFirstAndLastName() = assertEquals(
        listOf("A", "AS", "ÉL", "A", "🎁", ""),
        listOf("ana", " Ana Maria da  Silva ", "Émile Lund", "Ana (work)", "🎁", "").map(::initials),
    )

    @Test @Config(qualifiers = "w320dp-h600dp-xhdpi") fun logoFitsANarrowPhone() {
        fun assertWholeLogo() = ui.onNodeWithContentDescription("Lacinho").getUnclippedBoundsInRoot().let {
            assertTrue("$it", it.right <= 320.dp && it.width / it.height > 2.03f)
        }
        launch().use {
            it.screenshot("welcome-narrow")
            assertWholeLogo()
            Store.update { Data(listOf(ana)) }
            it.screenshot("timeline-narrow")
            assertWholeLogo()
        }
    }

    @Test fun formSurvivesRotation() {
        launch().use {
            tap("Add a person")
            type("Name", "Ana")
            it.recreate()
            ui.onNode(hasSetTextAction() and hasText("Ana")).assertExists()
        }
    }

    @Test fun reminderOpensThePerson() {
        Store.update { Data(listOf(ana), listOf(lamp)) }
        val manager = app.getSystemService(NotificationManager::class.java)
        val notifications = shadowOf(manager)
        ReminderReceiver().onReceive(app, Intent())
        val posted = notifications.allNotifications.single()
        assertEquals("Ana: Birthday in 3 days", posted.extras.getString("android.title"))
        assertEquals("Nothing bought yet. Your ideas: Reading lamp", posted.extras.getString("android.text"))
        assertEquals(listOf("Nothing bought yet. Your ideas:", "Reading lamp"), posted.extras.getCharSequenceArray("android.textLines")!!.map { "$it" })

        manager.cancelAll()
        ReminderReceiver().onReceive(app, Intent())
        assertTrue("Told twice", notifications.allNotifications.isEmpty())

        launch(shadowOf(posted.contentIntent).savedIntent).use { ui.onNodeWithText("Gift ideas").assertIsDisplayed() }
    }

    @Test fun lockHidesTheListUntilTheOwnerIsBack() {
        fun answer(activity: MainActivity, result: Int) {
            val asked = shadowOf(activity).nextStartedActivityForResult
            assertEquals("android.app.action.CONFIRM_DEVICE_CREDENTIAL", asked.intent.action)
            shadowOf(activity).receiveResult(asked.intent, result, null)
        }
        Store.update { Data(listOf(ana), listOf(lamp)) }
        launch().use {
            ui.onNodeWithContentDescription("Settings").performClick()
            tap("Lock the app")
            ui.onNodeWithText("Set a screen lock in your phone's settings first").assertExists()
            assertFalse(Lock.enabled)

            shadowOf(app.getSystemService(KeyguardManager::class.java)).setIsDeviceSecure(true)
            tap("Lock the app")
            it.onActivity { a -> answer(a, Activity.RESULT_CANCELED) }
            assertFalse(Lock.enabled)
            tap("Lock the app")
            it.onActivity { a -> answer(a, Activity.RESULT_OK) }
            assertTrue(Lock.enabled)
            ui.onNodeWithContentDescription("Back").performClick()

            // Something half typed survives being locked.
            ui.onNodeWithContentDescription("Add").performClick()
            tap("Gift")
            type("Gift name", "Secret thing")
            it.onActivity { a -> assertTrue(a.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0) }
            it.moveToState(Lifecycle.State.CREATED)
            it.moveToState(Lifecycle.State.RESUMED)
            it.screenshot("locked")
            ui.onNodeWithText("Your list is locked").assertIsDisplayed()
            ui.onNodeWithText("Secret thing").assertDoesNotExist()
            it.onActivity { a -> answer(a, Activity.RESULT_CANCELED) }
            ui.onNodeWithText("Your list is locked").assertIsDisplayed()
            tap("Unlock")
            it.onActivity { a -> answer(a, Activity.RESULT_OK) }
            ui.onNode(hasSetTextAction() and hasText("Secret thing")).assertExists()
        }

        // A new start is locked too, and so is a link shared to the app. Reminders don't mention gifts.
        Lock.load(app)
        share("A warm scarf").use {
            ui.onNodeWithText("Your list is locked").assertIsDisplayed()
            it.onActivity { a -> answer(a, Activity.RESULT_OK) }
            ui.onNode(hasSetTextAction() and hasText("A warm scarf")).assertExists()
        }
        val manager = app.getSystemService(NotificationManager::class.java)
        ReminderReceiver().onReceive(app, Intent())
        val extras = shadowOf(manager).allNotifications.single().extras
        assertNull(extras.getString("android.text"))
        assertNull(extras.getCharSequenceArray("android.textLines"))
    }

    @Test fun pickingAPhotoDoesNotLock() {
        Store.update { Data(listOf(ana)) }
        shadowOf(app.getSystemService(KeyguardManager::class.java)).setIsDeviceSecure(true)
        Lock.enable(true)
        launch().use {
            ui.onNodeWithText("Birthday, turns", substring = true).performClick()
            ui.onNodeWithContentDescription("Edit person").performClick()
            tap("Add photo (optional)")
            it.moveToState(Lifecycle.State.CREATED)
            it.moveToState(Lifecycle.State.RESUMED)
            ui.onNodeWithText("Edit person").assertExists()
            tap("Add photo (optional)")
            it.moveToState(Lifecycle.State.CREATED)
            SystemClock.advanceBy(2, java.util.concurrent.TimeUnit.MINUTES)
            it.moveToState(Lifecycle.State.RESUMED)
            ui.onNodeWithText("Your list is locked").assertIsDisplayed()
        }
    }

    @Test fun turningTheLockOffAsksTheOwner() {
        fun MainActivity.answer(result: Int) = shadowOf(this).receiveResult(shadowOf(this).nextStartedActivityForResult.intent, result, null)
        val phone = shadowOf(app.getSystemService(KeyguardManager::class.java))
        phone.setIsDeviceSecure(true)
        launch().use {
            Lock.enable(true)
            ui.onNodeWithContentDescription("Settings").performClick()
            tap("Lock the app")
            assertTrue(Lock.enabled)
            it.onActivity { a -> a.answer(Activity.RESULT_CANCELED) }
            assertTrue(Lock.enabled)
            tap("Lock the app")
            it.onActivity { a -> a.answer(Activity.RESULT_OK) }
            assertFalse(Lock.enabled)
        }
    }

    /** The lock setting comes back with the backup, maybe on a phone that has no screen lock to ask for. */
    @Test fun aRestoredLockNeverShutsTheOwnerOut() {
        Store.update { Data(listOf(ana)) }
        app.getSharedPreferences("app", Context.MODE_PRIVATE).edit().putBoolean("lock", true).commit()
        Lock.load(app)
        val phone = shadowOf(app.getSystemService(KeyguardManager::class.java))
        phone.setIsDeviceSecure(true)
        launch().use { ui.onNodeWithText("Your list is locked").assertIsDisplayed() }
        phone.setIsDeviceSecure(false)
        launch().use {
            ui.onNodeWithText("Your list is locked").assertDoesNotExist()
            ui.onNodeWithContentDescription("Settings").performClick()
            tap("Lock the app")
            assertFalse(Lock.enabled)
        }
    }

    @Test fun leavingAPickerAndOpeningTheAppAgainLocks() {
        Store.update { Data(listOf(ana)) }
        shadowOf(app.getSystemService(KeyguardManager::class.java)).setIsDeviceSecure(true)
        Lock.enable(true)
        launch().use {
            ui.onNodeWithText("Birthday, turns", substring = true).performClick()
            ui.onNodeWithContentDescription("Edit person").performClick()
            tap("Add photo (optional)")
            it.moveToState(Lifecycle.State.CREATED)
            it.onActivity { a -> InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(a, Intent(Intent.ACTION_MAIN)) }
            it.moveToState(Lifecycle.State.RESUMED)
            ui.onNodeWithText("Your list is locked").assertIsDisplayed()
        }
    }

    @Test fun aCopyWaitsWhileTheAppIsLocked() {
        Store.update { Data(listOf(ana)) }
        shadowOf(app.getSystemService(KeyguardManager::class.java)).setIsDeviceSecure(true)
        Lock.enable(true)
        val uri = Uri.parse("content://files/copy.html")
        val written = ByteArrayOutputStream()
        shadowOf(app.contentResolver).registerOutputStream(uri, written)
        launch().use {
            ui.onNodeWithContentDescription("Settings").performClick()
            ui.onNodeWithText("Save a copy").performScrollTo().performClick()
            it.onActivity { a ->
                val asked = shadowOf(a).nextStartedActivityForResult
                assertEquals(Intent.ACTION_CREATE_DOCUMENT, asked.intent.action)
                Lock.close() // it took more than a minute
                shadowOf(a).receiveResult(asked.intent, Activity.RESULT_OK, Intent().setData(uri))
            }
            ui.onNodeWithText("Your list is locked").assertIsDisplayed()
            assertEquals(0, written.size())
            it.onActivity { Lock.open() }
            ui.waitForIdle()
            assertTrue("Ana" in written.toString())
        }
    }

    @Test fun exportsDatesAfterSayingGiftsAreLeftOut() {
        val uri = Uri.parse("content://files/lacinho.ics")
        val written = ByteArrayOutputStream()
        shadowOf(app.contentResolver).registerOutputStream(uri, written)
        launch().use {
            ui.onNodeWithContentDescription("Settings").performClick()
            ui.onNodeWithText("Export dates").performScrollTo().performClick()
            ui.onNodeWithText("No dates yet").assertExists() // nothing to export
            ui.onNodeWithText("Gifts aren't included").assertDoesNotExist()
        }
        val data = Data(listOf(ana), listOf(lamp))
        Store.update { data }
        launch().use {
            ui.onNodeWithContentDescription("Settings").performClick()
            ui.onNodeWithText("Export dates").performScrollTo()
            it.screenshot("settings-calendar")
            tap("Export dates")
            ui.onNodeWithText("Gifts aren't included").assertIsDisplayed()
            tap("Not now")
            it.onActivity { a -> assertNull(shadowOf(a).nextStartedActivityForResult) }
            tap("Export dates")
            tap("Export only dates")
            it.onActivity { a ->
                val asked = shadowOf(a).nextStartedActivityForResult
                assertEquals("text/calendar", asked.intent.type)
                assertEquals("lacinho.ics", asked.intent.getStringExtra(Intent.EXTRA_TITLE))
                shadowOf(a).receiveResult(asked.intent, Activity.RESULT_OK, Intent().setData(uri))
            }
            ui.waitForIdle()
            assertTrue("SUMMARY:Ana: Birthday" in written.toString())
            assertTrue("Reading lamp" !in written.toString())
            assertEquals(data, Store.data)
        }
    }

    @Test fun lockingTakesGiftsOutOfRemindersAlreadyShown() {
        Store.update { Data(listOf(ana), listOf(lamp)) }
        val manager = app.getSystemService(NotificationManager::class.java)
        ReminderReceiver().onReceive(app, Intent())
        assertTrue("Reading lamp" in shadowOf(manager).allNotifications.single().extras.getString("android.text")!!)
        shadowOf(app.getSystemService(KeyguardManager::class.java)).setIsDeviceSecure(true)
        launch().use {
            ui.onNodeWithContentDescription("Settings").performClick()
            tap("Lock the app")
            it.onActivity { a -> shadowOf(a).receiveResult(shadowOf(a).nextStartedActivityForResult.intent, Activity.RESULT_OK, null) }
        }
        val extras = shadowOf(manager).allNotifications.single().extras
        assertEquals("Ana: Birthday in 3 days", extras.getString("android.title"))
        assertNull(extras.getString("android.text"))
        assertNull(extras.getCharSequenceArray("android.textLines"))
        // One whose day has passed has nothing to say any more.
        refreshReminders(app, soon.plusDays(1))
        assertTrue(shadowOf(manager).allNotifications.isEmpty())
    }

    @Test fun settingsScreen() {
        launch().use {
            ui.onNodeWithContentDescription("Settings").performClick()
            it.screenshot("settings")
            ui.onNodeWithText("Lacinho ${BuildConfig.VERSION_NAME}").performScrollTo().assertIsDisplayed()
            it.screenshot("settings-version")
            ui.onNodeWithText("Open backup settings").performScrollTo().performClick()
            val opened = shadowOf(app).nextStartedActivity
            assertEquals("com.google.android.gms.backup.ACTION_BACKUP_SETTINGS", opened.action)
            assertEquals("com.google.android.gms", opened.`package`)
        }
    }

    @Test fun choosesHowEarlyToBeReminded() {
        val inTwelveDays = Celebration(Occasion.OTHER, MonthDay.from(LocalDate.now().plusDays(12)), name = "Graduation")
        Store.update { Data(listOf(Person(name = "Rui", celebrations = listOf(inTwelveDays)))) }
        val notifications = shadowOf(app.getSystemService(NotificationManager::class.java))
        ReminderReceiver().onReceive(app, Intent())
        assertTrue(notifications.allNotifications.isEmpty())
        launch().use {
            ui.onNodeWithContentDescription("Settings").performClick()
            ui.onNodeWithContentDescription("First reminder").assert(hasStateDescription("10 days before"))
            ui.onNodeWithContentDescription("First reminder").performScrollTo().performClick()
            ui.onNodeWithText("2 days before").performScrollTo().performClick()
            ui.onNodeWithText("You're reminded again on the day.").assertExists()
            ui.onNodeWithContentDescription("First reminder").performScrollTo().performClick()
            ui.onNodeWithText("14 days before").performScrollTo().performClick()
            ui.onNodeWithText("You're reminded again 3 days before and on the day.").assertExists()
            it.screenshot("settings-reminders")
        }
        // The next morning, what's already closer than that is told once.
        app.getSharedPreferences("reminders", Context.MODE_PRIVATE).edit().putString("lastCheck", LocalDate.now().minusDays(1).toString()).commit()
        ReminderReceiver().onReceive(app, Intent())
        assertEquals("Rui: Graduation in 12 days", notifications.allNotifications.single().extras.getString("android.title"))
    }

    @Test fun tipOnlyWithAPage() {
        val built = tipPage
        Store.update { Data(listOf(ana, rui), listOf(lamp)) }
        try {
            tipPage = ""
            launch().use {
                ui.onNodeWithContentDescription("Leave a tip").assertDoesNotExist()
                ui.onNodeWithContentDescription("Settings").performClick()
                ui.onNodeWithText("Load a copy").assertExists()
                ui.onNodeWithText("Leave a tip").assertDoesNotExist()
            }
            tipPage = built.ifEmpty { "https://tips.example/lacinho" }
            launch().use {
                it.screenshot("tip-icon")
                ui.onNodeWithContentDescription("Leave a tip").performClick()
                assertEquals(tipPage, shadowOf(app).nextStartedActivity.dataString)
                ui.onNodeWithContentDescription("Settings").performClick()
                ui.onNodeWithText("Open the tip page").performScrollTo()
                it.screenshot("tip")
                tap("Open the tip page")
                assertEquals(tipPage, shadowOf(app).nextStartedActivity.dataString)
            }
        } finally {
            tipPage = built
        }
    }

    @Test @Config(qualifiers = "+fr-rFR") fun french() =
        speaks("fr", "Anniversaire, ", "Dans 3 jours, 1 idée cadeau", "Ana\u00A0: Anniversaire dans 3 jours", "décembre")

    @Test @Config(qualifiers = "+pt-rPT") fun portuguese() =
        speaks("pt", "Aniversário, faz ", "Daqui a 3 dias, 1 ideia de prenda", "Ana: Aniversário daqui a 3 dias", "dezembro")

    @Test @Config(qualifiers = "+es-rES") fun spanish() =
        speaks("es", "Cumpleaños, ", "En 3 días, 1 idea de regalo", "Ana: Cumpleaños en 3 días", "diciembre")

    /** A phone in German, say, gets one language throughout, dates included. */
    @Test @Config(qualifiers = "+de-rDE") fun otherLanguagesGetEnglish() =
        speaks("de", "Birthday, turns ", "In 3 days, 1 gift idea", "Ana: Birthday in 3 days", "December")

    /** Walks through every screen in one language. */
    private fun speaks(language: String, turning: String, detail: String, reminder: String, december: String) {
        fun text(id: Int) = app.getString(id)
        fun back() = ui.onNodeWithContentDescription(text(R.string.back)).performClick()
        launch().use {
            it.screenshot("$language-welcome")
            Store.update { Data(listOf(ana, rui), listOf(lamp)) }
            ui.onNodeWithText(detail).assertIsDisplayed()
            it.screenshot("$language-timeline")
            Store.update { copy(gifts = gifts + loose) }
            ui.onNodeWithText(text(R.string.not_for_anyone)).performScrollTo()
            ui.onNodeWithText(ideasSaved(app.resources, 5)).performScrollTo().performClick()
            ui.onNodeWithText(text(R.string.select)).performClick()
            ui.onNodeWithText("Reading lamp").performClick()
            it.screenshot("$language-loose-choosing")
            ui.onNodeWithContentDescription(text(R.string.stop_choosing)).performClick()
            back()
            Store.update { withoutGifts(loose.mapTo(mutableSetOf()) { it.id }) }
            ui.onNodeWithText(turning, substring = true).performClick()
            ui.onNodeWithText("Reading lamp").performTouchInput { swipeRight() }
            it.screenshot("$language-person")
            ui.onNodeWithContentDescription(app.getString(R.string.edit_item, "Reading lamp")).performClick()
            it.screenshot("$language-gift-form")
            back()
            ui.onNodeWithText("Reading lamp").performTouchInput { swipeLeft() }
            ui.onNodeWithContentDescription(text(R.string.edit_person)).performClick()
            it.screenshot("$language-person-form")
            ui.onNodeWithContentDescription(text(R.string.month)).performScrollTo().performClick()
            ui.onNodeWithText(december).performScrollTo().performClick()
            back()
            back()
            ui.onNodeWithContentDescription(text(R.string.settings)).performClick()
            it.screenshot("$language-settings")
            ui.onNodeWithText(text(R.string.load_copy)).performScrollTo()
            it.screenshot("$language-settings-end")
            ui.onNodeWithText(text(R.string.calendar_export)).performScrollTo().performClick()
            ui.onNodeWithText(text(R.string.calendar_no_gifts)).assertIsDisplayed()
        }
        val manager = app.getSystemService(NotificationManager::class.java)
        ReminderReceiver().onReceive(app, Intent())
        assertEquals(reminder, shadowOf(manager).allNotifications.single().extras.getString("android.title"))
    }

    /** Mother's Day depends on where you live, not on the language picked for the app. */
    @Test @Config(qualifiers = "+fr", shadows = [PhoneInPortugal::class]) fun theRegionComesFromThePhone() =
        assertEquals(LocalDate.of(2027, 5, 2), Celebration(Occasion.MOTHERS_DAY).next(LocalDate.of(2027, 1, 1)))

    @Implements(LocaleManager::class)
    class PhoneInPortugal {
        @Implementation fun getSystemLocales(): LocaleList = LocaleList.forLanguageTags("pt-PT")
    }

    @Test @Config(qualifiers = "+night") fun darkTheme() {
        Store.update { Data(listOf(ana, rui), listOf(lamp, Gift(personIds = emptySet(), name = "Board game"))) }
        launch().use { it.screenshot("timeline-dark") }
    }

    /** A photo-like picture that went through the same shrinking as a real one. */
    private fun picture(): String {
        val bitmap = Bitmap.createBitmap(900, 600, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFFF2B234.toInt()) }
        val png = java.io.ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return thumbnail(png.toByteArray())
    }
}
