package io.github.cjdcordeiro.lacinho

import android.Manifest
import android.content.Context
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.Serializable
import java.time.Month
import java.time.MonthDay
import java.time.Year
import java.time.format.TextStyle
import java.util.Locale

/** A celebration as it's being typed. */
private data class Draft(
    val occasion: Occasion, val day: String = "", val month: Int? = null, val year: String = "", val name: String = "",
) : Serializable {
    constructor(c: Celebration) : this(c.occasion, c.day?.dayOfMonth?.toString().orEmpty(), c.day?.monthValue, c.year?.toString().orEmpty(), c.name.orEmpty())

    /** What to fix, or null when it's complete. */
    fun problem(): String? {
        if (!occasion.asksDate) return null
        if (occasion == Occasion.OTHER && name.isBlank()) return "Name this celebration"
        if (month == null || monthDay() == null) return "Enter a valid day and month"
        if (year.isNotEmpty() && year.toIntOrNull() !in 1900..Year.now().value) return "Enter a birth year from 1900, or leave it empty"
        return null
    }

    private fun monthDay() = runCatching { MonthDay.of(month!!, day.toInt()) }.getOrNull()

    fun toCelebration() =
        if (occasion.asksDate) Celebration(occasion, monthDay(), year.toIntOrNull(), name.trim().ifEmpty { null }) else Celebration(occasion)
}

@Composable
fun PersonForm(id: String?, back: () -> Unit) {
    val existing = remember { Store.data.person(id) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by rememberSaveable { mutableStateOf(existing?.name.orEmpty()) }
    var photo by rememberSaveable { mutableStateOf(existing?.photo) }
    var photoFailed by remember { mutableStateOf(false) }
    var drafts by rememberSaveable { mutableStateOf(ArrayList(existing?.celebrations.orEmpty().map(::Draft))) }
    var showProblems by rememberSaveable { mutableStateOf(false) }
    var proposeBackup by rememberSaveable { mutableStateOf(false) }

    val pickPhoto = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val picked = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openInputStream(uri)!!.use { thumbnail(it.readBytes()) } }.getOrNull()
            }
            photoFailed = picked == null
            if (picked != null) photo = picked
        }
    }
    val askToNotify = rememberLauncherForActivityResult(RequestPermission()) { back() }
    fun finish() {
        if (Build.VERSION.SDK_INT >= 33 && !canNotify(context)) askToNotify.launch(Manifest.permission.POST_NOTIFICATIONS) else back()
    }

    fun save() {
        showProblems = true
        if (name.isBlank() || drafts.isEmpty() || drafts.any { it.problem() != null }) return
        val person = Person(existing?.id ?: newId(), name.trim(), drafts.map { it.toCelebration() }, photo)
        Store.update { withPerson(person) }
        val prefs = context.getSharedPreferences("app", Context.MODE_PRIVATE)
        when {
            existing != null -> back()
            prefs.getBoolean("backupProposed", false) -> finish()
            else -> {
                prefs.edit().putBoolean("backupProposed", true).apply()
                proposeBackup = true
            }
        }
    }

    // Once saved, the form is only a backdrop for the questions that follow the first person.
    FormPage(if (existing == null) "Add a person" else "Edit person", "Save person", { if (!proposeBackup) save() }, back) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar(name, photo, 72.dp)
            Column {
                TextButton({ pickPhoto.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }) {
                    Text(if (photo == null) "Add photo (optional)" else "Change photo")
                }
                if (photo != null) TextButton({ photo = null }) { Text("Remove photo") }
            }
        }
        if (photoFailed) ErrorText("That photo couldn't be read. Try another one.")
        OutlinedTextField(
            name, { name = it.replace("\n", "") }, Modifier.fillMaxWidth(),
            label = { Text("Name") }, singleLine = true, isError = showProblems && name.isBlank(),
            supportingText = if (showProblems && name.isBlank()) ({ Text("Enter a name") }) else null,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
        )
        Text("When do you give them gifts?", style = MaterialTheme.typography.titleLarge)
        if (showProblems && drafts.isEmpty()) ErrorText("Choose at least one celebration")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Occasion.entries.forEach { occasion ->
                val chosen = drafts.any { it.occasion == occasion }
                FilterChip(
                    selected = chosen,
                    onClick = {
                        // "Other" can be added many times, so its rows are removed one by one.
                        drafts = ArrayList(if (chosen && occasion != Occasion.OTHER) drafts.filter { it.occasion != occasion } else drafts + Draft(occasion))
                    },
                    label = { Text(occasion.label) },
                )
            }
        }
        drafts.forEachIndexed { i, draft ->
            if (draft.occasion.asksDate) DateFields(
                draft, showProblems,
                onChange = { new -> drafts = ArrayList(drafts.mapIndexed { j, d -> if (j == i) new else d }) },
                onRemove = { drafts = ArrayList(drafts.filterIndexed { j, _ -> j != i }) },
            )
        }
        if (existing != null) DeleteButton("Delete person", "Delete ${existing.name} and their gift ideas?") {
            Store.update { withoutPerson(existing.id) }
            back()
        }
    }

    if (proposeBackup) AlertDialog(
        onDismissRequest = ::finish,
        title = { Text("Keep your list safe") },
        text = { Text(GOOGLE_BACKUP) },
        confirmButton = { TextButton({ openBackupSettings(context); finish() }) { Text("Open backup settings") } },
        dismissButton = { TextButton(::finish) { Text("Not now") } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateFields(draft: Draft, showProblem: Boolean, onChange: (Draft) -> Unit, onRemove: () -> Unit) = Column(
    verticalArrangement = Arrangement.spacedBy(8.dp),
) {
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Text(if (draft.occasion == Occasion.OTHER) "Other celebration" else draft.occasion.label, style = MaterialTheme.typography.titleMedium)
        IconAction(R.drawable.ic_close, "Remove ${draft.occasion.label}", onRemove)
    }
    if (draft.occasion == Occasion.OTHER) OutlinedTextField(
        draft.name, { onChange(draft.copy(name = it)) }, Modifier.fillMaxWidth(),
        label = { Text("Celebration name") }, singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
    )
    val number = KeyboardOptions(keyboardType = KeyboardType.Number)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            draft.day, { onChange(draft.copy(day = it.filter(Char::isDigit).take(2))) }, Modifier.width(76.dp),
            label = { Text("Day") }, singleLine = true, keyboardOptions = number,
        )
        var open by remember { mutableStateOf(false) }
        ExposedDropdownMenuBox(open, { open = it }, Modifier.weight(1f)) {
            OutlinedTextField(
                draft.month?.let(::monthName).orEmpty(), {}, Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
                readOnly = true, label = { Text("Month") }, singleLine = true,
            )
            ExposedDropdownMenu(open, { open = false }) {
                (1..12).forEach { m -> DropdownMenuItem({ Text(monthName(m)) }, { open = false; onChange(draft.copy(month = m)) }) }
            }
        }
        if (draft.occasion == Occasion.BIRTHDAY) OutlinedTextField(
            draft.year, { onChange(draft.copy(year = it.filter(Char::isDigit).take(4))) }, Modifier.width(112.dp),
            label = { Text("Year") }, placeholder = { Text("Optional") }, singleLine = true, keyboardOptions = number,
        )
    }
    if (draft.occasion == Occasion.BIRTHDAY) Text(
        "The year is optional. Add it to see their age.",
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (showProblem) draft.problem()?.let { ErrorText(it) }
}

private fun monthName(month: Int) = Month.of(month).getDisplayName(TextStyle.FULL, Locale.ENGLISH)
