package com.profilepicker.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Bitmap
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

/** Settings: the web apps, the people, home-screen shortcuts and the app language. */
class MainActivity : AppCompatActivity() {

    private lateinit var content: LinearLayout

    // "Add to home screen" prompts are shown one at a time: request one, wait until the
    // launcher's confirmation is gone (our window gets focus back), then request the next.
    private val pinQueue = ArrayDeque<ShortcutInfoCompat>()
    private var waitingForPin = false
    private var lostFocusWhileWaiting = false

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
        ManagedConfig.sync(this) // picks up a policy file the MDM may have just dropped
        ManagedConfig.onChanged = { render() }
        render()
        autoPinNewManagedShortcuts()
    }

    override fun onPause() {
        super.onPause()
        ManagedConfig.onChanged = null
    }

    private fun render() {
        content.removeAllViews()

        if (!WebProfiles.isolated) {
            content.addView(notice(getString(R.string.warn_old_webview), Ui.WARN_TEXT, Ui.WARN_BG))
        }

        val flags = Store.policyFlags(this)
        val sites = Store.sites(this)
        val managedCount = sites.count { it.managed }

        if (ManagedConfig.lastPolicy != null) {
            content.addView(notice(getString(R.string.managed_notice, managedCount), Ui.TEXT, Ui.ACCENT_SOFT))
        }

        val missing = Shortcuts.missingManaged(this)
        if (missing.isNotEmpty()) {
            content.addView(actionCard(
                getString(R.string.shortcuts_missing_msg, missing.size),
                getString(R.string.shortcuts_missing_button),
            ) { startPinChain(missing) })
        }

        // ---- web apps ----
        content.addView(sectionHeader(
            getString(R.string.section_sites),
            if (!flags.allowUserSites) null else ({
                Dialogs.editSite(this, null) { s ->
                    render()
                    Dialogs.confirm(
                        this, getString(R.string.shortcut_ask_title), getString(R.string.shortcut_ask_msg, s.name),
                        getString(R.string.shortcut_add),
                    ) { pinShortcut(s) }
                }
            }),
        ))
        if (sites.isEmpty()) content.addView(hint(getString(R.string.hint_no_sites)))
        sites.forEach { s ->
            content.addView(row(
                Ui.avatar(Ui.initials(s.name), Ui.siteColor(s), dp(40)), s.name,
                if (s.managed) getString(R.string.managed_site_subtitle, Ui.hostOf(s.url)) else s.url,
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

    // ---- home-screen shortcuts from the MDM policy ----

    /** First time a managed web app shows up, ask the launcher to pin it. Never asks twice for the same one. */
    private fun autoPinNewManagedShortcuts() {
        if (waitingForPin || pinQueue.isNotEmpty()) return
        if (!Store.policyFlags(this).promptShortcuts) return
        val asked = Store.askedShortcuts(this)
        val fresh = Shortcuts.missingManaged(this).filter { it.id !in asked }
        if (fresh.isNotEmpty()) startPinChain(fresh)
    }

    private fun startPinChain(items: List<ShortcutInfoCompat>) {
        pinQueue.clear()
        pinQueue.addAll(items)
        waitingForPin = false
        pinNext()
    }

    private fun pinNext() {
        val next = pinQueue.removeFirstOrNull()
        if (next == null) {
            render()
            return
        }
        Store.markShortcutAsked(this, next.id)
        waitingForPin = Shortcuts.requestPin(this, next)
        lostFocusWhileWaiting = false
        if (!waitingForPin) {
            pinQueue.clear()
            render()
            return
        }
        checkSilentlyPinned(next.id, attemptsLeft = 10)
    }

    /**
     * Some launchers add the icon without showing a confirmation, so focus never moves away.
     * Move on only once Android reports the icon as pinned: a new request sent while the
     * launcher's confirmation is still on its way would replace that confirmation.
     */
    private fun checkSilentlyPinned(id: String, attemptsLeft: Int) {
        content.postDelayed({
            if (!waitingForPin || lostFocusWhileWaiting) return@postDelayed
            if (id in Shortcuts.pinnedIds(this)) {
                waitingForPin = false
                pinNext()
            } else if (attemptsLeft > 1) {
                checkSilentlyPinned(id, attemptsLeft - 1)
            } else {
                // Nothing happened. Stop here; the banner lets people try again.
                waitingForPin = false
                pinQueue.clear()
                render()
            }
        }, 1000)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!waitingForPin) return
        if (!hasFocus) {
            lostFocusWhileWaiting = true
        } else if (lostFocusWhileWaiting) {
            // The launcher's "Add to home screen" confirmation was answered.
            waitingForPin = false
            content.postDelayed({ pinNext() }, 300)
        }
    }

    // ---- language ----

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

    // ---- menus ----

    private fun siteMenu(s: Site) {
        val items = mutableListOf(
            getString(R.string.menu_open) to { openPicker(s) },
            getString(R.string.menu_add_home) to { pinShortcut(s) },
            getString(R.string.menu_copy_link) to { copyDeepLink(s) },
        )
        if (!s.managed) {
            // With allow_user_webapps=false, re-pointing an old web app would be adding a new one.
            if (Store.policyFlags(this).allowUserSites) items += getString(R.string.menu_edit) to {
                Dialogs.editSite(this, s) { updated -> Shortcuts.update(this, listOf(updated)); render() }
            }
            items += getString(R.string.delete) to {
                Dialogs.confirm(
                    this, getString(R.string.delete_title, s.name), getString(R.string.delete_site_msg),
                    getString(R.string.delete),
                ) {
                    Store.deleteSite(this, s.id)
                    Shortcuts.disable(this, listOf(Shortcuts.id(s)))
                    Shortcuts.publishDynamic(this)
                    render()
                }
            }
        }
        Dialogs.menu(this, if (s.managed) getString(R.string.managed_menu_title, s.name) else s.name, items)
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

    private fun pinShortcut(s: Site) {
        if (!Shortcuts.canPin(this)) {
            AlertDialog.Builder(this)
                .setTitle(R.string.launcher_no_shortcuts_title)
                .setMessage(getString(R.string.launcher_no_shortcuts_msg, Shortcuts.deepLink(s)))
                .setPositiveButton(R.string.copy_link) { _, _ -> copyDeepLink(s) }
                .setNegativeButton(R.string.close, null)
                .show()
            return
        }
        Shortcuts.requestPin(this, Shortcuts.info(this, s))
    }

    private fun copyDeepLink(s: Site) {
        val link = Shortcuts.deepLink(s)
        val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Deep link", link))
        Toast.makeText(this, getString(R.string.copied, link), Toast.LENGTH_LONG).show()
    }

    // ---- small view builders ----

    private fun notice(text: String, textColor: Int, bg: Int): View {
        val v = Ui.text(this, text, 14f, textColor).apply {
            background = Ui.rounded(bg, dp(12))
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        return LinearLayout(this).apply {
            setPadding(0, dp(12), 0, 0)
            addView(v, LinearLayout.LayoutParams(MATCH, WRAP))
        }
    }

    private fun actionCard(text: String, button: String, onClick: () -> Unit): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.rounded(Ui.CARD, dp(12), Ui.ACCENT, dp(2))
            setPadding(dp(14), dp(12), dp(14), dp(4))
        }
        card.addView(Ui.text(this, text, 14f, Ui.TEXT))
        card.addView(Ui.text(this, button, 15f, Ui.ACCENT, bold = true).apply {
            setPadding(0, dp(12), 0, dp(10))
            background = Ui.ripple(this@MainActivity)
            setOnClickListener { onClick() }
        })
        return LinearLayout(this).apply {
            setPadding(0, dp(12), 0, 0)
            addView(card, LinearLayout.LayoutParams(MATCH, WRAP))
        }
    }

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
