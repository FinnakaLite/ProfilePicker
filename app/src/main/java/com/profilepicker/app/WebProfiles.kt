package com.profilepicker.app

import android.content.Context
import android.util.Log
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

/**
 * Keeps each person's logins apart.
 *
 * Normal mode (Android System WebView 123+): every person gets a real WebView *Profile*
 * with its own cookie jar, localStorage, IndexedDB, cache and service workers. Several
 * people can stay signed in to Microsoft at the same time and switching is instant.
 *
 * Fallback mode (old WebView): there is only one shared cookie jar, so when a different
 * person is picked than last time, all web data is wiped first. That still stops people
 * landing in someone else's account, but they will have to sign in again after a switch.
 */
object WebProfiles {

    /** False also when there is no usable WebView at all (checking loads it, which then throws). */
    val isolated: Boolean
        get() = try {
            WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)
        } catch (e: RuntimeException) {
            false
        }

    /** Call right after `WebView(context)` and before anything else touches the WebView. */
    fun attach(webView: WebView, p: UserProfile) {
        if (isolated) {
            ProfileStore.getInstance().getOrCreateProfile(p.webViewProfileName)
            WebViewCompat.setProfile(webView, p.webViewProfileName)
        }
    }

    fun cookieManager(p: UserProfile): CookieManager =
        if (isolated) ProfileStore.getInstance().getOrCreateProfile(p.webViewProfileName).cookieManager
        else CookieManager.getInstance()

    private fun webStorage(p: UserProfile): WebStorage =
        if (isolated) ProfileStore.getInstance().getOrCreateProfile(p.webViewProfileName).webStorage
        else WebStorage.getInstance()

    /** Fallback mode only: wipe the shared jar when someone else takes over the device. */
    fun beforeOpen(c: Context, p: UserProfile) {
        if (isolated) return
        if (Store.lastProfileId(c) != p.id) {
            wipeShared()
            Store.setLastProfileId(c, p.id)
        }
    }

    /** "Sign out everywhere" for one person: drops their cookies and site storage. */
    fun clearData(c: Context, p: UserProfile) {
        if (isolated) {
            cookieManager(p).removeAllCookies(null)
            cookieManager(p).flush()
            webStorage(p).deleteAllData()
        } else if (Store.lastProfileId(c) == p.id) {
            wipeShared()
        }
    }

    /** Removes the person's WebView profile from disk. */
    fun delete(c: Context, p: UserProfile) {
        if (isolated) {
            try {
                ProfileStore.getInstance().deleteProfile(p.webViewProfileName)
            } catch (e: Exception) {
                // Still in use by an open WebView: at least clear what is in it.
                clearData(c, p)
            }
        } else if (Store.lastProfileId(c) == p.id) {
            wipeShared()
            Store.setLastProfileId(c, null)
        }
    }

    private fun wipeShared() {
        try {
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
            WebStorage.getInstance().deleteAllData()
        } catch (e: RuntimeException) {
            // No usable WebView, so there is nothing it could show either. Settings (deleting
            // or signing out a profile) must keep working.
            Log.w("WebProfiles", "Could not clear web data", e)
        }
    }
}
