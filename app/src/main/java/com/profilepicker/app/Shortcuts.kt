package com.profilepicker.app

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutManager
import android.net.Uri
import android.os.Build
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat

/**
 * Home-screen shortcuts.
 *
 * - Pinned shortcuts are the icons on the home screen. Android only lets an app *ask* the
 *   launcher to add one (the launcher shows an "Add to home screen" confirmation), but the
 *   app can rename, re-target or disable pinned ones silently afterwards.
 * - Dynamic shortcuts appear when you long-press the Profile Picker icon. They are
 *   published silently, and people can drag them onto the home screen.
 */
object Shortcuts {

    /** Pinned shortcut that opens Profile Picker itself (for launchers that don't add app icons). */
    const val APP_SHORTCUT_ID = "app_home"

    fun id(s: Site) = "site_${s.id}"

    fun deepLink(s: Site) = "${PickerActivity.DEEP_LINK_SCHEME}://open?site=${Uri.encode(s.name)}"

    fun canPin(c: Context): Boolean = ShortcutManagerCompat.isRequestPinShortcutSupported(c)

    fun info(c: Context, s: Site, rank: Int = 0): ShortcutInfoCompat {
        val intent = Intent(c, PickerActivity::class.java)
            .setAction(Intent.ACTION_VIEW)
            .putExtra(PickerActivity.EXTRA_SITE_ID, s.id)
            // Start fresh every tap: closes whoever was using the app before and asks again.
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        return ShortcutInfoCompat.Builder(c, id(s))
            .setShortLabel(s.name)
            .setLongLabel(c.getString(R.string.shortcut_long_label, s.name))
            .setIcon(IconCompat.createWithBitmap(Ui.avatar(Ui.initials(s.name), Ui.siteColor(s), 192)))
            .setIntent(intent)
            .setRank(rank)
            .build()
    }

    fun appInfo(c: Context): ShortcutInfoCompat {
        val intent = Intent(c, MainActivity::class.java)
            .setAction(Intent.ACTION_MAIN)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        return ShortcutInfoCompat.Builder(c, APP_SHORTCUT_ID)
            .setShortLabel(c.getString(R.string.app_name))
            .setIcon(IconCompat.createWithResource(c, R.drawable.ic_launcher))
            .setIntent(intent)
            .build()
    }

    /** Ids of the shortcuts that are on a home screen right now. */
    fun pinnedIds(c: Context): Set<String> = try {
        ShortcutManagerCompat.getShortcuts(c, ShortcutManagerCompat.FLAG_MATCH_PINNED)
            .filter { it.isEnabled }
            .map { it.id }
            .toSet()
    } catch (_: Exception) {
        emptySet()
    }

    /**
     * Shortcuts the MDM policy wants on the home screen that aren't there yet: the
     * managed web apps, plus the Profile Picker icon itself when the policy asks for it.
     */
    fun missingManaged(c: Context): List<ShortcutInfoCompat> {
        if (!canPin(c)) return emptyList()
        val pinned = pinnedIds(c)
        val wanted = mutableListOf<ShortcutInfoCompat>()
        if (Store.policyFlags(c).pinAppIcon) wanted += appInfo(c)
        Store.sites(c).filter { it.managed }.forEach { wanted += info(c, it) }
        return wanted.filter { it.id !in pinned }
    }

    /** Asks the launcher to put the shortcut on the home screen. False if it refused straight away. */
    fun requestPin(c: Context, info: ShortcutInfoCompat): Boolean {
        enable(c, listOf(info.id))
        return try {
            ShortcutManagerCompat.requestPinShortcut(c, info, null)
        } catch (_: Exception) {
            false
        }
    }

    /** Silently refreshes label, icon and target of shortcuts that are already pinned. */
    fun update(c: Context, sites: List<Site>) {
        if (sites.isEmpty()) return
        enable(c, sites.map { id(it) })
        try {
            ShortcutManagerCompat.updateShortcuts(c, sites.map { info(c, it) })
        } catch (_: Exception) {
        }
    }

    /** Greys out pinned shortcuts whose web app is gone (Android doesn't let apps remove them). */
    fun disable(c: Context, ids: List<String>) {
        if (ids.isEmpty()) return
        try {
            ShortcutManagerCompat.disableShortcuts(c, ids, c.getString(R.string.shortcut_removed))
        } catch (_: Exception) {
        }
    }

    private fun enable(c: Context, ids: List<String>) {
        if (Build.VERSION.SDK_INT < 25) return
        try {
            c.getSystemService(ShortcutManager::class.java)?.enableShortcuts(ids)
        } catch (_: Exception) {
        }
    }

    /** Long-press menu on the app icon: managed web apps first, then the rest. */
    fun publishDynamic(c: Context) {
        val max = try {
            ShortcutManagerCompat.getMaxShortcutCountPerActivity(c)
        } catch (_: Exception) {
            4
        }.coerceAtLeast(0)
        val sites = Store.sites(c).take(max)
        val signature = sites.joinToString("\n") { "${it.id}|${it.name}|${it.managed}" }
        if (signature == Store.dynamicSignature(c)) return
        try {
            ShortcutManagerCompat.setDynamicShortcuts(c, sites.mapIndexed { i, s ->
                info(c, s, i)
            })
            Store.setDynamicSignature(c, signature)
        } catch (_: Exception) {
            // Rate-limited while in the background; it is retried on the next sync.
        }
    }
}
