package io.github.cjdcordeiro.lacinho

import android.app.Application
import android.util.AtomicFile
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File

/** All app data, held in memory and saved as a bookmark file on each change. */
// shortcut: reads and rewrites the whole file on the main thread, move to a database at thousands of gifts.
object Store {
    private lateinit var file: AtomicFile

    var data by mutableStateOf(Data())
        private set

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
    }
}

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Store.open(File(filesDir, "lacinho.html")) // the backup rules in res/xml name this file
        Lock.load(this)
        scheduleReminders(this)
    }
}
