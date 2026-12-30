package io.github.cjdcordeiro.lacinho

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import java.time.LocalDate

/** A person's dates and gift ideas. With no [id], the ideas that aren't for anyone yet. */
@Composable
fun PersonScreen(id: String?, open: (Route) -> Unit, back: () -> Unit) {
    val data = Store.data
    val person = data.person(id)
    if (id != null && person == null) { // deleted, or an old reminder
        LaunchedEffect(Unit) { back() }
        return
    }
    val today = LocalDate.now()
    val gifts = data.giftsFor(id)
    val context = LocalContext.current

    Scaffold(
        topBar = { PageBar(back) { if (id != null) IconAction(R.drawable.ic_edit, "Edit person") { open(Route.PersonForm(id)) } } },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                { open(Route.GiftForm(personId = id)) },
                containerColor = MaterialTheme.colorScheme.onBackground,
                contentColor = MaterialTheme.colorScheme.background,
            ) {
                Icon(painterResource(R.drawable.ic_add), null)
                Text("Add gift", Modifier.padding(start = 8.dp))
            }
        },
    ) { insets ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = insets.calculateTopPadding(), bottom = insets.calculateBottomPadding() + 96.dp),
        ) {
            item {
                Row(Modifier.padding(horizontal = 20.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                    if (person != null) Avatar(person.name, person.photo, 88.dp)
                    Column {
                        Text(person?.name ?: "Not for anyone yet", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
                        person?.celebrations?.firstNotNullOfOrNull { it.age(today) }?.let {
                            Text(if (it == 1) "1 year old" else "$it years old", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            if (person != null) {
                val dates = person.celebrations.map { it to it.next(today) }.sortedBy { it.second ?: LocalDate.MAX }
                item { SectionTitle("Celebrations") }
                items(dates) { (celebration, date) ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp).semantics(mergeDescendants = true) {}) {
                        Text(date?.format("d MMM").orEmpty(), Modifier.width(72.dp), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                        Text(celebration.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        Text(date?.let { countdown(today, it) }.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            item {
                SectionTitle("Gift ideas")
                Text(
                    if (gifts.isEmpty()) "Nothing saved yet. Add an idea here, or share a product page from your browser to Lacinho."
                    else "Tap a gift to find it in shops.",
                    Modifier.padding(horizontal = 20.dp).padding(bottom = 8.dp),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            items(gifts, key = { it.id }) { gift ->
                val others = data.people.filter { it.id != id && it.id in gift.personIds }.joinToString { it.name }
                GiftRow(gift, others, { openWeb(context, searchUrl(gift.name)) }, { openWeb(context, gift.url!!) }) { open(Route.GiftForm(id = gift.id)) }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) = Text(
    text,
    Modifier.padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 6.dp).semantics { heading() },
    style = MaterialTheme.typography.titleLarge,
)

@Composable
private fun GiftRow(gift: Gift, others: String, onSearch: () -> Unit, onOpenLink: () -> Unit, onEdit: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(onClickLabel = "Search shops", onClick = onSearch).padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    GiftPicture(gift.image)
    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
        Text(gift.name, style = MaterialTheme.typography.titleMedium)
        gift.price?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.secondary) }
        gift.url?.let { Text(it.toUri().host.orEmpty().removePrefix("www."), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        if (others.isNotEmpty()) Text("Also for $others", maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
    }
    if (gift.url != null) IconAction(R.drawable.ic_open, "Open saved page for ${gift.name}", onOpenLink)
    IconAction(R.drawable.ic_edit, "Edit ${gift.name}", onEdit)
}

@Composable
fun GiftPicture(image: String?) {
    val picture = rememberPicture(image)
    Box(
        Modifier.size(64.dp).clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        if (picture != null) Image(picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Icon(painterResource(R.drawable.ic_gift), null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
    }
}
