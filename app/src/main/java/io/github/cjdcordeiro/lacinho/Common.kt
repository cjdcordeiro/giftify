package io.github.cjdcordeiro.lacinho

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The language the app is shown in. On a phone set to one it doesn't speak, that's English. */
fun language(res: Resources): Locale = Locale.forLanguageTag(res.getString(R.string.language_tag))

fun LocalDate.format(res: Resources, pattern: String): String = format(DateTimeFormatter.ofPattern(pattern, language(res)))

@Composable
fun rememberPicture(dataUri: String?): ImageBitmap? = remember(dataUri) { readPicture(dataUri) }

/** Stored pictures are small. A loaded file can claim anything, so check the size before unpacking one. */
fun readPicture(dataUri: String?): ImageBitmap? = runCatching {
    val bytes = Base64.decode(dataUri!!.substringAfter("base64,"), Base64.DEFAULT)
    val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
    require(maxOf(size.outWidth, size.outHeight) <= 1024)
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size).asImageBitmap()
}.getOrNull()

/** The first letters of the first and last name, or of the only one. */
fun initials(name: String): String {
    val words = name.split(Regex("\\s+")).filter { it.isNotEmpty() }
    val named = words.filter { it[0].isLetterOrDigit() }.ifEmpty { words.take(1) } // not the bracket in "Ana (work)"
    return listOfNotNull(named.firstOrNull(), named.drop(1).lastOrNull())
        .joinToString("") { String(Character.toChars(it.codePointAt(0))) }.uppercase()
}

/** A round photo, or initials. */
@Composable
fun Avatar(name: String, photo: String?, size: Dp) {
    val picture = rememberPicture(photo)
    Box(
        Modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant).clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        if (picture != null) Image(picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Text(
            initials(name),
            style = if (size > 60.dp) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun IconAction(@DrawableRes icon: Int, label: String, onClick: () -> Unit) =
    IconButton(onClick) { Icon(painterResource(icon), label) }

/** A titled, scrolling page with a back button and one main action pinned to the bottom. */
@Composable
fun FormPage(
    title: String,
    action: String,
    onAction: () -> Unit,
    onBack: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) = Scaffold(
    modifier = Modifier.imePadding(),
    topBar = { PageBar(onBack) },
    bottomBar = {
        Button(
            onAction,
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).safeBottom().padding(horizontal = 20.dp, vertical = 12.dp),
        ) { Text(action, Modifier.padding(vertical = 6.dp)) }
    },
) { insets ->
    Column(
        Modifier.padding(insets).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
        content()
    }
}

@Composable
fun PageBar(onBack: () -> Unit, actions: @Composable () -> Unit = {}) =
    Row(Modifier.fillMaxWidth().safeTop().padding(horizontal = 8.dp, vertical = 4.dp), Arrangement.SpaceBetween) {
        IconAction(R.drawable.ic_back, stringResource(R.string.back), onBack)
        Row { actions() }
    }

/** A field whose value is picked from a menu. */
@Composable
fun <T> Choice(label: String, value: String, options: List<Pair<T, String>>, modifier: Modifier = Modifier, onChoose: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedTextField(value, {}, Modifier.fillMaxWidth().clearAndSetSemantics {}, readOnly = true, label = { Text(label) }, singleLine = true)
        // The field would only take focus, so this layer takes the tap and speaks for it.
        Box(
            Modifier.matchParentSize().clickable(role = Role.DropdownList) { open = true }
                .semantics { contentDescription = label; stateDescription = value },
        )
        DropdownMenu(open, { open = false }) {
            options.forEach { (option, text) -> DropdownMenuItem({ Text(text) }, { open = false; onChoose(option) }) }
        }
    }
}

@Composable
fun ErrorText(message: String) = Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)

@Composable
fun DeleteButton(label: String, question: String, enabled: Boolean = true, onDelete: () -> Unit) {
    var asking by remember { mutableStateOf(false) }
    TextButton({ asking = true }, enabled = enabled) { Text(label) }
    if (asking) AlertDialog(
        onDismissRequest = { asking = false },
        title = { Text(question) },
        text = { Text(stringResource(R.string.cannot_undo)) },
        confirmButton = { TextButton({ asking = false; onDelete() }) { Text(stringResource(R.string.delete)) } },
        dismissButton = { TextButton({ asking = false }) { Text(stringResource(R.string.keep)) } },
    )
}

fun openWeb(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, R.string.no_browser, Toast.LENGTH_LONG).show()
    }
}

@Composable
fun Modifier.safeTop() = windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))

@Composable
fun Modifier.safeBottom() = windowInsetsPadding(WindowInsets.navigationBars)
