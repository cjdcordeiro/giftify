package io.github.cjdcordeiro.lacinho

import android.app.Application
import android.app.LocaleManager
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import android.util.AtomicFile
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.util.Locale

/** All app data, held in memory and saved as a bookmark file on each change. */
// shortcut: reads and rewrites the whole file on the main thread, move to a database at thousands of gifts.
object Store {
    private lateinit var file: AtomicFile

    var data by mutableStateOf(Data())
        private set

    /** Called after a change that shows outside the app. */
    var onChange = {}

    fun open(f: File) {
        file = AtomicFile(f)
        data = if (f.exists()) parseBookmarks(file.readFully().decodeToString()) else Data()
    }

    fun update(change: Data.() -> Data) {
        val changed = data.change()
        val out = file.startWrite()
        try {
            out.write(changed.toBookmarks().encodeToByteArray())
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            throw e
        }
        data = changed
        onChange()
    }
}

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Store.open(File(filesDir, "lacinho.html")) // the backup rules in res/xml name this file
        Lock.load(this)
        readCountry()
        scheduleReminders(this)
        Store.onChange = { refreshWidgets(this) }
        refreshWidgets(this)
        refreshShortcuts(this)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        readCountry()
        refreshWidgets(this)
        refreshShortcuts(this)
    }

    /** With a language chosen just for this app, the default locale is that language and has no region. */
    private fun readCountry() {
        val phone = if (Build.VERSION.SDK_INT >= 33) getSystemService(LocaleManager::class.java).systemLocales else LocaleList.getDefault()
        phoneCountry = (phone.takeUnless { it.isEmpty }?.get(0) ?: Locale.getDefault()).country
    }
}
