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
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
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
    val res = LocalResources.current

    Scaffold(
        topBar = { PageBar(back) { if (id != null) IconAction(R.drawable.ic_edit, stringResource(R.string.edit_person)) { open(Route.PersonForm(id)) } } },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                { open(Route.GiftForm(personId = id)) },
                containerColor = MaterialTheme.colorScheme.onBackground,
                contentColor = MaterialTheme.colorScheme.background,
            ) {
                Icon(painterResource(R.drawable.ic_add), null)
                Text(stringResource(R.string.add_gift), Modifier.padding(start = 8.dp))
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
                        Text(person?.name ?: stringResource(R.string.not_for_anyone), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
                        person?.celebrations?.firstNotNullOfOrNull { it.age(today) }?.let {
                            Text(pluralStringResource(R.plurals.years_old, it, it), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            if (person != null) {
                val dates = person.celebrations.map { it to it.next(today) }.sortedBy { it.second ?: LocalDate.MAX }
                item { SectionTitle(stringResource(R.string.celebrations)) }
                items(dates) { (celebration, date) ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp).semantics(mergeDescendants = true) {}) {
                        Text(date?.format(res, "d MMM").orEmpty(), Modifier.width(72.dp), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                        Text(celebration.label(res), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        Text(date?.let { countdown(res, today, it) }.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            item {
                SectionTitle(stringResource(R.string.gift_ideas_title))
                Text(
                    if (gifts.isEmpty()) stringResource(R.string.gifts_empty)
                    else if (id == null) stringResource(R.string.gifts_help_loose)
                    else stringResource(R.string.gifts_help),
                    Modifier.padding(horizontal = 20.dp).padding(bottom = 8.dp),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            // Ideas first, then what's bought for this person. Swiping moves a gift between the two.
            val (bought, ideas) = gifts.partition { id in it.boughtOn }
            for (group in listOf(ideas, bought)) {
                if (group.isNotEmpty() && group === bought) item { SectionTitle(stringResource(R.string.bought_title)) }
                items(group, key = { it.id }) { gift ->
                    val others = data.people.filter { it.id != id && it.id in gift.personIds }.joinToString { it.name }
                    val row = @Composable { modifier: Modifier ->
                        GiftRow(gift, others, gift.boughtOn[id], { openWeb(context, searchUrl(gift.name)) }, { openWeb(context, gift.url!!) }, modifier) {
                            open(Route.GiftForm(id = gift.id))
                        }
                    }
                    if (id == null) row(Modifier) else Swipeable(isBought = group === bought, Modifier.animateItem(), row) {
                        Store.update {
                            withGift(gift.copy(boughtOn = if (id in gift.boughtOn) gift.boughtOn - id else gift.boughtOn + (id to today)))
                        }
                    }
                }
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

/** Swiping either way marks a gift as bought, or takes that back. Screen readers get the same as an action. */
@Composable
private fun Swipeable(isBought: Boolean, modifier: Modifier, row: @Composable (Modifier) -> Unit, onSwipe: () -> Unit) = key(isBought) {
    val state = rememberSwipeToDismissBoxState()
    SwipeToDismissBox(
        state,
        backgroundContent = {
            Row(
                Modifier.fillMaxSize().background(MaterialTheme.colorScheme.secondaryContainer).padding(horizontal = 24.dp).clearAndSetSemantics {},
                if (state.dismissDirection == SwipeToDismissBoxValue.EndToStart) Arrangement.End else Arrangement.Start, Alignment.CenterVertically,
            ) {
                Icon(painterResource(if (isBought) R.drawable.ic_close else R.drawable.ic_check), null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                Text(if (isBought) stringResource(R.string.not_bought) else stringResource(R.string.bought), Modifier.padding(start = 8.dp), MaterialTheme.colorScheme.onSecondaryContainer, style = MaterialTheme.typography.titleMedium)
            }
        },
        modifier,
        onDismiss = { onSwipe() },
    ) {
        val action = CustomAccessibilityAction(if (isBought) stringResource(R.string.mark_not_bought) else stringResource(R.string.mark_bought)) { onSwipe(); true }
        row(Modifier.background(MaterialTheme.colorScheme.background).semantics { customActions = listOf(action) })
    }
}

@Composable
private fun GiftRow(
    gift: Gift, others: String, boughtOn: LocalDate?,
    onSearch: () -> Unit, onOpenLink: () -> Unit, modifier: Modifier, onEdit: () -> Unit,
) = Row(
    modifier.fillMaxWidth().clickable(onClickLabel = stringResource(R.string.search_shops), onClick = onSearch).padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    GiftPicture(gift.image)
    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
        Text(gift.name, style = MaterialTheme.typography.titleMedium)
        gift.price?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.secondary) }
        gift.url?.let { Text(it.toUri().host.orEmpty().removePrefix("www."), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        if (boughtOn != null) Text(stringResource(R.string.bought_on, boughtOn.format(LocalResources.current, "d MMM yyyy")), style = MaterialTheme.typography.bodyMedium)
        if (others.isNotEmpty()) Text(stringResource(R.string.also_for, others), maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
    }
    if (gift.url != null) IconAction(R.drawable.ic_open, stringResource(R.string.open_page_for, gift.name), onOpenLink)
    IconAction(R.drawable.ic_edit, stringResource(R.string.edit_item, gift.name), onEdit)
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
