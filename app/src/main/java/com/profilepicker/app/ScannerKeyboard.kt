package com.profilepicker.app

import android.content.Context
import android.net.Uri
import android.view.Window
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.webkit.WebView
import androidx.webkit.ScriptHandler
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

/**
 * "Scanner mode": hides the on-screen keyboard in the web app without blocking input.
 *
 * Two layers:
 *  1. Every text field gets `inputmode="none"`, so tapping a field doesn't open the keyboard.
 *  2. The window is flagged as not using the on-screen keyboard ([WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM]),
 *     because the browser engine otherwise pops the keyboard back up as soon as key input arrives.
 * Fields still take focus, and hardware scanner input (Zebra DataWedge keystroke output,
 * Honeywell keyboard wedge, physical keys) keeps typing into them as normal.
 *
 * Sign-in pages (Microsoft, ADFS and similar) are always left alone, so people can type
 * their password even with the keyboard switched off.
 *
 * [window] is null for the sign-in popup: it shares the screen's window, which the screen's own
 * ScannerKeyboard un-blocks (via [setSuspended]) while the popup is open.
 */
class ScannerKeyboard(
    private val webView: WebView,
    private var off: Boolean,
    private val window: Window? = null,
) {

    private var handler: ScriptHandler? = null
    private var onSignInPage = false
    private var suspended = false

    init {
        register()
    }

    /** Call when the main frame starts loading or changes URL (also single-page app navigation). */
    fun onUrl(url: String?) {
        onSignInPage = isSignInHost(url?.let { Uri.parse(it).host })
        applyWindowFlag()
    }

    /** Re-applies the current state after a page load (covers WebViews without document-start scripts). */
    fun onPageLoaded() {
        webView.evaluateJavascript(script(off), null)
    }

    fun set(off: Boolean) {
        if (this.off == off) return
        this.off = off
        register() // for pages loaded from now on (all frames)
        webView.evaluateJavascript("window.__ppKb&&window.__ppKb($off)", null) // for the page on screen
        applyWindowFlag()
    }

    /** Lets the keyboard through while something else in the same window needs it (the sign-in popup). */
    fun setSuspended(suspended: Boolean) {
        this.suspended = suspended
        applyWindowFlag()
    }

    private fun applyWindowFlag() {
        val w = window ?: return
        val block = off && !onSignInPage && !suspended
        val flag = WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM
        val blocking = (w.attributes.flags and flag) != 0
        if (block == blocking) return
        val imm = webView.context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        if (block) {
            imm.hideSoftInputFromWindow(webView.windowToken, 0)
            w.addFlags(flag)
        } else {
            w.clearFlags(flag)
            imm.restartInput(webView)
        }
    }

    private fun register() {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return
        handler?.remove()
        handler = WebViewCompat.addDocumentStartJavaScript(webView, script(off), setOf("*"))
    }

    companion object {
        /** Hosts where the keyboard is never hidden: sign-in and MFA pages. Used by Kotlin and JS. */
        private const val SIGN_IN_PATTERN =
            """(^|\.)(login\.microsoftonline\.com|login\.microsoft\.com|login\.live\.com|account\.live\.com|login\.windows\.net|microsoftonline\.com|okta\.com|duosecurity\.com)$|^(login|logon|signin|sso|sts|adfs|auth|idp)\."""
        private const val SIGN_IN_HOSTS = "/$SIGN_IN_PATTERN/i"
        private val signInRegex = Regex(SIGN_IN_PATTERN, RegexOption.IGNORE_CASE)

        fun isSignInHost(host: String?): Boolean = host != null && signInRegex.containsMatchIn(host)

        fun script(off: Boolean) = """
(function(){
  var w = window;
  if (w.__ppKb) { w.__ppKb($off); return; }
  var SEL = 'input,textarea,[contenteditable]:not([contenteditable="false"])';
  var exempt = $SIGN_IN_HOSTS.test(location.hostname);
  var state = false;
  function apply(el) {
    if (!el || el.nodeType !== 1 || !el.matches || !el.matches(SEL)) return;
    if (state) {
      if (!el.hasAttribute('data-pp-im')) el.setAttribute('data-pp-im', el.getAttribute('inputmode') || '');
      if (el.getAttribute('inputmode') !== 'none') el.setAttribute('inputmode', 'none');
    } else if (el.hasAttribute('data-pp-im')) {
      var old = el.getAttribute('data-pp-im');
      el.removeAttribute('data-pp-im');
      if (old) el.setAttribute('inputmode', old); else el.removeAttribute('inputmode');
    }
  }
  function sweep(root) {
    if (!root || !root.querySelectorAll) return;
    var list = root.querySelectorAll(SEL);
    for (var i = 0; i < list.length; i++) apply(list[i]);
  }
  document.addEventListener('focusin', function(e) {
    apply(e.composedPath ? e.composedPath()[0] : e.target);
  }, true);
  new MutationObserver(function(muts) {
    if (!state) return;
    for (var i = 0; i < muts.length; i++) {
      var added = muts[i].addedNodes;
      for (var j = 0; j < added.length; j++) { apply(added[j]); sweep(added[j]); }
    }
  }).observe(document, { childList: true, subtree: true });
  w.__ppKb = function(on) {
    var next = !!on && !exempt;
    if (next === state) return;
    state = next;
    sweep(document);
    var a = document.activeElement;
    if (a && a.matches && a.matches(SEL)) { a.blur(); a.focus(); }
  };
  w.__ppKb($off);
})();
""".trimIndent()
    }
}
