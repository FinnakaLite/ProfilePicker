package com.profilepicker.app

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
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
        const val EXTRA_URL = "url"
        const val EXTRA_NAME = "name"
        const val DEEP_LINK_SCHEME = "profilepicker"
    }

    private var url = ""
    private var siteName = ""
    private lateinit var grid: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!resolveTarget()) {
            Toast.makeText(this, "This shortcut's web app no longer exists. Pick it again in Profile Picker.", Toast.LENGTH_LONG).show()
            startActivity(Intent(this, MainActivity::class.java))
            finish()
            return
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setBackgroundColor(Ui.ACCENT)
        }
        root.addView(Ui.header(this, "Open $siteName", "Who's using the scanner?"))

        val scroll = ScrollView(this).apply { setBackgroundColor(Ui.BG) }
        grid = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }
        scroll.addView(grid)
        root.addView(scroll, LinearLayout.LayoutParams(MATCH, 0, 1f))

        val manage = Ui.text(this, "Manage apps & profiles", 15f, Ui.ACCENT, bold = true).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(14), 0, dp(14))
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

    /** Works out which web app to open from a shortcut, a deep link or an in-app intent. */
    private fun resolveTarget(): Boolean {
        intent.getStringExtra(EXTRA_SITE_ID)?.let { id ->
            val s = Store.site(this, id) ?: return false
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
            grid.addView(Ui.text(this, "No profiles yet. Create yours to get started.", 16f, Ui.SUBTLE).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(8), 0, dp(16))
            })
        }

        val tiles = profiles.map { p -> tile(p) } + newProfileTile()
        tiles.chunked(2).forEach { pair ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            pair.forEach { t ->
                row.addView(t, LinearLayout.LayoutParams(0, dp(132), 1f).apply { setMargins(dp(6), dp(6), dp(6), dp(6)) })
            }
            if (pair.size == 1) row.addView(android.view.View(this), LinearLayout.LayoutParams(0, dp(132), 1f).apply { setMargins(dp(6), dp(6), dp(6), dp(6)) })
            grid.addView(row, LinearLayout.LayoutParams(MATCH, WRAP))
        }
    }

    private fun tile(p: UserProfile): LinearLayout {
        val t = baseTile(p.color)
        t.addView(ImageView(this).apply { setImageBitmap(Ui.avatar(Ui.initials(p.name), p.color, dp(56))) },
            LinearLayout.LayoutParams(dp(56), dp(56)))
        t.addView(Ui.text(this, p.name, 17f, Ui.TEXT, bold = true).apply {
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(dp(6), dp(8), dp(6), 0)
        })
        if (p.hasPin) t.addView(Ui.text(this, "🔒 PIN", 12f, Ui.SUBTLE))
        t.setOnClickListener { Dialogs.withPin(this, p) { open(p) } }
        return t
    }

    private fun newProfileTile(): LinearLayout {
        val t = baseTile(Ui.BORDER, dashed = true)
        t.addView(Ui.text(this, "+", 36f, Ui.ACCENT, bold = true))
        t.addView(Ui.text(this, "New profile", 16f, Ui.ACCENT, bold = true))
        t.setOnClickListener { Dialogs.editProfile(this, null) { p -> open(p) } }
        return t
    }

    private fun baseTile(stroke: Int, dashed: Boolean = false) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        background = Ui.rounded(Ui.CARD, dp(16), stroke, dp(2)).apply {
            if (dashed) setStroke(dp(2), Ui.ACCENT, dp(8).toFloat(), dp(6).toFloat())
        }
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
