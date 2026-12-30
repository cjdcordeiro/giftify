package io.github.cjdcordeiro.lacinho

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

const val GOOGLE_BACKUP =
    "Android saves Lacinho's list in your phone's Google backup, usually once a day. " +
        "It comes back when you set up a new phone with that backup, or install the app again. Check that backup is turned on."

@Composable
fun BackupScreen(back: () -> Unit) {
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

    Scaffold(topBar = { PageBar(back) }, snackbarHost = { SnackbarHost(messages) }) { insets ->
        Column(
            Modifier.padding(insets).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
            Arrangement.spacedBy(12.dp),
        ) {
            Text("Backup", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
            Text("Google backup", Modifier.padding(top = 12.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            Text(GOOGLE_BACKUP, style = MaterialTheme.typography.bodyLarge)
            Button({ openBackupSettings(context) }, Modifier.fillMaxWidth()) { Text("Open backup settings", Modifier.padding(vertical = 6.dp)) }

            Text("Bookmarks file", Modifier.padding(top = 20.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            Text(
                "Save your list as a file that any browser can import: a folder for each person, a bookmark for each gift. " +
                    "Loading a file adds to your list and removes nothing.",
                style = MaterialTheme.typography.bodyLarge,
            )
            val buttonColors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface)
            OutlinedButton({ saveCopy.launch("lacinho.html") }, Modifier.fillMaxWidth(), colors = buttonColors) { Text("Save a copy", Modifier.padding(vertical = 6.dp)) }
            OutlinedButton({ loadCopy.launch(arrayOf("text/html", "application/octet-stream")) }, Modifier.fillMaxWidth(), colors = buttonColors) { Text("Load a copy", Modifier.padding(vertical = 6.dp)) }
        }
    }
}

/** Android has no public shortcut to its backup page, so try the one in Google Play services, then plain settings. */
fun openBackupSettings(context: Context) {
    for (action in listOf("com.google.android.gms.backup.ACTION_BACKUP_SETTINGS", Settings.ACTION_SETTINGS)) {
        if (runCatching { context.startActivity(Intent(action)) }.isSuccess) return
    }
}
