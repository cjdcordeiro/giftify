package io.github.cjdcordeiro.lacinho

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Says what's read and why before Android asks, then lets the user choose who to add. Adding them ends in [done]. */
@Composable
fun ContactsScreen(back: () -> Unit, done: () -> Unit) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    var allowed by remember { mutableStateOf(canReadContacts(context)) }
    var refused by rememberSaveable { mutableStateOf(false) }
    // Access can also be given in the phone's settings.
    LifecycleResumeEffect(Unit) {
        allowed = canReadContacts(context)
        onPauseOrDispose {}
    }
    val ask = rememberLauncherForActivityResult(RequestPermission()) { yes ->
        allowed = yes
        // After a second no, Android stops asking.
        refused = !yes && activity?.shouldShowRequestPermissionRationale(Manifest.permission.READ_CONTACTS) == false
    }

    if (allowed) ContactList(back, done)
    else FormPage(
        stringResource(R.string.contacts_title),
        stringResource(if (refused) R.string.contacts_open_settings else R.string.contacts_allow),
        {
            if (refused) context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
            else ask.launch(Manifest.permission.READ_CONTACTS)
        },
        back,
    ) {
        Text(stringResource(R.string.contacts_why), style = MaterialTheme.typography.bodyLarge)
        if (refused) ErrorText(stringResource(R.string.contacts_refused))
    }
}

@Composable
private fun ContactList(back: () -> Unit, done: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val contacts by produceState<List<PhoneContact>?>(null) {
        value = withContext(Dispatchers.IO) { Store.data.newIn(runCatching { readContacts(context) }.getOrDefault(emptyList())) }
    }
    var chosen by rememberSaveable { mutableStateOf(longArrayOf()) }
    var saving by remember { mutableStateOf(false) }
    var tooMany by remember { mutableStateOf(false) }
    val afterFirst = rememberFirstSteps(done)
    val all = contacts.orEmpty()
    val picked = all.filter { it.id in chosen }

    fun save() {
        if (saving) return
        saving = true
        scope.launch {
            val photos = withContext(Dispatchers.IO) {
                picked.mapNotNull { c -> c.photo?.let { contactPhoto(context, it) }?.let { c.id to it } }.toMap()
            }
            tooMany = runCatching { Store.update { withContacts(picked, photos).checkSize() } }.exceptionOrNull()
                ?.let { if (it is TooBig) true else throw it } ?: false
            if (tooMany) saving = false else afterFirst()
        }
    }

    Scaffold(
        topBar = { PageBar(back) },
        bottomBar = {
            if (all.isNotEmpty()) Button(
                ::save,
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).safeBottom().padding(horizontal = 20.dp, vertical = 12.dp),
                enabled = picked.isNotEmpty(),
            ) {
                Text(
                    if (picked.isEmpty()) stringResource(R.string.contacts_choose) else pluralStringResource(R.plurals.contacts_add, picked.size, picked.size),
                    Modifier.padding(vertical = 6.dp),
                )
            }
        },
    ) { insets ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = insets.calculateTopPadding(), bottom = insets.calculateBottomPadding() + 16.dp),
        ) {
            item {
                Column(Modifier.padding(horizontal = 20.dp), Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.contacts_title), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
                    if (contacts != null) Text(
                        stringResource(if (all.isEmpty()) R.string.contacts_none else R.string.contacts_who),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    if (tooMany) ErrorText(stringResource(R.string.contacts_too_many))
                }
            }
            if (all.size > 1) item {
                val every = picked.size == all.size
                TextButton({ chosen = if (every) longArrayOf() else all.map { it.id }.toLongArray() }, Modifier.padding(horizontal = 8.dp)) {
                    Text(stringResource(if (every) R.string.contacts_select_none else R.string.contacts_select_all))
                }
            }
            items(all, key = { it.id }) { contact ->
                ContactRow(contact, contact.id in chosen) { on -> chosen = if (on) chosen + contact.id else chosen.filter { it != contact.id }.toLongArray() }
            }
        }
    }
}

@Composable
private fun ContactRow(contact: PhoneContact, chosen: Boolean, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().toggleable(chosen, role = Role.Checkbox, onValueChange = onChange).padding(horizontal = 20.dp, vertical = 8.dp),
    Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
) {
    val context = LocalContext.current
    val res = LocalResources.current
    val photo by produceState<String?>(null, contact.photo) {
        value = contact.photo?.let { withContext(Dispatchers.IO) { contactPhoto(context, it) } }
    }
    Avatar(contact.name, photo, 44.dp)
    Column(Modifier.weight(1f)) {
        Text(contact.name, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
        contact.celebrations.forEach { c ->
            val date = c.day!!.atYear(c.year ?: 2000).format(res, if (c.year == null) "d MMM" else "d MMM yyyy") // 2000 has a 29 February
            Text("${c.label(res)}, $date", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    Checkbox(chosen, null)
}
