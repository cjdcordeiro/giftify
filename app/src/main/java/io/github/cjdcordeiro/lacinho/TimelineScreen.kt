package io.github.cjdcordeiro.lacinho

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import java.time.LocalDate

private val DATE_WIDTH = 64.dp
private val RIBBON_WIDTH = 60.dp
private val BAND = 12.dp

@Composable
fun TimelineScreen(open: (Route) -> Unit) {
    val data = Store.data
    val today = LocalDate.now()
    // A busy day like Christmas is split, so that only the visible part is drawn.
    val days = remember(data, today) { data.upcoming(today).groupBy { it.date }.values.flatMapIndexed { n, all -> all.chunked(20).map { n to it } } }
    val dated = remember(days) { days.flatMap { it.second }.mapTo(HashSet()) { it.person.id } }
    val undated = data.people.filter { it.id !in dated }
    val loose = data.giftsFor(null)
    val empty = data.people.isEmpty() && loose.isEmpty()
    LightStatusBarIcons()

    Scaffold(
        topBar = {
            if (!empty) Header { open(Route.Settings) }
        },
        floatingActionButton = { if (!empty) AddButton(open) },
    ) { insets ->
        if (empty) {
            Box {
                Cover(
                    stringResource(R.string.welcome_title),
                    stringResource(R.string.welcome_text),
                    stringResource(R.string.add_a_person),
                    second = { TextAction(stringResource(R.string.contacts_action)) { open(Route.Contacts) } },
                ) { open(Route.PersonForm()) }
                Box(Modifier.fillMaxWidth().safeTop()) { SettingsAction { open(Route.Settings) } }
            }
            return@Scaffold
        }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = insets.calculateTopPadding(), bottom = insets.calculateBottomPadding() + 96.dp),
        ) {
            itemsIndexed(days) { i, (n, people) ->
                Day(today, people, n, showDate = days.getOrNull(i - 1)?.first != n, last = i == days.lastIndex, open)
            }
            if (undated.isNotEmpty()) item { Extra(stringResource(R.string.no_dates)) }
            items(undated.size) { i ->
                Entry(undated[i].name, stringResource(R.string.add_celebration), null, undated[i].photo, big = false) { open(Route.Person(undated[i].id)) }
            }
            if (loose.isNotEmpty()) item {
                Extra(stringResource(R.string.not_for_anyone))
                Row(
                    Modifier.fillMaxWidth().clickable { open(Route.Person(null)) }.padding(horizontal = 20.dp, vertical = 12.dp),
                    Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
                ) {
                    Icon(painterResource(R.drawable.ic_gift), null, tint = MaterialTheme.colorScheme.secondary)
                    Text(ideasSaved(LocalResources.current, loose.size), style = MaterialTheme.typography.titleMedium)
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
    today: LocalDate, people: List<Upcoming>, n: Int, showDate: Boolean, last: Boolean, open: (Route) -> Unit,
) = Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
    val res = LocalResources.current
    val next = n == 0 // the soonest date is set larger
    val first = next && showDate
    Column(
        Modifier.width(DATE_WIDTH).padding(start = 12.dp, top = if (first) 20.dp else 12.dp).semantics(mergeDescendants = true) {},
        horizontalAlignment = Alignment.End,
    ) {
        val date = people[0].date
        if (showDate) Text(
            date.format(res, "d"),
            style = if (first) MaterialTheme.typography.displaySmall else MaterialTheme.typography.headlineSmall,
        )
        if (showDate) Text(date.format(res, "MMM"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Canvas(Modifier.width(RIBBON_WIDTH).fillMaxHeight()) {
        val left = (size.width - BAND.toPx()) / 2
        ribbon(left, BAND.toPx(), n, fold = if (showDate) (if (first) 43.dp else 27.dp).toPx() else null, notch = last)
    }
    Column(Modifier.weight(1f).padding(top = if (first) 12.dp else 4.dp, bottom = if (last) 24.dp else 12.dp)) {
        people.forEach { u ->
            val occasion = u.occasion(res)
            val ideas = Store.data.giftSummary(res, u.person, today)
            Entry(u.person.name, occasion, "${countdown(res, today, u.date).replaceFirstChar(Char::uppercase)}, ${ideas.lowercase()}", u.person.photo, next) {
                open(Route.Person(u.person.id))
            }
        }
    }
}

/** The ribbon has a marigold and a teal side, and folds over at every date. [n] counts the dates before this one. */
private fun DrawScope.ribbon(left: Float, band: Float, n: Int, fold: Float?, notch: Boolean = false) {
    val (before, after) = if (n % 2 == 0) Marigold to Teal else Teal to Marigold
    val right = left + band
    drawPath(
        Path().apply {
            moveTo(left, 0f)
            lineTo(right, 0f)
            lineTo(right, size.height)
            lineTo(left + band / 2, size.height - if (notch) band * 0.7f else 0f)
            lineTo(left, size.height)
            close()
        },
        after,
    )
    if (fold != null) drawPath(
        Path().apply {
            moveTo(left, 0f)
            lineTo(right, 0f)
            lineTo(right, fold - band * 0.7f)
            lineTo(left, fold + band * 0.7f)
            close()
        },
        before,
    )
}

/** In the logo, which is drawn 200 high, the ribbon's tail is 20 wide and centred 60 from the left. */
@Composable
private fun Logo(height: Dp, modifier: Modifier = Modifier) = Image(
    painterResource(R.drawable.logo), stringResource(R.string.app_name), modifier.height(height).semantics { heading() },
    alignment = Alignment.CenterStart, contentScale = ContentScale.FillHeight,
)

/** The timeline's ribbon loops into the name here, so the logo stays above it while the list scrolls. */
@Composable
private fun Header(onSettings: () -> Unit) = Box(Modifier.fillMaxWidth().background(headerColor()).safeTop().padding(top = 12.dp)) {
    val height = BAND * 10
    Logo(height, Modifier.padding(start = DATE_WIDTH + RIBBON_WIDTH / 2 - height * 0.3f))
    if (tipPage.isNotEmpty()) TipAction()
    SettingsAction(onSettings)
}

@Composable
private fun BoxScope.TipAction() = Box(Modifier.align(Alignment.TopStart).padding(start = 4.dp)) {
    val context = LocalContext.current
    CompositionLocalProvider(LocalContentColor provides Color.White) { IconAction(R.drawable.ic_tip, stringResource(R.string.tip_title)) { openWeb(context, tipPage) } }
}

@Composable
private fun BoxScope.SettingsAction(onClick: () -> Unit) = Box(Modifier.align(Alignment.TopEnd).padding(end = 4.dp)) {
    CompositionLocalProvider(LocalContentColor provides Color.White) { IconAction(R.drawable.ic_settings, stringResource(R.string.settings), onClick) }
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
            Icon(painterResource(R.drawable.ic_add), stringResource(R.string.add))
        }
        DropdownMenu(menu, { menu = false }) {
            DropdownMenuItem({ Text(stringResource(R.string.person), style = MaterialTheme.typography.titleMedium) }, { menu = false; open(Route.PersonForm()) })
            DropdownMenuItem({ Text(stringResource(R.string.gift), style = MaterialTheme.typography.titleMedium) }, { menu = false; open(Route.GiftForm()) })
            DropdownMenuItem({ Text(stringResource(R.string.contacts_action), style = MaterialTheme.typography.titleMedium) }, { menu = false; open(Route.Contacts) })
        }
    }
}

/** A lesser action on the dark first page. */
@Composable
private fun TextAction(text: String, onClick: () -> Unit) =
    TextButton(onClick, colors = ButtonDefaults.textButtonColors(contentColor = Color.White)) { Text(text) }

/** The first page, and the locked one: the ribbon comes up from the bottom of the page and writes the name. */
@Composable
fun Cover(title: String, text: String, action: String, second: @Composable () -> Unit = {}, onAction: () -> Unit) = BoxWithConstraints(Modifier.fillMaxSize().background(headerColor())) {
    LightStatusBarIcons()
    val ribbon = 56.dp // to the middle of it
    // As big as fits: the name ends 1.74 heights to the right of the ribbon. Steps of 20 keep the ribbon's edges on whole dp.
    val logo = 20.dp * (minOf(180f, (maxWidth - ribbon - 24.dp).value / 1.74f) / 20).toInt()
    val band = logo * 0.1f
    val start = maxOf(72.dp, maxHeight * 0.16f)
    val rest = maxHeight - start - logo
    Column(Modifier.safeTop().verticalScroll(rememberScrollState())) {
        Spacer(Modifier.height(start))
        Logo(logo, Modifier.padding(start = ribbon - logo * 0.3f))
        Row(Modifier.heightIn(min = rest).height(IntrinsicSize.Min)) {
            Canvas(Modifier.width(ribbon + band).fillMaxHeight()) {
                ribbon((ribbon - band / 2).toPx(), band.toPx(), 0, fold = 70.dp.toPx())
            }
            Column(Modifier.weight(1f).padding(start = 20.dp, end = 28.dp, top = 48.dp).safeBottom().padding(bottom = 32.dp)) {
                Text(title, color = Color.White, style = MaterialTheme.typography.headlineLarge)
                Spacer(Modifier.height(12.dp))
                Text(
                    text, color = Color(0xFFD3D6E8), style = MaterialTheme.typography.bodyLarge,
                )
                Spacer(Modifier.height(28.dp))
                Button(onAction, colors = ButtonDefaults.buttonColors(Marigold, Midnight)) {
                    Text(action, Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
                }
                second()
            }
        }
    }
}
