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

    FormPage(if (existing == null) "Add a gift" else "Edit gift", "Save gift", ::save, back) {
        OutlinedTextField(
            link, { link = it.trim() }, Modifier.fillMaxWidth(),
            label = { Text("Link (optional)") }, singleLine = true,
            isError = showProblems && link.isNotBlank() && url == null,
            supportingText = {
                Text(
                    when {
                        reading -> "Reading the page"
                        readFailed && name.isNotBlank() -> "This page didn't share its details. Check the name."
                        readFailed -> "This page didn't share its details. Type the name yourself."
                        showProblems && link.isNotBlank() && url == null -> "Enter a web address, or leave it empty"
                        else -> "The name, picture and price are filled in from the page."
                    },
                )
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        )
        if (reading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (image != null && url != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            GiftPicture(image)
            TextButton({ image = null }) { Text("Remove picture") }
        }
        OutlinedTextField(
            name, { name = it.oneLine(); typedName = it.isNotBlank() }, Modifier.fillMaxWidth(),
            label = { Text("Gift name") }, isError = showProblems && name.isBlank(), maxLines = 5,
            supportingText = if (showProblems && name.isBlank()) ({ Text("Enter a name") }) else null,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        )
        Column {
            Text("Who is it for?", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            Text(
                if (Store.data.people.isEmpty()) "You can save this now and choose someone after you've added them."
                else "Choose one person or more, or nobody yet.",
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
            label = { Text("Price (optional)") }, singleLine = true,
        )
        if (existing != null) DeleteButton("Delete gift", if (existing.personIds.size > 1) "Delete ${existing.name} for everyone?" else "Delete ${existing.name}?") {
            Store.update { withoutGift(existing.id) }
            back()
        }
    }
}

private fun String.oneLine() = take(MAX_TEXT).replace(Regex("""\s*\n\s*"""), " ")
