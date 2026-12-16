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
import androidx.core.content.ContextCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat

/** Settings: the web apps, the people, home-screen shortcuts and the app language. */
class MainActivity : AppCompatActivity() {

    private lateinit var content: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setBackgroundColor(Ui.ACCENT)
        }
        root.addView(Ui.header(this, getString(R.string.app_name), getString(R.string.main_subtitle)))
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
            content.addView(Ui.text(this, getString(R.string.warn_old_webview), 14f, Ui.WARN_TEXT).apply {
                background = Ui.rounded(Ui.WARN_BG, dp(12))
                setPadding(dp(14), dp(12), dp(14), dp(12))
            }, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(12) })
        }

        // ---- web apps ----
        content.addView(sectionHeader(getString(R.string.section_sites)) {
            Dialogs.editSite(this, null) { s ->
                render()
                Dialogs.confirm(
                    this, getString(R.string.shortcut_ask_title), getString(R.string.shortcut_ask_msg, s.name),
                    getString(R.string.shortcut_add),
                ) { pinShortcut(s) }
            }
        })
        val sites = Store.sites(this)
        if (sites.isEmpty()) content.addView(hint(getString(R.string.hint_no_sites)))
        sites.forEach { s ->
            content.addView(row(
                Ui.avatar(Ui.initials(s.name), Ui.siteColor(s), dp(40)), s.name, s.url,
                onClick = { openPicker(s) },
                onMore = { siteMenu(s) },
            ))
        }

        // ---- profiles ----
        content.addView(sectionHeader(getString(R.string.section_profiles)) { Dialogs.editProfile(this, null) { render() } })
        val profiles = Store.profiles(this)
        if (profiles.isEmpty()) content.addView(hint(getString(R.string.hint_no_profiles)))
        profiles.forEach { p ->
            content.addView(row(
                Ui.avatar(Ui.initials(p.name), p.color, dp(40)), p.name,
                getString(if (p.hasPin) R.string.profile_has_pin else R.string.profile_no_pin),
                onClick = { profileMenu(p) },
                onMore = { profileMenu(p) },
            ))
        }

        // ---- language ----
        content.addView(sectionHeader(getString(R.string.section_language), onAdd = null))
        content.addView(row(
            languageBadge(), Lang.label(this, Lang.current()), getString(R.string.language_change),
            onClick = { chooseLanguage() },
            onMore = { chooseLanguage() },
        ))

        content.addView(hint(
            getString(if (WebProfiles.isolated) R.string.footer_isolated else R.string.footer_not_isolated)
        ).apply { setPadding(dp(4), dp(24), dp(4), 0) })
    }

    private fun chooseLanguage() {
        val choices = Lang.Choice.values()
        val labels = choices.map { Lang.label(this, it) }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(R.string.section_language)
            .setSingleChoiceItems(labels, choices.indexOf(Lang.current())) { d, which ->
                d.dismiss()
                if (choices[which] != Lang.current()) Lang.set(choices[which])
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun languageBadge(): Bitmap {
        val size = dp(40)
        val bmp = Ui.avatar("", 0xFF455A64.toInt(), size)
        val icon = ContextCompat.getDrawable(this, R.drawable.ic_language)?.mutate() ?: return bmp
        val inset = (size * 0.22f).toInt()
        icon.setBounds(inset, inset, size - inset, size - inset)
        icon.draw(android.graphics.Canvas(bmp))
        return bmp
    }

    private fun siteMenu(s: Site) {
        Dialogs.menu(this, s.name, listOf(
            getString(R.string.menu_open) to { openPicker(s) },
            getString(R.string.menu_add_home) to { pinShortcut(s) },
            getString(R.string.menu_copy_link) to { copyDeepLink(s) },
            getString(R.string.menu_edit) to { Dialogs.editSite(this, s) { updated -> updateShortcut(updated); render() } },
            getString(R.string.delete) to {
                Dialogs.confirm(
                    this, getString(R.string.delete_title, s.name), getString(R.string.delete_site_msg),
                    getString(R.string.delete),
                ) {
                    Store.deleteSite(this, s.id)
                    try {
                        ShortcutManagerCompat.disableShortcuts(this, listOf(shortcutId(s)), getString(R.string.shortcut_removed))
                    } catch (_: Exception) {
                    }
                    render()
                }
            },
        ))
    }

    private fun profileMenu(p: UserProfile) {
        Dialogs.menu(this, p.name, listOf(
            getString(R.string.menu_edit_profile) to { Dialogs.withPin(this, p) { Dialogs.editProfile(this, p) { render() } } },
            getString(R.string.menu_sign_out) to {
                Dialogs.confirm(
                    this, getString(R.string.sign_out_title, p.name), getString(R.string.sign_out_msg, p.name),
                    getString(R.string.sign_out),
                ) {
                    WebProfiles.clearData(this, p)
                    Toast.makeText(this, getString(R.string.signed_out, p.name), Toast.LENGTH_SHORT).show()
                }
            },
            getString(R.string.menu_delete_profile) to {
                Dialogs.confirm(
                    this, getString(R.string.delete_title, p.name), getString(R.string.delete_profile_msg),
                    getString(R.string.delete),
                ) {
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
            .setLongLabel(getString(R.string.shortcut_long_label, s.name))
            .setIcon(IconCompat.createWithBitmap(icon))
            .setIntent(intent)
            .build()
    }

    private fun pinShortcut(s: Site) {
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(this)) {
            AlertDialog.Builder(this)
                .setTitle(R.string.launcher_no_shortcuts_title)
                .setMessage(getString(R.string.launcher_no_shortcuts_msg, deepLink(s)))
                .setPositiveButton(R.string.copy_link) { _, _ -> copyDeepLink(s) }
                .setNegativeButton(R.string.close, null)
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
        Toast.makeText(this, getString(R.string.copied, deepLink(s)), Toast.LENGTH_LONG).show()
    }

    // ---- small view builders ----

    private fun sectionHeader(title: String, onAdd: (() -> Unit)?): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(64)
            setPadding(dp(4), dp(16), 0, dp(4))
        }
        row.addView(Ui.text(this, title, 18f, Ui.TEXT, bold = true), LinearLayout.LayoutParams(0, WRAP, 1f))
        if (onAdd != null) {
            row.addView(Ui.text(this, getString(R.string.add), 15f, Ui.ACCENT, bold = true).apply {
                setPadding(dp(14), dp(10), dp(14), dp(10))
                background = Ui.ripple(this@MainActivity)
                setOnClickListener { onAdd() }
            })
        }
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
        row.addView(Ui.iconButton(this, R.drawable.ic_more, getString(R.string.more), Ui.SUBTLE) { onMore() })
        return LinearLayout(this).apply {
            setPadding(0, dp(4), 0, dp(4))
            addView(row, LinearLayout.LayoutParams(MATCH, WRAP))
        }
    }
}
