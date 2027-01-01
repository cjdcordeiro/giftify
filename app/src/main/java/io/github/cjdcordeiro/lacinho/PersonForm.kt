package io.github.cjdcordeiro.lacinho

import android.Manifest
import android.content.Context
import android.content.res.Resources
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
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

/** A celebration as it's being typed. */
private data class Draft(
    val occasion: Occasion, val day: String = "", val month: Int? = null, val year: String = "", val name: String = "",
) : Serializable {
    constructor(c: Celebration) : this(c.occasion, c.day?.dayOfMonth?.toString().orEmpty(), c.day?.monthValue, c.year?.toString().orEmpty(), c.name.orEmpty())

    /** What to fix, or null when it's complete. */
    @StringRes fun problem(): Int? {
        if (!occasion.asksDate) return null
        if (occasion == Occasion.OTHER && name.isBlank()) return R.string.problem_name
        if (month == null || monthDay() == null) return R.string.problem_date
        if (year.isNotEmpty() && year.toIntOrNull() !in 1900..Year.now().value) return R.string.problem_year
        return null
    }

    private fun monthDay() = runCatching { MonthDay.of(month!!, day.toInt()) }.getOrNull()

    fun toCelebration() =
        if (occasion.asksDate) Celebration(occasion, monthDay(), year.toIntOrNull(), name.trim().ifEmpty { null }) else Celebration(occasion)
}

@Composable
fun PersonForm(id: String?, open: (Route) -> Unit, back: () -> Unit) {
    val existing = remember { Store.data.person(id) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by rememberSaveable { mutableStateOf(existing?.name.orEmpty()) }
    var photo by rememberSaveable { mutableStateOf(existing?.photo) }
    var photoFailed by remember { mutableStateOf(false) }
    var drafts by rememberSaveable { mutableStateOf(ArrayList(existing?.celebrations.orEmpty().map(::Draft))) }
    var showProblems by rememberSaveable { mutableStateOf(false) }
    var saved by rememberSaveable { mutableStateOf(false) }

    val pickPhoto = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val picked = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openInputStream(uri)!!.use { thumbnail(it.readBytes()) } }.getOrNull()
            }
            photoFailed = picked == null
            if (picked != null) photo = picked
        }
    }
    val afterFirst = rememberFirstSteps(back)

    fun save() {
        showProblems = true
        if (name.isBlank() || drafts.isEmpty() || drafts.any { it.problem() != null }) return
        val person = Person(existing?.id ?: newId(), name.trim(), drafts.map { it.toCelebration() }, photo)
        Store.update { withPerson(person) }
        saved = true
        if (existing == null) afterFirst() else back()
    }

    // Once saved, the form is only a backdrop for the questions that follow the first person.
    FormPage(if (existing == null) stringResource(R.string.add_a_person) else stringResource(R.string.edit_person), stringResource(R.string.save_person), { if (!saved) save() }, back) {
        if (existing == null) OutlinedButton({ open(Route.Contacts) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.contacts_action)) }
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar(name, photo, 72.dp)
            Column {
                TextButton({ pickPhoto.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }) {
                    Text(if (photo == null) stringResource(R.string.add_photo) else stringResource(R.string.change_photo))
                }
                if (photo != null) TextButton({ photo = null }) { Text(stringResource(R.string.remove_photo)) }
            }
        }
        if (photoFailed) ErrorText(stringResource(R.string.photo_failed))
        OutlinedTextField(
            name, { name = it.replace("\n", "").take(MAX_TEXT) }, Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.person_name)) }, singleLine = true, isError = showProblems && name.isBlank(),
            supportingText = if (showProblems && name.isBlank()) ({ Text(stringResource(R.string.enter_name)) }) else null,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
        )
        Text(stringResource(R.string.when_gifts), style = MaterialTheme.typography.titleLarge)
        if (showProblems && drafts.isEmpty()) ErrorText(stringResource(R.string.choose_celebration))
        // Above the choices, so picking "Birthday" visibly asks for the day.
        drafts.forEachIndexed { i, draft ->
            if (draft.occasion.asksDate) DateFields(
                draft, showProblems,
                onChange = { new -> drafts = ArrayList(drafts.mapIndexed { j, d -> if (j == i) new else d }) },
                onRemove = { drafts = ArrayList(drafts.filterIndexed { j, _ -> j != i }) },
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Occasion.entries.forEach { occasion ->
                val chosen = drafts.any { it.occasion == occasion }
                FilterChip(
                    selected = chosen,
                    onClick = {
                        // "Other" can be added many times, so its rows are removed one by one.
                        drafts = ArrayList(if (chosen && occasion != Occasion.OTHER) drafts.filter { it.occasion != occasion } else drafts + Draft(occasion))
                    },
                    label = { Text(stringResource(occasion.label)) },
                )
            }
        }
        if (existing != null) DeleteButton(stringResource(R.string.delete_person), stringResource(R.string.delete_person_question, existing.name)) {
            Store.update { withoutPerson(existing.id) }
            back()
        }
    }
}

