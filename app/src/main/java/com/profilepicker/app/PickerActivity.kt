package com.profilepicker.app

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

/**
 * "Open <app> as…" screen. Every home-screen shortcut lands here, so the device
 * always asks who is using it before the web app opens.
 */
class PickerActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_SITE_ID = "siteId"
        const val EXTRA_SITE = "site"
        const val EXTRA_URL = "url"
        const val EXTRA_NAME = "name"
        /** Launcher stub slot (1..4): see [Store.findSlot]. */
        const val EXTRA_SLOT = "slot"
        const val DEEP_LINK_SCHEME = "profilepicker"

        private const val TILE_HEIGHT_DP = 140
        private const val AVATAR_DP = 60
    }

    private var url = ""
    private var siteName = ""
    /** A url= address was refused because the policy doesn't allow web apps of people's own. */
    private var urlBlocked = false
    private lateinit var grid: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The policy is applied when the app starts, but the process may have been alive since
        // (a policy file changed, or a policy broadcast was missed): re-read it so the web app
        // opened is the one the policy names now. Cheap, and it only writes when it changed.
        ManagedConfig.sync(applicationContext)
        val resolved = try {
            resolveTarget()
        } catch (e: RuntimeException) {
            // This screen is exported: another app can send extras that can't be read
            // (e.g. BadParcelableException). Treat that as "nothing to open", not a crash.
            Log.w("PickerActivity", "Unreadable launch intent", e)
            false
        }
        if (!resolved) {
            // Say so once and close, leaving whatever was in front (the launcher) there.
            // No settings screen: on a kiosk that would expose settings and could start
            // the "Add to home screen" prompts.
            val slot = runCatching { requestedSlot() }.getOrNull()
            val msg = when {
                slot != null -> getString(R.string.picker_missing_slot, slot)
                urlBlocked -> getString(R.string.picker_url_blocked)
                else -> getString(R.string.picker_missing_site)
            }
            Toast.makeText(applicationContext, msg, Toast.LENGTH_LONG).show()
            finish()
            return
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setBackgroundColor(Ui.ACCENT)
        }
        root.addView(Ui.header(this, getString(R.string.picker_title, siteName), getString(R.string.picker_subtitle)))

        val scroll = ScrollView(this).apply { setBackgroundColor(Ui.BG) }
        grid = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(10), dp(10), dp(10))
        }
        scroll.addView(grid)
        root.addView(scroll, LinearLayout.LayoutParams(MATCH, 0, 1f))

        val manage = Ui.centeredText(this, getString(R.string.picker_manage), 15f, Ui.ACCENT, bold = true).apply {
            setPadding(0, dp(16), 0, dp(16))
            setBackgroundColor(Ui.CARD)
            foreground = Ui.ripple(this@PickerActivity)
            setOnClickListener { startActivity(Intent(this@PickerActivity, MainActivity::class.java)) }
        }
        root.addView(manage, LinearLayout.LayoutParams(MATCH, WRAP))
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        if (::grid.isInitialized) render()
    }

    /**
     * The launcher-stub slot asked for, from profilepicker://open?slot=N or an extra "slot"
     * (string or int). Null when there is none or it is not a positive number.
     */
    private fun requestedSlot(): Int? {
        val data = intent.data
        val raw: Any? = if (data != null && data.scheme == DEEP_LINK_SCHEME) {
            data.getQueryParameter(EXTRA_SLOT)
        } else {
            @Suppress("DEPRECATION")
            intent.extras?.get(EXTRA_SLOT)
        }
        return raw?.toString()?.trim()?.toIntOrNull()?.takeIf { it >= 1 }
    }

    /** Works out which web app to open from a shortcut, a deep link, a launcher tile or an in-app intent. */
    private fun resolveTarget(): Boolean {
        // Launcher stubs send slot=N (and site=N, only for Profile Picker versions that predate
        // slot=). slot= wins and is never mixed with site=, so names and ids stay unambiguous.
        requestedSlot()?.let { slot ->
            val s = Store.findSlot(this, slot) ?: return false
            url = s.url; siteName = s.name
            return true
        }
        intent.getStringExtra(EXTRA_SITE_ID)?.let { id ->
            val s = Store.site(this, id) ?: return false
            url = s.url; siteName = s.name
            return true
        }
        // Managed launchers (e.g. Zebra Enterprise Home Screen) can start this screen with an
        // extra "site" holding the web app's name or id.
        intent.getStringExtra(EXTRA_SITE)?.let { key ->
            val s = Store.findSite(this, key) ?: return false
            url = s.url; siteName = s.name
            return true
        }
        val data = intent.data
        if (data != null && data.scheme == DEEP_LINK_SCHEME) {
            data.getQueryParameter("site")?.let { key ->
                val s = Store.findSite(this, key)
                if (s != null) {
                    url = s.url; siteName = s.name
                    return true
                }
            }
            val u = data.getQueryParameter("url") ?: return false
            return useUrl(u, data.getQueryParameter("name"))
        }
        val u = intent.getStringExtra(EXTRA_URL) ?: return false
        return useUrl(u, intent.getStringExtra(EXTRA_NAME))
    }

    /**
     * A web address from a url= link or another app (always made http/https). With
     * allow_user_webapps=false only the addresses of web apps already set up in the app are
     * accepted, so a link or another app can't open any site it likes.
     */
    private fun useUrl(raw: String, name: String?): Boolean {
        val u = Ui.normalizeUrl(raw)
        if (!Store.policyFlags(this).allowUserSites && Store.sites(this).none { it.url == u }) {
            urlBlocked = true
            return false
        }
        url = u
        siteName = name ?: Ui.hostOf(u)
        return true
    }

    private fun render() {
        grid.removeAllViews()
        val profiles = Store.profiles(this)
        if (profiles.isEmpty()) {
            grid.addView(Ui.centeredText(this, getString(R.string.picker_empty), 16f, Ui.SUBTLE).apply {
                maxLines = 3
                setPadding(dp(8), dp(8), dp(8), dp(12))
            })
        }

        val tiles = profiles.map { p -> profileTile(p) } + newProfileTile()
        tiles.chunked(2).forEach { pair ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            pair.forEach { row.addView(it, cellParams()) }
            // Keep a lone last tile at half width, same as the others.
            if (pair.size == 1) row.addView(View(this), cellParams())
            grid.addView(row, LinearLayout.LayoutParams(MATCH, WRAP))
        }
    }

    private fun cellParams() = LinearLayout.LayoutParams(0, dp(TILE_HEIGHT_DP), 1f).apply {
        setMargins(dp(6), dp(6), dp(6), dp(6))
    }

    private fun profileTile(p: UserProfile): LinearLayout {
        val t = baseTile(Ui.rounded(Ui.CARD, dp(16), p.color, dp(2)))
        fillTile(t, Ui.avatar(Ui.initials(p.name), p.color, dp(AVATAR_DP)), p.name, Ui.TEXT, showPin = p.hasPin)
        t.contentDescription = p.name
        t.setOnClickListener { Dialogs.withPin(this, p) { open(p) } }
        return t
    }

    private fun newProfileTile(): LinearLayout {
        val bg = Ui.rounded(Ui.CARD, dp(16)).apply {
            setStroke(dp(2), Ui.ACCENT, dp(8).toFloat(), dp(6).toFloat())
        }
        val t = baseTile(bg)
        fillTile(t, Ui.plusBadge(Ui.ACCENT, Ui.ACCENT_SOFT, dp(AVATAR_DP)), getString(R.string.new_profile), Ui.ACCENT, showPin = false)
        t.setOnClickListener { Dialogs.editProfile(this, null) { p -> open(p) } }
        return t
    }

    /**
     * Every tile has the same three rows (badge, name, PIN line), and the PIN line is only
     * hidden, not removed, so badges and names line up across the whole grid.
     */
    private fun fillTile(t: LinearLayout, badge: android.graphics.Bitmap, label: String, labelColor: Int, showPin: Boolean) {
        t.addView(ImageView(this).apply { setImageBitmap(badge) }, LinearLayout.LayoutParams(dp(AVATAR_DP), dp(AVATAR_DP)))
        t.addView(Ui.centeredText(this, label, 17f, labelColor, bold = true).apply {
            setPadding(dp(8), dp(10), dp(8), 0)
        })
        t.addView(Ui.pinLabel(this).apply {
            setPadding(0, dp(4), 0, 0)
            visibility = if (showPin) View.VISIBLE else View.INVISIBLE
        })
    }

    private fun baseTile(bg: android.graphics.drawable.Drawable) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        background = bg
        foreground = Ui.ripple(this@PickerActivity)
        isClickable = true
        isFocusable = true
    }

    private fun open(p: UserProfile) {
        startActivity(
            Intent(this, BrowserActivity::class.java)
                // A launcher tile or link (no CLEAR_TASK) puts this screen on top of the previous
                // person's web app; close that one, so Back can't land in their session.
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(BrowserActivity.EXTRA_PROFILE, p.id)
                .putExtra(EXTRA_URL, url)
                .putExtra(EXTRA_NAME, siteName)
        )
        finish()
    }
}
