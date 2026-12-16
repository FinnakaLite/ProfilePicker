package com.profilepicker.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat

/** Settings: the web apps, the people, and home-screen shortcuts. */
class MainActivity : AppCompatActivity() {

    private lateinit var content: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setBackgroundColor(Ui.ACCENT)
        }
        root.addView(Ui.header(this, getString(R.string.app_name), "Web apps and the people who use this scanner"))
        val scroll = ScrollView(this).apply { setBackgroundColor(Ui.BG) }
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(32))
        }
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(MATCH, 0, 1f))
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        content.removeAllViews()

        if (!WebProfiles.isolated) {
            content.addView(Ui.text(
                this,
                "This scanner's Android System WebView is too old for separate profiles. " +
                    "The app still works, but switching person signs the previous one out. " +
                    "Update \"Android System WebView\" (version 123 or newer) through Play Store or your MDM.",
                14f, Ui.WARN_TEXT,
            ).apply {
                background = Ui.rounded(Ui.WARN_BG, dp(12))
                setPadding(dp(14), dp(12), dp(14), dp(12))
            }, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(12) })
        }

        // ---- web apps ----
        content.addView(sectionHeader("Web apps") {
            Dialogs.editSite(this, null) { s ->
                render()
                Dialogs.confirm(this, "Add to home screen?", "Put a \"${s.name}\" shortcut on the home screen. " +
                    "Tapping it will ask who is using the scanner.", "Add shortcut") { pinShortcut(s) }
            }
        })
        val sites = Store.sites(this)
        if (sites.isEmpty()) content.addView(hint("Add the web app your team uses, then add its shortcut to the home screen."))
        sites.forEach { s ->
            content.addView(row(
                Ui.avatar(Ui.initials(s.name), Ui.siteColor(s), dp(40)), s.name, s.url,
                onClick = { openPicker(s) },
                onMore = { siteMenu(s) },
            ))
        }

        // ---- profiles ----
        content.addView(sectionHeader("Profiles") { Dialogs.editProfile(this, null) { render() } })
        val profiles = Store.profiles(this)
        if (profiles.isEmpty()) content.addView(hint("Add one profile per person, or let people create their own from the shortcut."))
        profiles.forEach { p ->
            content.addView(row(
                Ui.avatar(Ui.initials(p.name), p.color, dp(40)), p.name,
                if (p.hasPin) "🔒 Has a PIN" else "No PIN",
                onClick = { profileMenu(p) },
                onMore = { profileMenu(p) },
            ))
        }

        content.addView(hint(
            if (WebProfiles.isolated) "Each profile keeps its own sign-ins, so people don't log each other out. ✓ Separate profiles are active on this scanner."
            else "Separate profiles are NOT available on this scanner (see the note at the top)."
        ).apply { setPadding(dp(4), dp(24), dp(4), 0) })
    }

    private fun siteMenu(s: Site) {
        Dialogs.menu(this, s.name, listOf(
            "Open" to { openPicker(s) },
            "Add to home screen" to { pinShortcut(s) },
            "Copy deep link (for MDM / launchers)" to { copyDeepLink(s) },
            "Edit" to { Dialogs.editSite(this, s) { updated -> updateShortcut(updated); render() } },
            "Delete" to {
                Dialogs.confirm(this, "Delete ${s.name}?", "Its home-screen shortcut will stop working.", "Delete") {
                    Store.deleteSite(this, s.id)
                    try {
                        ShortcutManagerCompat.disableShortcuts(this, listOf(shortcutId(s)), "This web app was removed")
                    } catch (_: Exception) {
                    }
                    render()
                }
            },
        ))
    }

    private fun profileMenu(p: UserProfile) {
        Dialogs.menu(this, p.name, listOf(
            "Edit name / PIN" to { Dialogs.withPin(this, p) { Dialogs.editProfile(this, p) { render() } } },
            "Sign out of everything" to {
                Dialogs.confirm(this, "Sign ${p.name} out?", "Removes all saved logins and site data for ${p.name}. " +
                    "The profile itself stays.", "Sign out") {
                    WebProfiles.clearData(this, p)
                    Toast.makeText(this, "${p.name} is signed out", Toast.LENGTH_SHORT).show()
                }
            },
            "Delete profile" to {
                Dialogs.confirm(this, "Delete ${p.name}?", "Removes the profile and all of its saved logins. " +
                    "(Forgot the PIN? Delete the profile and create it again.)", "Delete") {
                    WebProfiles.delete(this, p)
                    Store.deleteProfile(this, p.id)
                    render()
                }
            },
        ))
    }

    private fun openPicker(s: Site) {
        startActivity(Intent(this, PickerActivity::class.java).putExtra(PickerActivity.EXTRA_SITE_ID, s.id))
    }

    private fun shortcutId(s: Site) = "site_${s.id}"

    private fun shortcutInfo(s: Site): ShortcutInfoCompat {
        val intent = Intent(this, PickerActivity::class.java)
            .setAction(Intent.ACTION_VIEW)
            .putExtra(PickerActivity.EXTRA_SITE_ID, s.id)
            // Start fresh every tap: closes whoever was using the app before and asks again.
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        val icon: Bitmap = Ui.avatar(Ui.initials(s.name), Ui.siteColor(s), 192)
        return ShortcutInfoCompat.Builder(this, shortcutId(s))
            .setShortLabel(s.name)
            .setLongLabel("${s.name} (choose profile)")
            .setIcon(IconCompat.createWithBitmap(icon))
            .setIntent(intent)
            .build()
    }

    private fun pinShortcut(s: Site) {
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(this)) {
            AlertDialog.Builder(this)
                .setTitle("Launcher can't add shortcuts")
                .setMessage("This home screen doesn't let apps add shortcuts (common with Zebra Enterprise Home Screen " +
                    "and other MDM launchers). Point the launcher tile at this link instead:\n\n${deepLink(s)}")
                .setPositiveButton("Copy link") { _, _ -> copyDeepLink(s) }
                .setNegativeButton("Close", null)
                .show()
            return
        }
        ShortcutManagerCompat.requestPinShortcut(this, shortcutInfo(s), null)
    }

    private fun updateShortcut(s: Site) {
        try {
            ShortcutManagerCompat.updateShortcuts(this, listOf(shortcutInfo(s)))
        } catch (_: Exception) {
        }
    }

    private fun deepLink(s: Site) = "${PickerActivity.DEEP_LINK_SCHEME}://open?site=${Uri.encode(s.name)}"

    private fun copyDeepLink(s: Site) {
        val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Deep link", deepLink(s)))
        Toast.makeText(this, "Copied: ${deepLink(s)}", Toast.LENGTH_LONG).show()
    }

    // ---- small view builders ----

    private fun sectionHeader(title: String, onAdd: () -> Unit): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(20), 0, dp(6))
        }
        row.addView(Ui.text(this, title, 18f, Ui.TEXT, bold = true), LinearLayout.LayoutParams(0, WRAP, 1f))
        row.addView(Ui.text(this, "+ Add", 15f, Ui.ACCENT, bold = true).apply {
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = Ui.ripple(this@MainActivity)
            setOnClickListener { onAdd() }
        })
        return row
    }

    private fun hint(s: String): TextView = Ui.text(this, s, 14f, Ui.SUBTLE).apply {
        setPadding(dp(4), dp(4), dp(4), dp(8))
    }

    private fun row(icon: Bitmap, title: String, subtitle: String, onClick: () -> Unit, onMore: () -> Unit): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.rounded(Ui.CARD, dp(12))
            foreground = Ui.ripple(this@MainActivity)
            setPadding(dp(12), dp(10), dp(4), dp(10))
            setOnClickListener { onClick() }
            setOnLongClickListener { onMore(); true }
        }
        row.addView(ImageView(this).apply { setImageBitmap(icon) }, LinearLayout.LayoutParams(dp(40), dp(40)))
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, dp(4), 0)
        }
        texts.addView(Ui.text(this, title, 16f, Ui.TEXT, bold = true).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
        texts.addView(Ui.text(this, subtitle, 13f, Ui.SUBTLE).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
        row.addView(texts, LinearLayout.LayoutParams(0, WRAP, 1f))
        row.addView(Ui.iconButton(this, R.drawable.ic_more, "More", Ui.SUBTLE) { onMore() })
        return LinearLayout(this).apply {
            setPadding(0, dp(4), 0, dp(4))
            addView(row, LinearLayout.LayoutParams(MATCH, WRAP))
        }
    }
}
