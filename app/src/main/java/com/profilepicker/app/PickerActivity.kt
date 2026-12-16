package com.profilepicker.app

import android.content.Intent
import android.os.Bundle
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
        const val DEEP_LINK_SCHEME = "profilepicker"

        private const val TILE_HEIGHT_DP = 140
        private const val AVATAR_DP = 60
    }

    private var url = ""
    private var siteName = ""
    private lateinit var grid: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!resolveTarget()) {
            Toast.makeText(this, R.string.picker_missing_site, Toast.LENGTH_LONG).show()
            startActivity(Intent(this, MainActivity::class.java))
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

    /** Works out which web app to open from a shortcut, a deep link, a launcher tile or an in-app intent. */
    private fun resolveTarget(): Boolean {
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
            url = Ui.normalizeUrl(u)
            siteName = data.getQueryParameter("name") ?: Ui.hostOf(url)
            return true
        }
        val u = intent.getStringExtra(EXTRA_URL) ?: return false
        url = u
        siteName = intent.getStringExtra(EXTRA_NAME) ?: Ui.hostOf(u)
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
                .putExtra(BrowserActivity.EXTRA_PROFILE, p.id)
                .putExtra(EXTRA_URL, url)
                .putExtra(EXTRA_NAME, siteName)
        )
        finish()
    }
}
