package io.github.cjdcordeiro.lacinho

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon

const val ACTION_ADD_PERSON = "io.github.cjdcordeiro.lacinho.ADD_PERSON"
const val ACTION_ADD_GIFT = "io.github.cjdcordeiro.lacinho.ADD_GIFT"

/**
 * What a long press on the app's icon offers. They're set here and not in the manifest, because Android closes the app
 * before it opens a shortcut from the manifest, and something half typed would be lost.
 */
fun refreshShortcuts(context: Context) {
    fun shortcut(id: String, rank: Int, label: Int, icon: Int, action: String) = ShortcutInfo.Builder(context, id)
        .setRank(rank)
        .setShortLabel(context.getString(label))
        .setIcon(Icon.createWithResource(context, icon))
        .setIntent(Intent(action, null, context, MainActivity::class.java))
        .build()
    context.getSystemService(ShortcutManager::class.java)?.dynamicShortcuts = listOf(
        shortcut("person", 0, R.string.add_a_person, R.drawable.shortcut_person, ACTION_ADD_PERSON),
        shortcut("gift", 1, R.string.add_a_gift, R.drawable.shortcut_gift, ACTION_ADD_GIFT),
    )
}
