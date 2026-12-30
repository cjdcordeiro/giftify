package io.github.cjdcordeiro.lacinho

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.LocalDate

private val DATE_WIDTH = 64.dp
private val RIBBON_WIDTH = 60.dp

@Composable
fun TimelineScreen(open: (Route) -> Unit) {
    val data = Store.data
    val today = LocalDate.now()
    // A busy day like Christmas is split, so that only the visible part is drawn.
    val days = remember(data, today) { data.upcoming(today).groupBy { it.date }.values.flatMap { it.chunked(20) } }
    val dated = remember(days) { days.flatten().mapTo(HashSet()) { it.person.id } }
    val undated = data.people.filter { it.id !in dated }
    val loose = data.giftsFor(null)

    Scaffold(
        topBar = {
            Row(
                Modifier.fillMaxWidth().safeTop().padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 8.dp),
                Arrangement.SpaceBetween, Alignment.CenterVertically,
            ) {
                Text("Lacinho", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
                IconAction(R.drawable.ic_backup, "Backup") { open(Route.Backup) }
            }
        },
        floatingActionButton = { AddButton(open) },
    ) { insets ->
        if (data.people.isEmpty() && loose.isEmpty()) {
            Welcome(Modifier.padding(insets)) { open(Route.PersonForm()) }
            return@Scaffold
        }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = insets.calculateTopPadding(), bottom = insets.calculateBottomPadding() + 96.dp),
        ) {
            itemsIndexed(days) { i, people ->
                val previous = days.getOrNull(i - 1)?.first()?.date
                Day(
                    today, people, showDate = people[0].date != previous, showYear = people[0].date.year != (previous ?: today).year,
                    next = people[0].date == days[0][0].date, first = i == 0, last = i == days.lastIndex, open,
                )
            }
            if (undated.isNotEmpty()) item { Extra("No dates yet") }
            items(undated.size) { i ->
                Entry(undated[i].name, "Add a celebration", null, undated[i].photo, big = false) { open(Route.Person(undated[i].id)) }
            }
            if (loose.isNotEmpty()) item {
                Extra("Not for anyone yet")
                Row(
                    Modifier.fillMaxWidth().clickable { open(Route.Person(null)) }.padding(horizontal = 20.dp, vertical = 12.dp),
                    Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
                ) {
                    Icon(painterResource(R.drawable.ic_gift), null, tint = MaterialTheme.colorScheme.secondary)
                    Text(ideasSaved(loose.size), style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}

@Composable
private fun Extra(title: String) = Text(
    title,
    Modifier.padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 4.dp).semantics { heading() },
    style = MaterialTheme.typography.titleLarge,
)

/** One date on the timeline: day and month, the ribbon, then everyone to be gifted that day. */
@Composable
private fun Day(
    today: LocalDate, people: List<Upcoming>, showDate: Boolean, showYear: Boolean,
    next: Boolean, first: Boolean, last: Boolean, open: (Route) -> Unit,
) = Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
    Column(
        Modifier.width(DATE_WIDTH).padding(start = 12.dp, top = if (first) 20.dp else 12.dp).semantics(mergeDescendants = true) {},
        horizontalAlignment = Alignment.End,
    ) {
        val date = people[0].date
        if (showDate) Text(
            date.format("d"),
            style = if (first) MaterialTheme.typography.displaySmall else MaterialTheme.typography.headlineSmall,
        )
        if (showDate) Text(date.format("MMM"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (showYear) Text(date.format("yyyy"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.secondary)
    }
    Ribbon(first, last)
    Column(Modifier.weight(1f).padding(top = if (first) 12.dp else 4.dp, bottom = if (last) 24.dp else 12.dp)) {
        people.forEach { u ->
            val occasion = u.celebration.label + (u.turning?.let { ", turns $it" } ?: "")
            val ideas = ideasSaved(Store.data.giftsFor(u.person.id).size)
            Entry(u.person.name, occasion, "${countdown(today, u.date).replaceFirstChar(Char::uppercase)}, ${ideas.lowercase()}", u.person.photo, next) {
                open(Route.Person(u.person.id))
            }
        }
    }
}

/** A continuous satin ribbon with stitched edges. The next date gets the bow, the last one the cut end. */
@Composable
private fun Ribbon(first: Boolean, last: Boolean) {
    val color = MaterialTheme.colorScheme.primary
    val background = MaterialTheme.colorScheme.background
    Box(Modifier.width(RIBBON_WIDTH).fillMaxHeight()) {
        Canvas(Modifier.fillMaxSize()) {
            val band = 12.dp.toPx()
            val left = (size.width - band) / 2
            val top = if (first) 40.dp.toPx() else 0f
            val bottom = size.height
            val notch = if (last) band * 0.8f else 0f
            drawPath(
                Path().apply {
                    moveTo(left, top)
                    lineTo(left + band, top)
                    lineTo(left + band, bottom)
                    lineTo(left + band / 2, bottom - notch)
                    lineTo(left, bottom)
                    close()
                },
                color,
            )
            for (x in listOf(left + 2.dp.toPx(), left + band - 2.dp.toPx())) drawLine(
                Color.White.copy(alpha = 0.7f), Offset(x, top), Offset(x, bottom - notch), 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())),
            )
            if (!first) {
                // A small knot tied around the ribbon marks each later date.
                val h = 10.dp.toPx()
                val w = 20.dp.toPx()
                val y = 22.dp.toPx()
                val at = Offset((size.width - w) / 2, y)
                val r = androidx.compose.ui.geometry.CornerRadius(h / 2)
                val gap = 2.dp.toPx()
                drawRoundRect(background, at - Offset(gap, gap), Size(w + 2 * gap, h + 2 * gap), androidx.compose.ui.geometry.CornerRadius(h / 2 + gap))
                drawRoundRect(Marigold, at, Size(w, h), r)
            }
        }
        if (first) Icon(
            painterResource(R.drawable.ic_bow), null,
            Modifier.align(Alignment.TopCenter).offset(y = 12.dp).size(52.dp), tint = color,
        )
    }
}

@Composable
private fun Entry(name: String, occasion: String, detail: String?, photo: String?, big: Boolean, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().padding(end = 8.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick)
        .padding(horizontal = 12.dp, vertical = 8.dp),
    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) {
        Text(name, maxLines = 3, overflow = TextOverflow.Ellipsis, style = if (big) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleMedium)
        Text(occasion, maxLines = 3, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
        if (detail != null) Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Avatar(name, photo, if (big) 56.dp else 44.dp)
}

@Composable
private fun AddButton(open: (Route) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Box {
        FloatingActionButton({ menu = true }, containerColor = MaterialTheme.colorScheme.onBackground, contentColor = MaterialTheme.colorScheme.background) {
            Icon(painterResource(R.drawable.ic_add), "Add")
        }
        DropdownMenu(menu, { menu = false }) {
            DropdownMenuItem({ Text("Person", style = MaterialTheme.typography.titleMedium) }, { menu = false; open(Route.PersonForm()) })
            DropdownMenuItem({ Text("Gift", style = MaterialTheme.typography.titleMedium) }, { menu = false; open(Route.GiftForm()) })
        }
    }
}

@Composable
private fun Welcome(modifier: Modifier, onAdd: () -> Unit) = Column(
    modifier.fillMaxSize().padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally,
) {
    Icon(painterResource(R.drawable.ic_bow), null, Modifier.size(144.dp), tint = MaterialTheme.colorScheme.primary)
    Spacer(Modifier.height(16.dp))
    Text("Who do you give gifts to?", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
    Spacer(Modifier.height(8.dp))
    Text(
        "Add a person and the days you celebrate together. Then save gift ideas as they come to you.",
        style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(24.dp))
    Button(onAdd) { Text("Add a person", Modifier.padding(vertical = 6.dp)) }
}
