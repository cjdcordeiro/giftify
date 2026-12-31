package io.github.cjdcordeiro.lacinho

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.SharedPreferences
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.withResumed

/** Keeps other people out of the list. It opens with the phone's own screen lock, so there's no extra PIN to forget. */
object Lock {
    private lateinit var prefs: SharedPreferences
    private lateinit var keyguard: KeyguardManager

    var enabled by mutableStateOf(false)
        private set
    private var open by mutableStateOf(false)

    /** A phone whose screen lock was removed can't ask for it. Removing one takes the PIN, so its owner did that. */
    val closed get() = enabled && !open && phoneHasLock
    val phoneHasLock get() = keyguard.isDeviceSecure

    fun load(context: Context) {
        prefs = context.getSharedPreferences("app", Context.MODE_PRIVATE) // the backup rules in res/xml name this file
        keyguard = context.getSystemService(KeyguardManager::class.java)
        enabled = prefs.getBoolean("lock", false)
        open = false
    }

    fun enable(on: Boolean) {
        prefs.edit().putBoolean("lock", on).apply()
        enabled = on
        open = true
        Store.onChange()
    }

    fun open() { open = true }
    fun close() { open = false }

    /** Android's own "it's you" screen: fingerprint, face, PIN, pattern or password, whatever the phone has. */
    @Suppress("DEPRECATION") // its replacement can't ask for a PIN before Android 10
    fun question(text: String) = keyguard.createConfirmDeviceCredentialIntent("Lacinho", text)
}

/** Asks for the phone's screen lock, and calls [onYes] when it's right. */
@Composable
fun rememberOwnerCheck(text: String, onYes: () -> Unit): () -> Unit {
    val ask = rememberLauncherForActivityResult(StartActivityForResult()) { if (it.resultCode == Activity.RESULT_OK) onYes() }
    return { Lock.question(text)?.let(ask::launch) }
}

@Composable
fun LockScreen() {
    val unlock = rememberOwnerCheck(stringResource(R.string.lock_prompt), Lock::open)
    val activity = LocalActivity.current as LifecycleOwner
    LaunchedEffect(Unit) { activity.lifecycle.withResumed { unlock() } }
    Cover(stringResource(R.string.locked_title), stringResource(R.string.locked_text), stringResource(R.string.unlock), onAction = unlock)
}
