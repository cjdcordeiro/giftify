package io.github.cjdcordeiro.lacinho

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

const val GOOGLE_BACKUP =
    "Your list is a bookmarks file, and Android puts that same file in your phone's Google backup, usually once a day. " +
        "It comes back when you set up a new phone with that backup, or install the app again. Check that backup is turned on."

/** Where tips are left, or empty for no tip section. Set in gradle.properties. */
var tipPage = BuildConfig.TIP_PAGE

@Composable
fun SettingsScreen(back: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val messages = remember { SnackbarHostState() }
    fun say(text: String) = scope.launch { messages.showSnackbar(text) }

    val saveCopy = rememberLauncherForActivityResult(CreateDocument("text/html")) { uri ->
        if (uri != null) say(
            runCatching { context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(Store.data.toBookmarks().encodeToByteArray()) } }
                .fold({ "Copy saved" }, { "The copy couldn't be saved. Try another folder." }),
        )
    }
    val loadCopy = rememberLauncherForActivityResult(OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val result = runCatching {
                val loaded = withContext(Dispatchers.IO) { context.contentResolver.openInputStream(uri)!!.use(::readCopy) }
                require(loaded != Data())
                Store.update { merge(loaded).checkSize() }
                loaded
            }
            say(
                result.fold(
                    { "Loaded ${if (it.people.size == 1) "1 person" else "${it.people.size} people"} and ${ideasSaved(it.gifts.size).lowercase()}" },
                    { if (it is TooBig) "That's more than Lacinho can hold. Nothing was loaded." else "No bookmarks found in that file" },
                ),
            )
        }
    }

    val turnOnLock = rememberOwnerCheck("Turn on the app lock") { Lock.enable(true) }

    Scaffold(topBar = { PageBar(back) }, snackbarHost = { SnackbarHost(messages) }) { insets ->
        Column(
            Modifier.padding(insets).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
            Arrangement.spacedBy(12.dp),
        ) {
            Text("Settings", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
            Row(
                Modifier.fillMaxWidth().padding(top = 12.dp).toggleable(Lock.enabled, role = Role.Switch) { on ->
                    if (!on) Lock.enable(false) else if (Lock.phoneHasLock) turnOnLock() else say("Set a screen lock in your phone's settings first")
                },
                Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
            ) {
                Text("Lock the app", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                Switch(Lock.enabled, null)
            }
            Text(
                "Asks for your phone's screen lock each time you open Lacinho, and hides your list from recent apps and screenshots. " +
                    "Anyone who knows your phone's PIN can still open it.",
                style = MaterialTheme.typography.bodyLarge,
            )

            var daysAhead by remember { mutableIntStateOf(daysAhead(context)) }
            Text(stringResource(R.string.reminders), Modifier.padding(top = 12.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            Choice(
                stringResource(R.string.first_reminder), pluralStringResource(R.plurals.days_before, daysAhead, daysAhead),
                (1..30).map { it to pluralStringResource(R.plurals.days_before, it, it) }, Modifier.fillMaxWidth(),
            ) { daysAhead = it; setDaysAhead(context, it) }
            Text(
                stringResource(if (daysAhead > 3) R.string.reminders_again_3_days else R.string.reminders_again_on_the_day),
                style = MaterialTheme.typography.bodyLarge,
            )

            Text("Google backup", Modifier.padding(top = 12.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            Text(GOOGLE_BACKUP, style = MaterialTheme.typography.bodyLarge)
            Button({ openBackupSettings(context) }, Modifier.fillMaxWidth()) { Text("Open backup settings", Modifier.padding(vertical = 6.dp)) }

            Text("Bookmarks file", Modifier.padding(top = 20.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            Text(
                "Keep your own copy of the same file. Any browser can import it: a folder for each person, a bookmark for each gift. " +
                    "Loading a file adds to your list and removes nothing.",
                style = MaterialTheme.typography.bodyLarge,
            )
            val buttonColors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface)
            OutlinedButton({ saveCopy.launch("lacinho.html") }, Modifier.fillMaxWidth(), colors = buttonColors) { Text("Save a copy", Modifier.padding(vertical = 6.dp)) }
            OutlinedButton({ loadCopy.launch(arrayOf("text/html", "application/octet-stream")) }, Modifier.fillMaxWidth(), colors = buttonColors) { Text("Load a copy", Modifier.padding(vertical = 6.dp)) }

            if (tipPage.isNotEmpty()) {
                Text("Leave a tip", Modifier.padding(top = 20.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                Text(
                    "Lacinho is free, and everything in it works whether you tip or not. If you'd like to thank the person who makes it, " +
                        "you can leave a tip on a web page.",
                    style = MaterialTheme.typography.bodyLarge,
                )
                OutlinedButton({ openWeb(context, tipPage) }, Modifier.fillMaxWidth(), colors = buttonColors) { Text("Open the tip page", Modifier.padding(vertical = 6.dp)) }
            }
        }
    }
}

/** Android has no public shortcut to its backup page, so try the one in Google Play services, then plain settings. */
fun openBackupSettings(context: Context) {
    for (action in listOf("com.google.android.gms.backup.ACTION_BACKUP_SETTINGS", Settings.ACTION_SETTINGS)) {
        if (runCatching { context.startActivity(Intent(action)) }.isSuccess) return
    }
}
