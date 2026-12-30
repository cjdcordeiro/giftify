package io.github.cjdcordeiro.lacinho

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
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
    var personId by rememberSaveable { mutableStateOf(if (existing != null) existing.personId else route.personId) }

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
        val gift = Gift(existing?.id ?: newId(), personId, name.trim(), url, price.trim().ifEmpty { null }, image.takeIf { url != null })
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
        Choice(
            "Who is it for?", Store.data.person(personId)?.name ?: NOBODY,
            listOf(null to NOBODY) + Store.data.people.map { it.id to it.name }, Modifier.fillMaxWidth(),
        ) { personId = it }
        if (Store.data.people.isEmpty()) Text(
            "You can save this now and choose someone after you've added them.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            price, { price = it.take(MAX_TEXT); typedPrice = it.isNotBlank() }, Modifier.fillMaxWidth(),
            label = { Text("Price (optional)") }, singleLine = true,
        )
        if (existing != null) DeleteButton("Delete gift", "Delete ${existing.name}?") {
            Store.update { withoutGift(existing.id) }
            back()
        }
    }
}

private const val NOBODY = "Not decided yet"

private fun String.oneLine() = take(MAX_TEXT).replace(Regex("""\s*\n\s*"""), " ")