/** What to run after adding people. It offers a backup after the first ones, asks to send reminders, then goes [back]. */
@Composable
fun rememberFirstSteps(back: () -> Unit): () -> Unit {
    val context = LocalContext.current
    var proposeBackup by rememberSaveable { mutableStateOf(false) }
    val askToNotify = rememberLauncherForActivityResult(RequestPermission()) { back() }
    fun finish() {
        if (Build.VERSION.SDK_INT >= 33 && !canNotify(context)) askToNotify.launch(Manifest.permission.POST_NOTIFICATIONS) else back()
    }
    if (proposeBackup) AlertDialog(
        onDismissRequest = ::finish,
        title = { Text(stringResource(R.string.backup_title)) },
        text = { Text(stringResource(R.string.google_backup_text)) },
        confirmButton = { TextButton({ openBackupSettings(context); finish() }) { Text(stringResource(R.string.open_backup)) } },
        dismissButton = { TextButton(::finish) { Text(stringResource(R.string.not_now)) } },
    )
    return {
        val prefs = context.getSharedPreferences("app", Context.MODE_PRIVATE)
        if (prefs.getBoolean("backupProposed", false)) finish()
        else {
            prefs.edit().putBoolean("backupProposed", true).apply()
            proposeBackup = true
        }
    }
}

@Composable
private fun DateFields(draft: Draft, showProblem: Boolean, onChange: (Draft) -> Unit, onRemove: () -> Unit) = Column(
    verticalArrangement = Arrangement.spacedBy(8.dp),
) {
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Text(if (draft.occasion == Occasion.OTHER) stringResource(R.string.other_celebration) else stringResource(draft.occasion.label), style = MaterialTheme.typography.titleMedium)
        IconAction(R.drawable.ic_close, stringResource(R.string.remove_item, stringResource(draft.occasion.label)), onRemove)
    }
    if (draft.occasion == Occasion.OTHER) OutlinedTextField(
        draft.name, { onChange(draft.copy(name = it.take(MAX_TEXT))) }, Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.celebration_name)) }, singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
    )
    val res = LocalResources.current
    val number = KeyboardOptions(keyboardType = KeyboardType.Number)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            draft.day, { onChange(draft.copy(day = it.filter(Char::isDigit).take(2))) }, Modifier.width(76.dp),
            label = { Text(stringResource(R.string.day)) }, singleLine = true, keyboardOptions = number,
        )
        Choice(
            stringResource(R.string.month), draft.month?.let { monthName(res, it) }.orEmpty(), (1..12).map { it to monthName(res, it) }, Modifier.weight(1f),
        ) { onChange(draft.copy(month = it)) }
        if (draft.occasion == Occasion.BIRTHDAY) OutlinedTextField(
            draft.year, { onChange(draft.copy(year = it.filter(Char::isDigit).take(4))) }, Modifier.width(112.dp),
            label = { Text(stringResource(R.string.year)) }, placeholder = { Text(stringResource(R.string.optional)) }, singleLine = true, keyboardOptions = number,
        )
    }
    if (draft.occasion == Occasion.BIRTHDAY) Text(
        stringResource(R.string.year_help),
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (showProblem) draft.problem()?.let { ErrorText(stringResource(it)) }
}

private fun monthName(res: Resources, month: Int) = Month.of(month).getDisplayName(TextStyle.FULL, language(res))
