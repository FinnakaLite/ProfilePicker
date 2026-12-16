package com.profilepicker.app

import android.annotation.SuppressLint
import android.app.Dialog
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.os.Message
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity

/** Shows one web app inside one person's isolated WebView profile. */
class BrowserActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_PROFILE = "profileId"
    }

    private lateinit var profile: UserProfile
    private lateinit var homeUrl: String
    private lateinit var siteName: String
    private lateinit var web: WebView
    private lateinit var progress: ProgressBar
    private lateinit var keyboard: ScannerKeyboard
    private lateinit var keyboardButton: ImageView
    private var popup: Dialog? = null
    private var fileCallback: ValueCallback<Array<Uri>>? = null

    private val fileChooser = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        fileCallback?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data))
        fileCallback = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val p = Store.profile(this, intent.getStringExtra(EXTRA_PROFILE))
        val url = intent.getStringExtra(PickerActivity.EXTRA_URL)
        if (p == null || url.isNullOrBlank()) {
            finish()
            return
        }
        profile = p
        homeUrl = url
        siteName = intent.getStringExtra(PickerActivity.EXTRA_NAME) ?: Ui.hostOf(url)

        WebProfiles.beforeOpen(this, profile)
        window.statusBarColor = Ui.darken(profile.color)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setBackgroundColor(profile.color)
        }
        web = newWebView(allowPopups = true)
        keyboard = ScannerKeyboard(web, profile.keyboardOff, window)
        root.addView(buildBar(), LinearLayout.LayoutParams(MATCH, dp(52)))
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            isIndeterminate = false
            progressTintList = ColorStateList.valueOf(Color.WHITE)
            visibility = View.INVISIBLE
        }
        root.addView(progress, LinearLayout.LayoutParams(MATCH, dp(3)))

        web.webViewClient = Client(keyboard)
        web.webChromeClient = Chrome()
        web.setDownloadListener { u, ua, cd, mime, _ -> download(u, ua, cd, mime) }
        root.addView(web, LinearLayout.LayoutParams(MATCH, 0, 1f))
        setContentView(root)

        if (savedInstanceState == null || web.restoreState(savedInstanceState) == null) {
            web.loadUrl(homeUrl)
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (web.canGoBack()) web.goBack() else finish()
            }
        })
    }

    private fun buildBar(): View {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(profile.color)
            setPadding(dp(2), 0, dp(2), 0)
        }
        bar.addView(Ui.iconButton(this, R.drawable.ic_back, getString(R.string.browser_back)) { if (web.canGoBack()) web.goBack() })

        // Tapping who-you-are also switches profile.
        val who = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.ripple(this@BrowserActivity)
            setOnClickListener { switchProfile() }
        }
        who.addView(ImageView(this).apply {
            setImageBitmap(Ui.avatar(Ui.initials(profile.name), Ui.darken(profile.color, 0.6f), dp(32)))
        }, LinearLayout.LayoutParams(dp(32), dp(32)).apply { marginEnd = dp(8) })
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(Ui.text(this, profile.name, 15f, Color.WHITE, bold = true).apply {
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END
        })
        texts.addView(Ui.text(this, siteName, 12f, 0xCCFFFFFF.toInt()).apply {
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END
        })
        who.addView(texts, LinearLayout.LayoutParams(0, WRAP, 1f))
        bar.addView(who, LinearLayout.LayoutParams(0, MATCH, 1f))

        keyboardButton = Ui.iconButton(this, R.drawable.ic_keyboard, "") { toggleKeyboard() }
        showKeyboardState()
        bar.addView(keyboardButton)
        bar.addView(Ui.iconButton(this, R.drawable.ic_home, getString(R.string.browser_home)) { web.loadUrl(homeUrl) })
        bar.addView(Ui.iconButton(this, R.drawable.ic_refresh, getString(R.string.browser_reload)) { web.reload() })
        bar.addView(Ui.iconButton(this, R.drawable.ic_switch, getString(R.string.browser_switch)) { switchProfile() })
        return bar
    }

    /** Flips scanner mode and saves it in this person's profile, so it sticks next time. */
    private fun toggleKeyboard() {
        val latest = Store.profile(this, profile.id) ?: profile
        profile = latest.copy(keyboardOff = !profile.keyboardOff)
        Store.upsertProfile(this, profile)
        keyboard.set(profile.keyboardOff)
        showKeyboardState()
        Toast.makeText(
            this,
            if (profile.keyboardOff) R.string.keyboard_off_toast else R.string.keyboard_on_toast,
            Toast.LENGTH_SHORT,
        ).show()
    }

    private fun showKeyboardState() {
        keyboardButton.setImageResource(if (profile.keyboardOff) R.drawable.ic_keyboard_off else R.drawable.ic_keyboard)
        keyboardButton.contentDescription =
            getString(if (profile.keyboardOff) R.string.keyboard_turn_on else R.string.keyboard_turn_off)
    }

    private fun switchProfile() {
        startActivity(
            Intent(this, PickerActivity::class.java)
                .putExtra(PickerActivity.EXTRA_URL, homeUrl)
                .putExtra(PickerActivity.EXTRA_NAME, siteName)
        )
        finish()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun newWebView(allowPopups: Boolean): WebView {
        val w = WebView(this)
        WebProfiles.attach(w, profile) // must happen before anything else touches the WebView
        w.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = true
            displayZoomControls = false
            mediaPlaybackRequiresUserGesture = false
            javaScriptCanOpenWindowsAutomatically = true
            // Lets Microsoft "sign in with a popup" flows work; nested popups open in place.
            setSupportMultipleWindows(allowPopups)
        }
        WebProfiles.cookieManager(profile).apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(w, true) // needed for silent SSO token refresh in iframes
        }
        return w
    }

    /** Keeps web links inside the app; hands mailto:, tel:, intent: and app links to Android. */
    private fun handleNonWeb(view: WebView, uri: Uri): Boolean {
        when (uri.scheme?.lowercase()) {
            "http", "https", "about", "data", "blob", "javascript", "file", null -> return false
        }
        val intent = try {
            if (uri.scheme.equals("intent", ignoreCase = true)) Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME)
            else Intent(Intent.ACTION_VIEW, uri)
        } catch (e: Exception) {
            return true
        }
        intent.addCategory(Intent.CATEGORY_BROWSABLE)
        intent.component = null
        intent.selector = null
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            val fallback = intent.getStringExtra("browser_fallback_url")
            if (fallback != null) view.loadUrl(fallback)
            else Toast.makeText(this, R.string.no_app_for_link, Toast.LENGTH_SHORT).show()
        }
        return true
    }

    private inner class Client(private val kb: ScannerKeyboard) : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
            handleNonWeb(view, request.url)

        override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) {
            kb.onUrl(url)
        }

        override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
            kb.onUrl(url) // also catches single-page-app navigation
        }

        override fun onPageFinished(view: WebView, url: String?) {
            kb.onUrl(url)
            kb.onPageLoaded()
        }
    }

    private inner class Chrome : WebChromeClient() {
        override fun onProgressChanged(view: WebView, newProgress: Int) {
            progress.progress = newProgress
            progress.visibility = if (newProgress < 100) View.VISIBLE else View.INVISIBLE
        }

        override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message): Boolean {
            openPopup(resultMsg)
            return true
        }

        override fun onShowFileChooser(
            webView: WebView?,
            filePathCallback: ValueCallback<Array<Uri>>?,
            fileChooserParams: FileChooserParams?,
        ): Boolean {
            if (filePathCallback == null || fileChooserParams == null) return false
            fileCallback?.onReceiveValue(null)
            fileCallback = filePathCallback
            return try {
                fileChooser.launch(fileChooserParams.createIntent())
                true
            } catch (e: ActivityNotFoundException) {
                fileCallback = null
                false
            }
        }
    }

    /** window.open() (e.g. Microsoft sign-in popups) in a full-screen dialog, same profile. */
    private fun openPopup(resultMsg: Message) {
        popup?.dismiss()
        val pw = newWebView(allowPopups = false)
        pw.webViewClient = Client(ScannerKeyboard(pw, profile.keyboardOff))
        val dialog = Dialog(this, android.R.style.Theme_Material_Light_NoActionBar)
        pw.webChromeClient = object : WebChromeClient() {
            override fun onCloseWindow(window: WebView?) {
                dialog.dismiss()
            }
        }

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setBackgroundColor(profile.color)
        }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(profile.color)
            setPadding(dp(16), 0, dp(2), 0)
        }
        bar.addView(Ui.text(this, getString(R.string.popup_title, profile.name), 15f, Color.WHITE, bold = true),
            LinearLayout.LayoutParams(0, WRAP, 1f))
        bar.addView(Ui.iconButton(this, R.drawable.ic_close, getString(R.string.close)) { dialog.dismiss() })
        box.addView(bar, LinearLayout.LayoutParams(MATCH, dp(52)))
        box.addView(pw, LinearLayout.LayoutParams(MATCH, 0, 1f))

        dialog.setContentView(box)
        dialog.window?.setLayout(MATCH, MATCH)
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        dialog.setOnKeyListener { _, keyCode, event ->
            if (keyCode == KeyEvent.KEYCODE_BACK && pw.canGoBack()) {
                if (event.action == KeyEvent.ACTION_UP) pw.goBack()
                true
            } else false
        }
        dialog.setOnDismissListener {
            (pw.parent as? ViewGroup)?.removeView(pw)
            pw.stopLoading()
            pw.destroy()
            if (popup === dialog) popup = null
        }
        popup = dialog
        dialog.show()

        (resultMsg.obj as WebView.WebViewTransport).webView = pw
        resultMsg.sendToTarget()
    }

    private fun download(url: String, userAgent: String?, contentDisposition: String?, mime: String?) {
        if (!URLUtil.isNetworkUrl(url)) {
            Toast.makeText(this, R.string.download_unsupported, Toast.LENGTH_SHORT).show()
            return
        }
        try {
            val fileName = URLUtil.guessFileName(url, contentDisposition, mime)
            val req = DownloadManager.Request(Uri.parse(url)).apply {
                WebProfiles.cookieManager(profile).getCookie(url)?.let { addRequestHeader("Cookie", it) }
                if (userAgent != null) addRequestHeader("User-Agent", userAgent)
                setMimeType(mime)
                setTitle(fileName)
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
            }
            (getSystemService(DOWNLOAD_SERVICE) as DownloadManager).enqueue(req)
            Toast.makeText(this, getString(R.string.downloading, fileName), Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, getString(R.string.download_failed, e.message ?: ""), Toast.LENGTH_LONG).show()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (::web.isInitialized) web.saveState(outState)
    }

    override fun onPause() {
        super.onPause()
        if (::profile.isInitialized) WebProfiles.cookieManager(profile).flush()
    }

    override fun onDestroy() {
        popup?.dismiss()
        if (::web.isInitialized) {
            (web.parent as? ViewGroup)?.removeView(web)
            web.stopLoading()
            web.destroy()
        }
        super.onDestroy()
    }
}
