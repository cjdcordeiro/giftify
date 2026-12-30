package io.github.cjdcordeiro.lacinho

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import java.time.LocalDate

private val DATE_WIDTH = 64.dp
private val RIBBON_WIDTH = 60.dp
private val BAND = 14.dp
private val SatinLight = Color(0xFFF1DDB3)
private val Cream = Color(0xFFF6EBD3)

@Composable
fun TimelineScreen(open: (Route) -> Unit) {
    val data = Store.data
    val today = LocalDate.now()
    // A busy day like Christmas is split, so that only the visible part is drawn.
    val days = remember(data, today) { data.upcoming(today).groupBy { it.date }.values.flatMap { it.chunked(20) } }
    val dated = remember(days) { days.flatten().mapTo(HashSet()) { it.person.id } }
    val undated = data.people.filter { it.id !in dated }
    val loose = data.giftsFor(null)
    val empty = data.people.isEmpty() && loose.isEmpty()
    LightStatusBarIcons()

    Scaffold(
        topBar = {
            if (!empty) Header { open(Route.Backup) }
        },
        floatingActionButton = { if (!empty) AddButton(open) },
    ) { insets ->
        if (empty) {
            Welcome(open)
            return@Scaffold
        }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = insets.calculateTopPadding(), bottom = insets.calculateBottomPadding() + 96.dp),
        ) {
            itemsIndexed(days) { i, people ->
                Day(
                    today, people, showDate = i == 0 || people[0].date != days[i - 1][0].date,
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
    today: LocalDate, people: List<Upcoming>, showDate: Boolean,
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
    }
    Ribbon(first, last, knot = showDate)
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

/** The satin ribbon that hangs from the bow in the header. A knot marks each date, and the last one has the cut end. */
@Composable
private fun Ribbon(first: Boolean, last: Boolean, knot: Boolean) {
    val background = MaterialTheme.colorScheme.background
    Canvas(Modifier.width(RIBBON_WIDTH).fillMaxHeight()) {
        val left = (size.width - BAND.toPx()) / 2
        satin(left, 0f, size.height, notch = last)
        if (knot) {
            val h = (if (first) 14.dp else 10.dp).toPx()
            val w = (if (first) 28.dp else 20.dp).toPx()
            val at = Offset((size.width - w) / 2, (if (first) 36.dp else 22.dp).toPx())
            val gap = 2.dp.toPx()
            drawRoundRect(background, at - Offset(gap, gap), Size(w + 2 * gap, h + 2 * gap), CornerRadius(h / 2 + gap))
            drawRoundRect(Brush.horizontalGradient(listOf(SatinShade, Satin, SatinShade), at.x, at.x + w), at, Size(w, h), CornerRadius(h / 2))
        }
    }
}

/** A length of ribbon: light in the middle, darker at the edges like satin, with a stitch along each side. */
private fun DrawScope.satin(left: Float, top: Float, bottom: Float, notch: Boolean = false) {
    val band = BAND.toPx()
    val cut = if (notch) band * 0.8f else 0f
    drawPath(
        Path().apply {
            moveTo(left, top)
            lineTo(left + band, top)
            lineTo(left + band, bottom)
            lineTo(left + band / 2, bottom - cut)
            lineTo(left, bottom)
            close()
        },
        Brush.horizontalGradient(listOf(Satin, SatinLight, Satin), left, left + band),
    )
    for (x in listOf(left + 2.dp.toPx(), left + band - 2.dp.toPx())) drawLine(
        SatinShade, Offset(x, top), Offset(x, bottom - cut), 1.dp.toPx(),
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())),
    )
}

/** The name and the bow. The timeline's ribbon is tied here, so the bow stays above it while the list scrolls. */
@Composable
private fun Header(onBackup: () -> Unit) = Box(Modifier.fillMaxWidth().background(headerColor()).safeTop().height(136.dp)) {
    Canvas(Modifier.padding(start = DATE_WIDTH).width(RIBBON_WIDTH).fillMaxHeight()) {
        satin((size.width - BAND.toPx()) / 2, 64.dp.toPx(), size.height)
    }
    Image(painterResource(R.drawable.logo_bow), null, Modifier.padding(start = DATE_WIDTH + RIBBON_WIDTH / 2 - 60.dp, top = 16.dp).size(120.dp, 104.dp))
    Image(
        painterResource(R.drawable.wordmark), "Lacinho",
        Modifier.padding(start = DATE_WIDTH + RIBBON_WIDTH / 2 + 66.dp, top = 44.dp, end = 16.dp).semantics { heading() },
    )
    Box(Modifier.align(Alignment.TopEnd).padding(end = 4.dp)) {
        CompositionLocalProvider(LocalContentColor provides Cream) { IconAction(R.drawable.ic_backup, "Backup", onBackup) }
    }
}

@Composable
private fun headerColor() = if (isSystemInDarkTheme()) Color(0xFF23265A) else Midnight

/** The start screen is dark behind the status bar in both themes, unlike the other screens. */
@Composable
private fun LightStatusBarIcons() {
    val window = LocalActivity.current?.window ?: return
    val dark = isSystemInDarkTheme()
    DisposableEffect(window, dark) {
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        bars.isAppearanceLightStatusBars = false
        onDispose { bars.isAppearanceLightStatusBars = !dark }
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

/** The first thing anyone sees. */
@Composable
private fun Welcome(open: (Route) -> Unit) = Box(Modifier.fillMaxSize().background(headerColor())) {
    Column(
        Modifier.fillMaxSize().safeBottom().verticalScroll(rememberScrollState()).padding(horizontal = 32.dp, vertical = 72.dp),
        Arrangement.Center, Alignment.CenterHorizontally,
    ) {
        Image(painterResource(R.drawable.logo_bow), null, Modifier.size(208.dp, 180.dp))
        Spacer(Modifier.height(20.dp))
        Image(painterResource(R.drawable.wordmark), "Lacinho", Modifier.width(248.dp).semantics { heading() }, contentScale = ContentScale.FillWidth)
        Spacer(Modifier.height(40.dp))
        Text("Who do you give gifts to?", color = Color.White, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(
            "Add a person and the days you celebrate together. Then save gift ideas as they come to you.",
            color = Color(0xFFD3D6E8), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(28.dp))
        Button({ open(Route.PersonForm()) }, colors = ButtonDefaults.buttonColors(Satin, Midnight)) {
            Text("Add a person", Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
        }
    }
    Box(Modifier.align(Alignment.TopEnd).safeTop().padding(end = 4.dp)) {
        CompositionLocalProvider(LocalContentColor provides Cream) { IconAction(R.drawable.ic_backup, "Backup") { open(Route.Backup) } }
    }
}
