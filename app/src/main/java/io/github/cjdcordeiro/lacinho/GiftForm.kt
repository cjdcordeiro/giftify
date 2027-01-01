package io.github.cjdcordeiro.lacinho

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

@Composable
fun GiftForm(route: Route.GiftForm, back: () -> Unit) {
    val existing = remember { Store.data.gifts.find { it.id == route.id } }
    val sharedUrl = remember { findUrl(route.shared) }
    var link by rememberSaveable { mutableStateOf(existing?.url ?: sharedUrl.orEmpty()) }
    // Shared text without a link is the idea itself.
    var name by rememberSaveable {
        mutableStateOf(existing?.name ?: route.sharedTitle.ifBlank { if (sharedUrl == null) route.shared else "" }.oneLine())
    }
    var price by rememberSaveable { mutableStateOf(existing?.price.orEmpty()) }
    var image by rememberSaveable { mutableStateOf(existing?.image) }
    var personIds by rememberSaveable { mutableStateOf(existing?.personIds ?: setOfNotNull(route.personId)) }

    var typedName by rememberSaveable { mutableStateOf(existing != null) } // then the page's name must not replace it
    var typedPrice by rememberSaveable { mutableStateOf(existing?.price != null) }
    var readLink by rememberSaveable { mutableStateOf(existing?.url) }
    var reading by remember { mutableStateOf(false) }
    var readFailed by rememberSaveable { mutableStateOf(false) }
    var showProblems by rememberSaveable { mutableStateOf(false) }

    val url = findUrl(link)
    LaunchedEffect(url) {
        readFailed = false
        reading = false
        if (url == null || url == readLink) return@LaunchedEffect
        if (url != sharedUrl) delay(700) // wait for typing to stop
        reading = true
        val page = try {
            fetchPage(url)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) { // a badly nested page can overflow the stack
            null
        }
        if (!typedName) name = (page?.name ?: route.sharedTitle.takeIf { url == sharedUrl && it.isNotBlank() } ?: nameFromUrl(url)).orEmpty().oneLine()
        if (!typedPrice) price = page?.price.orEmpty()
        image = page?.image
        readFailed = page?.name == null
        readLink = url
        reading = false
    }

    fun save() {
        showProblems = true
        if (name.isBlank() || (link.isNotBlank() && url == null)) return
        val people = personIds.filterTo(mutableSetOf()) { Store.data.person(it) != null }
        val gift = Gift(
            existing?.id ?: newId(), people, name.trim(), url, price.trim().ifEmpty { null }, image.takeIf { url != null },
            existing?.boughtOn.orEmpty().filterKeys { it in people },
        )
        Store.update { withGift(gift) }
        back()
    }

    FormPage(if (existing == null) stringResource(R.string.add_a_gift) else stringResource(R.string.edit_gift), stringResource(R.string.save_gift), ::save, back) {
        OutlinedTextField(
            link, { link = it.trim() }, Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.gift_link)) }, singleLine = true,
            isError = showProblems && link.isNotBlank() && url == null,
            supportingText = {
                Text(
                    when {
                        reading -> stringResource(R.string.link_reading)
                        readFailed && name.isNotBlank() -> stringResource(R.string.link_check_name)
                        readFailed -> stringResource(R.string.link_type_name)
                        showProblems && link.isNotBlank() && url == null -> stringResource(R.string.link_invalid)
                        else -> stringResource(R.string.link_help)
                    },
                )
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        )
        if (reading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (!image.isNullOrEmpty() && url != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            GiftPicture(image)
            TextButton({ image = NO_PICTURE }) { Text(stringResource(R.string.remove_picture)) }
        }
        OutlinedTextField(
            name, { name = it.oneLine(); typedName = it.isNotBlank() }, Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.gift_name)) }, isError = showProblems && name.isBlank(), maxLines = 5,
            supportingText = if (showProblems && name.isBlank()) ({ Text(stringResource(R.string.enter_name)) }) else null,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        )
        Column {
            Text(stringResource(R.string.who_for), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            Text(
                if (Store.data.people.isEmpty()) stringResource(R.string.who_for_nobody)
                else stringResource(R.string.who_for_help),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Store.data.people.forEach { p ->
                    val chosen = p.id in personIds
                    FilterChip(
                        chosen, { personIds = if (chosen) personIds - p.id else personIds + p.id },
                        { Text(p.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    )
                }
            }
        }
        OutlinedTextField(
            price, { price = it.take(MAX_TEXT); typedPrice = it.isNotBlank() }, Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.gift_price)) }, singleLine = true,
        )
        if (existing != null) DeleteButton(stringResource(R.string.delete_gift), if (existing.personIds.size > 1) stringResource(R.string.delete_gift_for_all, existing.name) else stringResource(R.string.delete_gift_question, existing.name)) {
            Store.update { withoutGifts(setOf(existing.id)) }
            back()
        }
    }
}

private fun String.oneLine() = take(MAX_TEXT).replace(Regex("""\s*\n\s*"""), " ")
