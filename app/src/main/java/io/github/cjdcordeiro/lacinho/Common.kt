package io.github.cjdcordeiro.lacinho

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

fun LocalDate.format(pattern: String): String = format(DateTimeFormatter.ofPattern(pattern, Locale.ENGLISH))

@Composable
fun rememberPicture(dataUri: String?): ImageBitmap? = remember(dataUri) {
    runCatching {
        val bytes = Base64.decode(dataUri!!.substringAfter("base64,"), Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size).asImageBitmap()
    }.getOrNull()
}

/** A round photo, or the first letter of the name. */
@Composable
fun Avatar(name: String, photo: String?, size: Dp) {
    val picture = rememberPicture(photo)
    Box(
        Modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant).clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        if (picture != null) Image(picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Text(
            name.trim().take(1).uppercase(),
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
        IconAction(R.drawable.ic_back, "Back", onBack)
        Row { actions() }
    }

@Composable
fun ErrorText(message: String) = Text(message, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium)

@Composable
fun DeleteButton(label: String, question: String, onDelete: () -> Unit) {
    val asking = remember { androidx.compose.runtime.mutableStateOf(false) }
    TextButton({ asking.value = true }) { Text(label) }
    if (asking.value) AlertDialog(
        onDismissRequest = { asking.value = false },
        title = { Text(question) },
        text = { Text("This can't be undone.") },
        confirmButton = { TextButton({ asking.value = false; onDelete() }) { Text("Delete") } },
        dismissButton = { TextButton({ asking.value = false }) { Text("Keep") } },
    )
}

fun openWeb(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "Install a web browser to open this", Toast.LENGTH_LONG).show()
    }
}

@Composable
fun Modifier.safeTop() = windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))

@Composable
fun Modifier.safeBottom() = windowInsetsPadding(WindowInsets.navigationBars)
