package io.github.cjdcordeiro.lacinho

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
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

    LaunchedEffect(id) { findPictures(gifts) }

    // Only for ideas that aren't for anyone yet: the ones chosen to change together. Null when not choosing.
    var chosen by rememberSaveable { mutableStateOf<Set<String>?>(null) }
    val picked = gifts.mapNotNullTo(LinkedHashSet()) { g -> g.id.takeIf { it in chosen.orEmpty() } }
    val choosing = chosen != null
    BackHandler(choosing) { chosen = null }
    fun toggle(gift: Gift) { chosen = if (gift.id in picked) picked - gift.id else picked + gift.id }
    fun done() {
        chosen = null
        if (Store.data.giftsFor(id).isEmpty()) back()
    }

    Scaffold(
        topBar = {
            if (choosing) ChoosingBar(picked.size, every = picked.size == gifts.size, { chosen = null }) { all -> chosen = if (all) gifts.mapTo(LinkedHashSet()) { it.id } else emptySet() }
            else PageBar(back) {
                if (id != null) IconAction(R.drawable.ic_edit, stringResource(R.string.edit_person)) { open(Route.PersonForm(id)) }
                else if (gifts.isNotEmpty()) TextButton({ chosen = emptySet() }) { Text(stringResource(R.string.select)) }
            }
        },
        bottomBar = { if (choosing) ChosenActions(picked, { open(Route.PersonForm()) }, ::done) },
        floatingActionButton = {
            if (!choosing) ExtendedFloatingActionButton(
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
                        Text(date?.format(res, "d MMM").orEmpty(), Modifier.width(80.dp), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                        Text(celebration.label(res), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        Text(date?.let { countdown(res, today, it) }.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            item {
                SectionTitle(stringResource(R.string.gift_ideas_title))
                Text(
                    if (gifts.isEmpty()) stringResource(R.string.gifts_empty)
                    else if (choosing) stringResource(R.string.gifts_help_choosing)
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
                    if (choosing) {
                        ChoosableGift(gift, gift.id in picked) { toggle(gift) }
                        return@items
                    }
                    val row = @Composable { modifier: Modifier ->
                        GiftRow(gift, others, gift.boughtOn[id], { openWeb(context, searchUrl(gift.name)) }, { openWeb(context, gift.url!!) }, if (id == null) ({ toggle(gift) }) else null, modifier) {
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
    onSearch: () -> Unit, onOpenLink: () -> Unit, onChoose: (() -> Unit)?, modifier: Modifier, onEdit: () -> Unit,
) = Row(
    modifier.fillMaxWidth().combinedClickable(
        onClickLabel = stringResource(R.string.search_shops), onClick = onSearch,
        onLongClickLabel = stringResource(R.string.select).takeIf { onChoose != null }, onLongClick = onChoose,
    ).padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    GiftPicture(gift.image)
    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
        GiftDetails(gift)
        if (boughtOn != null) Text(stringResource(R.string.bought_on, boughtOn.format(LocalResources.current, "d MMM yyyy")), style = MaterialTheme.typography.bodySmall)
        if (others.isNotEmpty()) Text(stringResource(R.string.also_for, others), maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
    }
    if (gift.url != null) IconAction(R.drawable.ic_open, stringResource(R.string.open_page_for, gift.name), onOpenLink)
    IconAction(R.drawable.ic_edit, stringResource(R.string.edit_item, gift.name), onEdit)
}

@Composable
private fun GiftDetails(gift: Gift) {
    Text(gift.name, style = MaterialTheme.typography.titleSmall)
    gift.price?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.secondary) }
    gift.url?.let { Text(it.toUri().host.orEmpty().removePrefix("www."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
}

/** The same row while choosing several gifts: tapping anywhere on it ticks it. */
@Composable
private fun ChoosableGift(gift: Gift, chosen: Boolean, onToggle: () -> Unit) = Row(
    Modifier.fillMaxWidth().toggleable(chosen, role = Role.Checkbox) { onToggle() }.padding(horizontal = 20.dp, vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    GiftPicture(gift.image)
    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) { GiftDetails(gift) }
    Checkbox(chosen, null)
}

/** Takes the place of the page's bar while choosing. */
@Composable
private fun ChoosingBar(count: Int, every: Boolean, onStop: () -> Unit, onAll: (Boolean) -> Unit) =
    Row(Modifier.fillMaxWidth().safeTop().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconAction(R.drawable.ic_close, stringResource(R.string.stop_choosing), onStop)
        Text(pluralStringResource(R.plurals.chosen, count, count), Modifier.weight(1f).padding(horizontal = 8.dp), style = MaterialTheme.typography.titleMedium)
        TextButton({ onAll(!every) }) { Text(stringResource(if (every) R.string.contacts_select_none else R.string.contacts_select_all)) }
    }

/** What can be done to the chosen gifts at once. */
@Composable
private fun ChosenActions(gifts: Set<String>, onAddPerson: () -> Unit, onDone: () -> Unit) {
    var asking by rememberSaveable { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).safeBottom().padding(horizontal = 20.dp, vertical = 12.dp),
        Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
    ) {
        DeleteButton(stringResource(R.string.delete), pluralStringResource(R.plurals.delete_gifts_question, gifts.size, gifts.size), enabled = gifts.isNotEmpty()) {
            Store.update { withoutGifts(gifts) }
            onDone()
        }
        Button({ asking = true }, Modifier.weight(1f), enabled = gifts.isNotEmpty()) { Text(stringResource(R.string.choose_people), Modifier.padding(vertical = 6.dp)) }
    }
    if (!asking) return
    if (Store.data.people.isEmpty()) AlertDialog(
        onDismissRequest = { asking = false },
        title = { Text(stringResource(R.string.nobody_to_choose)) },
        confirmButton = { TextButton({ asking = false; onAddPerson() }) { Text(stringResource(R.string.add_a_person)) } },
        dismissButton = { TextButton({ asking = false }) { Text(stringResource(R.string.not_now)) } },
    ) else PeopleDialog({ asking = false }) { people ->
        Store.update { withGiftsFor(gifts, people).checkSize() }
        asking = false
        onDone()
    }
}

/** Asks who the chosen gifts are for. */
@Composable
private fun PeopleDialog(onClose: () -> Unit, onSave: (Set<String>) -> Unit) {
    var people by rememberSaveable { mutableStateOf(emptySet<String>()) }
    var tooMany by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.who_for_chosen)) },
        text = {
            Column {
                if (tooMany) ErrorText(stringResource(R.string.too_many_chosen))
                LazyColumn {
                    items(Store.data.people, key = { it.id }) { p ->
                        Row(
                            Modifier.fillMaxWidth().toggleable(p.id in people, role = Role.Checkbox) { on -> people = if (on) people + p.id else people - p.id }.padding(vertical = 8.dp),
                            Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
                        ) {
                            Avatar(p.name, p.photo, 44.dp)
                            Text(p.name, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                            Checkbox(p.id in people, null)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton({ try { onSave(people) } catch (_: TooBig) { tooMany = true } }, enabled = people.isNotEmpty()) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClose) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
fun GiftPicture(image: String?) {
    val picture = rememberPicture(image)
    val small = picture != null && maxOf(picture.width, picture.height) < 100 // a site's icon, which would blur if it filled the box
    Box(
        // Icons are mostly drawn for a light background, in the dark theme too.
        Modifier.size(56.dp).clip(MaterialTheme.shapes.medium).background(if (small) Color(0xFFEDEFF8) else MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        if (picture != null) Image(picture, null, if (small) Modifier.size(32.dp) else Modifier.fillMaxSize(), contentScale = if (small) ContentScale.Fit else ContentScale.Crop)
        else Icon(painterResource(R.drawable.ic_gift), null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
    }
}
