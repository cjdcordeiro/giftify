package io.github.cjdcordeiro.lacinho

import android.content.Context
import android.content.Intent
import android.net.Uri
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** Where tips are left, or empty to leave tips out of the app. Set in gradle.properties. */
var tipPage = BuildConfig.TIP_PAGE

@Composable
fun SettingsScreen(back: () -> Unit) {
    val context = LocalContext.current
    val res = LocalResources.current
    val scope = rememberCoroutineScope()
    val messages = remember { SnackbarHostState() }
    fun say(text: String) = scope.launch { messages.showSnackbar(text) }

    val saveCopy = rememberFileSaver("text/html", { say(res.getString(if (it) R.string.copy_saved else R.string.copy_failed)) }) { Store.data.toBookmarks() }
    val saveDates = rememberFileSaver("text/calendar", { say(res.getString(if (it) R.string.calendar_saved else R.string.calendar_failed)) }) {
        Store.data.toCalendar(res, LocalDate.now())
    }
    var askingDates by rememberSaveable { mutableStateOf(false) }
    if (askingDates) AlertDialog(
        onDismissRequest = { askingDates = false },
        title = { Text(stringResource(R.string.calendar_no_gifts)) },
        text = { Text(stringResource(R.string.calendar_no_gifts_text)) },
        confirmButton = { TextButton({ askingDates = false; saveDates("lacinho.ics") }) { Text(stringResource(R.string.calendar_confirm)) } },
        dismissButton = { TextButton({ askingDates = false }) { Text(stringResource(R.string.not_now)) } },
    )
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
                    { res.getString(R.string.copy_loaded, res.getQuantityString(R.plurals.people, it.people.size, it.people.size), ideasSaved(res, it.gifts.size).lowercase()) },
                    { if (it is TooBig) res.getString(R.string.copy_too_big) else res.getString(R.string.copy_empty) },
                ),
            )
        }
    }

    val turnOnLock = rememberOwnerCheck(stringResource(R.string.lock_on_prompt)) {
        Lock.enable(true)
        refreshReminders(context)
    }
    val turnOffLock = rememberOwnerCheck(stringResource(R.string.lock_off_prompt)) { Lock.enable(false) }

    Scaffold(topBar = { PageBar(back) }, snackbarHost = { SnackbarHost(messages) }) { insets ->
        Column(
            Modifier.padding(insets).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
            Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.settings), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
            Row(
                Modifier.fillMaxWidth().padding(top = 12.dp).toggleable(Lock.enabled, role = Role.Switch) { on ->
                    when {
                        Lock.phoneHasLock -> if (on) turnOnLock() else turnOffLock()
                        on -> say(res.getString(R.string.lock_needs_phone))
                        else -> Lock.enable(false) // nothing to ask for, and the list is open anyway
                    }
                },
                Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.lock_app), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                Switch(Lock.enabled, null)
            }
            Text(
                stringResource(R.string.lock_text),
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

            Text(stringResource(R.string.google_backup), Modifier.padding(top = 12.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.google_backup_text), style = MaterialTheme.typography.bodyLarge)
            Button({ openBackupSettings(context) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.open_backup), Modifier.padding(vertical = 6.dp)) }

            Text(stringResource(R.string.bookmarks_file), Modifier.padding(top = 20.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            Text(
                stringResource(R.string.bookmarks_text),
                style = MaterialTheme.typography.bodyLarge,
            )
            val buttonColors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface)
            OutlinedButton({ saveCopy("lacinho.html") }, Modifier.fillMaxWidth(), colors = buttonColors) { Text(stringResource(R.string.save_copy), Modifier.padding(vertical = 6.dp)) }
            OutlinedButton({ loadCopy.launch(arrayOf("text/html", "application/octet-stream")) }, Modifier.fillMaxWidth(), colors = buttonColors) { Text(stringResource(R.string.load_copy), Modifier.padding(vertical = 6.dp)) }

            Text(stringResource(R.string.calendar_file), Modifier.padding(top = 20.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.calendar_text, CALENDAR_YEARS), style = MaterialTheme.typography.bodyLarge)
            OutlinedButton(
                { if (Store.data.people.any { it.celebrations.isNotEmpty() }) askingDates = true else say(res.getString(R.string.no_dates)) },
                Modifier.fillMaxWidth(), colors = buttonColors,
            ) { Text(stringResource(R.string.calendar_export), Modifier.padding(vertical = 6.dp)) }

            if (tipPage.isNotEmpty()) {
                Text(stringResource(R.string.tip_title), Modifier.padding(top = 20.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                Text(
                    stringResource(R.string.tip_text),
                    style = MaterialTheme.typography.bodyLarge,
                )
                OutlinedButton({ openWeb(context, tipPage) }, Modifier.fillMaxWidth(), colors = buttonColors) { Text(stringResource(R.string.tip_open), Modifier.padding(vertical = 6.dp)) }
            }

            Text(
                "${stringResource(R.string.app_name)} ${BuildConfig.VERSION_NAME}",
                Modifier.align(Alignment.CenterHorizontally).padding(top = 12.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall,
            )
        }
    }
}

/** Returns what asks where to save a file, with the name to suggest. [content] is read once the place is chosen. */
@Composable
private fun rememberFileSaver(type: String, done: (Boolean) -> Unit, content: () -> String): (String) -> Unit {
    val context = LocalContext.current
    // The app may have locked while the place was chosen. Then the file waits until it's unlocked.
    var target by rememberSaveable { mutableStateOf<Uri?>(null) }
    val choose = rememberLauncherForActivityResult(CreateDocument(type)) { target = it }
    LaunchedEffect(target, Lock.closed) {
        val uri = target
        if (uri == null || Lock.closed) return@LaunchedEffect
        target = null
        done(runCatching { context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(content().encodeToByteArray()) } }.isSuccess)
    }
    return { choose.launch(it) }
}

/** Android has no public shortcut to its backup page, so try the one in Google Play services, then plain settings. */
fun openBackupSettings(context: Context) {
    val google = Intent("com.google.android.gms.backup.ACTION_BACKUP_SETTINGS").setPackage("com.google.android.gms") // no other app may answer
    for (page in listOf(google, Intent(Settings.ACTION_SETTINGS))) {
        if (runCatching { context.startActivity(page) }.isSuccess) return
    }
}
