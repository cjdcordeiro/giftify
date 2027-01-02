package io.github.cjdcordeiro.lacinho

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager.LayoutParams.FLAG_SECURE
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import java.io.Serializable

class MainActivity : ComponentActivity() {
    /** A screen asked for from outside: a shared link, a tapped reminder or a shortcut on the app's icon. */
    private var requested by mutableStateOf<Route?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) requested = routeFor(intent)
        setContent {
            // Keeps the list out of recent apps and screenshots.
            val secret = Lock.enabled
            SideEffect { window.setFlags(if (secret) FLAG_SECURE else 0, FLAG_SECURE) }
            val kept = rememberSaveableStateHolder() // what was being typed, for after unlocking
            LacinhoTheme {
                if (Lock.closed) LockScreen() else kept.SaveableStateProvider("app") { LacinhoApp(requested) { requested = null } }
            }
        }
    }

    /** When a photo or file picker was opened. Coming back from one soon doesn't need unlocking. */
    private var pickingSince: Long? = null
    private var away = false

    @Deprecated("Everything that returns an answer still passes through here")
    @Suppress("DEPRECATION")
    override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
        if (requestCode >= 0) pickingSince = SystemClock.elapsedRealtime()
        super.startActivityForResult(intent, requestCode, options)
    }

    @Deprecated("Everything that returns an answer still passes through here")
    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        pickingSince = null // an answer can come without this screen ever having stopped
        super.onActivityResult(requestCode, resultCode, data)
    }

    override fun onStop() {
        super.onStop()
        away = true
        if (pickingSince == null && !isChangingConfigurations) Lock.close()
    }

    override fun onResume() {
        super.onResume()
        away = false
    }

    override fun onStart() {
        super.onStart()
        pickingSince?.let { if (SystemClock.elapsedRealtime() - it > 60_000) Lock.close() }
        pickingSince = null
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (away) Lock.close() // opened again from outside, so not back from a picker
        requested = routeFor(intent)
    }

    private fun routeFor(intent: Intent): Route? = when {
        // Reopening from recents replays the old intent.
        intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0 -> null
        intent.action == Intent.ACTION_SEND -> Route.GiftForm(
            shared = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString().orEmpty().take(MAX_URL + 1_000),
            sharedTitle = intent.getStringExtra(Intent.EXTRA_SUBJECT).orEmpty().take(MAX_TEXT),
        )
        intent.action == ACTION_ADD_PERSON -> Route.PersonForm()
        intent.action == ACTION_ADD_GIFT -> Route.GiftForm(key = "shortcut") // the same one when asked for twice
        else -> intent.getStringExtra(EXTRA_PERSON)?.let { Route.Person(it) }
    }
}

sealed interface Route : Serializable {
    data object Timeline : Route {
        private fun readResolve(): Any = Timeline
    }
    data class Person(val id: String?) : Route // null: ideas that aren't for anyone yet
    data class PersonForm(val id: String? = null) : Route
    data class GiftForm(
        val id: String? = null,
        val personId: String? = null,
        val shared: String = "",
        val sharedTitle: String = "",
        private val key: String = newId(), // keeps two shares in a row apart
    ) : Route
    data object Contacts : Route {
        private fun readResolve(): Any = Contacts
    }
    data object Settings : Route {
        private fun readResolve(): Any = Settings
    }
}

@Composable
fun LacinhoApp(requested: Route?, onRequestHandled: () -> Unit) {
    var stack by rememberSaveable { mutableStateOf(arrayListOf<Route>(Route.Timeline)) }
    val states = rememberSaveableStateHolder()
    fun open(route: Route) { stack = ArrayList(stack + route) }
    fun back() {
        states.removeState(stack.last().toString())
        stack = ArrayList(stack.dropLast(1))
    }
    fun home() {
        while (stack.size > 1) back()
    }

    LaunchedEffect(requested) {
        if (requested != null) {
            stack = ArrayList(stack - requested + requested) // one that's already open comes to the front as it was left
            onRequestHandled()
        }
    }
    BackHandler(enabled = stack.size > 1, onBack = ::back)

    val route = stack.last()
    states.SaveableStateProvider(route.toString()) {
        when (route) {
            Route.Timeline -> TimelineScreen(::open)
            is Route.Person -> PersonScreen(route.id, ::open, ::back)
            is Route.PersonForm -> PersonForm(route.id, ::open, ::back)
            is Route.GiftForm -> GiftForm(route, ::back)
            Route.Contacts -> ContactsScreen(::back, done = ::home)
            Route.Settings -> SettingsScreen(::back)
        }
    }
}
