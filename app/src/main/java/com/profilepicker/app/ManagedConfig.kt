package com.profilepicker.app

import android.content.Context
import android.content.RestrictionsManager
import android.os.Bundle
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Reads the MDM policy and keeps the app in step with it.
 *
 * Where the policy comes from, first match wins:
 *  1. Android managed configuration ("app config" in Intune, Workspace ONE, SOTI, Google
 *     admin, etc.), declared in res/xml/app_restrictions.xml.
 *  2. A JSON file the MDM drops on the device, for MDMs that can push files but not
 *     managed configuration (e.g. Zebra StageNow, SOTI file sync):
 *        /sdcard/Android/data/com.profilepicker.app/files/managed_config.json
 *        /enterprise/usr/profilepicker/managed_config.json   (Zebra persistent folder)
 *
 * Policy keys (same names in managed configuration and in the JSON file):
 *   webapps              list of { name, url, id? }   (bundle_array in managed config)
 *   webapps_list         text alternative: a JSON array, or one "Name | https://url" per line
 *   allow_user_webapps   bool, default true:  may people add their own web apps?
 *   prompt_add_shortcuts bool, default true:  ask the launcher to pin new managed web apps
 *   pin_app_icon         bool, default true:  also pin a Profile Picker icon
 */
object ManagedConfig {

    private const val TAG = "ManagedConfig"
    const val FILE_NAME = "managed_config.json"
    private const val ZEBRA_PERSISTENT_FILE = "/enterprise/usr/profilepicker/$FILE_NAME"

    const val K_WEBAPPS = "webapps"
    const val K_WEBAPPS_LIST = "webapps_list"
    const val K_ALLOW_USER = "allow_user_webapps"
    const val K_PROMPT = "prompt_add_shortcuts"
    const val K_PIN_APP = "pin_app_icon"

    data class WebApp(val id: String?, val name: String, val url: String)

    data class Policy(
        val source: String,
        val webApps: List<WebApp>,
        val allowUserWebApps: Boolean,
        val promptAddShortcuts: Boolean,
        val pinAppIcon: Boolean,
    )

    /** Set by the screen that is showing, so it can redraw when the policy changes. */
    var onChanged: (() -> Unit)? = null

    @Volatile
    var lastPolicy: Policy? = null
        private set

    /**
     * Reads the policy and applies it. Safe to call often: it only writes when something changed.
     * Never throws: it runs at app start, so an exception here would crash every launch.
     */
    @Synchronized
    fun sync(c: Context) {
        val policy = try {
            read(c)
        } catch (e: Exception) {
            // An unreadable policy (half-copied file, bad JSON) is not "no policy": keep the
            // web apps from the last good read instead of removing them all.
            Log.w(TAG, "Could not read the MDM policy; keeping the current web apps", e)
            return
        }
        lastPolicy = policy
        try {
            apply(c, policy)
        } catch (e: Exception) {
            Log.w(TAG, "Could not apply the MDM policy", e)
        }
    }

    // ---- reading ----

    fun read(c: Context): Policy? = fromRestrictions(c) ?: fromFile(c)

    private fun fromRestrictions(c: Context): Policy? {
        val rm = c.getSystemService(Context.RESTRICTIONS_SERVICE) as? RestrictionsManager ?: return null
        val b = rm.applicationRestrictions ?: return null
        if (listOf(K_WEBAPPS, K_WEBAPPS_LIST, K_ALLOW_USER, K_PROMPT, K_PIN_APP).none { b.containsKey(it) }) return null

        val apps = mutableListOf<WebApp>()
        @Suppress("DEPRECATION")
        val webapps = b.get(K_WEBAPPS)
        if (webapps is String) {
            apps += parseList(webapps) // consoles that only offer text fields
        } else {
            bundleList(b, K_WEBAPPS).forEach { e ->
                webApp(text(e, "id"), text(e, "name"), text(e, "url"))?.let { apps += it }
            }
        }
        text(b, K_WEBAPPS_LIST)?.let { apps += parseList(it) }
        return Policy(
            source = "managed configuration",
            webApps = apps,
            allowUserWebApps = bool(b, K_ALLOW_USER, true),
            promptAddShortcuts = bool(b, K_PROMPT, true),
            pinAppIcon = bool(b, K_PIN_APP, true),
        )
    }

    private fun fromFile(c: Context): Policy? {
        val candidates = listOfNotNull(c.getExternalFilesDir(null)?.let { File(it, FILE_NAME) }, File(ZEBRA_PERSISTENT_FILE))
        val file = candidates.firstOrNull { runCatching { it.isFile && it.canRead() }.getOrDefault(false) } ?: return null
        val text = file.readText().trim()
        if (text.startsWith("[")) {
            return Policy(file.path, parseJsonArray(JSONArray(text)), true, true, true)
        }
        val o = JSONObject(text)
        val apps = mutableListOf<WebApp>()
        when (val v = o.opt(K_WEBAPPS)) {
            is JSONArray -> apps += parseJsonArray(v)
            is String -> apps += parseList(v)
        }
        o.optString(K_WEBAPPS_LIST, "").takeIf { it.isNotBlank() }?.let { apps += parseList(it) }
        return Policy(
            source = file.path,
            webApps = apps,
            allowUserWebApps = o.optBoolean(K_ALLOW_USER, true),
            promptAddShortcuts = o.optBoolean(K_PROMPT, true),
            pinAppIcon = o.optBoolean(K_PIN_APP, true),
        )
    }

    /** MDMs hand bundle arrays over as Parcelable[] or as an ArrayList, depending on vendor. */
    @Suppress("DEPRECATION")
    private fun bundleList(b: Bundle, key: String): List<Bundle> = when (val v = b.get(key)) {
        is Array<*> -> v.filterIsInstance<Bundle>()
        is List<*> -> v.filterIsInstance<Bundle>()
        is Bundle -> listOf(v)
        else -> emptyList()
    }

    /**
     * A value typed as text in the console. Some MDMs send what looks like a number (an id of
     * 1) as an Integer/Long; Bundle.getString would return null for those, so the id would be
     * silently lost. Whole numbers are written without a decimal part ("1", not "1.0").
     */
    @Suppress("DEPRECATION")
    private fun text(b: Bundle, key: String): String? = textOf(b.get(key))

    private fun textOf(v: Any?): String? = when (v) {
        null, JSONObject.NULL -> null
        is String -> v
        is Double -> if (v % 1.0 == 0.0 && Math.abs(v) < 1e15) v.toLong().toString() else v.toString()
        is Float -> textOf(v.toDouble())
        is Number, is Boolean -> v.toString()
        else -> null
    }

    /** Some MDMs send booleans as "true"/"false" strings. */
    @Suppress("DEPRECATION")
    private fun bool(b: Bundle, key: String, default: Boolean): Boolean = when (val v = b.get(key)) {
        is Boolean -> v
        is String -> v.trim().equals("true", ignoreCase = true) || v.trim() == "1"
        else -> default
    }

    /** "webapps_list": a JSON array, or one web app per line as "Name | https://url". */
    fun parseList(text: String): List<WebApp> {
        val t = text.trim()
        if (t.isEmpty()) return emptyList()
        if (t.startsWith("[")) return parseJsonArray(JSONArray(t))
        return t.lines().mapNotNull { line ->
            val l = line.trim()
            if (l.isEmpty() || l.startsWith("#")) return@mapNotNull null
            val parts = l.split("|").map { it.trim() }
            when (parts.size) {
                1 -> webApp(null, null, parts[0])
                else -> webApp(parts.getOrNull(2), parts[0], parts[1])
            }
        }
    }

    private fun parseJsonArray(arr: JSONArray): List<WebApp> = (0 until arr.length()).mapNotNull { i ->
        val o = arr.optJSONObject(i) ?: return@mapNotNull null
        webApp(textOf(o.opt("id")), textOf(o.opt("name")), textOf(o.opt("url")))
    }

    private fun webApp(id: String?, name: String?, url: String?): WebApp? {
        if (url.isNullOrBlank()) return null
        val u = Ui.normalizeUrl(url)
        return WebApp(id?.trim()?.ifBlank { null }, name?.trim().orEmpty().ifBlank { Ui.hostOf(u) }, u)
    }

    // ---- applying ----

    private fun apply(c: Context, policy: Policy?) {
        val wanted = toSites(policy?.webApps.orEmpty())
        val all = Store.sites(c)
        val current = all.filter { it.managed }

        val removed = current.filter { old -> wanted.none { it.id == old.id } }
        val changed = wanted.filter { it !in current }

        if (removed.isNotEmpty() || changed.isNotEmpty()) {
            Store.saveSites(c, all.filter { !it.managed } + wanted)
            Shortcuts.disable(c, removed.map { Shortcuts.id(it) })
            Shortcuts.update(c, changed)
        }

        val flags = if (policy == null) Store.PolicyFlags(allowUserSites = true, promptShortcuts = true, pinAppIcon = false)
        else Store.PolicyFlags(policy.allowUserWebApps, policy.promptAddShortcuts, policy.pinAppIcon)
        val flagsChanged = flags != Store.policyFlags(c)
        if (flagsChanged) Store.setPolicyFlags(c, flags)
        Shortcuts.publishDynamic(c)

        // A switch alone (e.g. allow_user_webapps) also changes the settings screen (+ Add, Edit).
        if (removed.isNotEmpty() || changed.isNotEmpty() || flagsChanged) onChanged?.invoke()
    }

    /**
     * Gives each managed web app a stable id, from its "id" if the policy sets one, otherwise
     * from its name. A stable id means renaming or re-pointing a web app in the policy
     * updates the existing home-screen icon instead of leaving a dead one behind.
     * Each one also remembers its position in the policy, for the launcher stubs' fallback.
     */
    private fun toSites(apps: List<WebApp>): List<Site> {
        val used = mutableSetOf<String>()
        return apps.mapIndexed { i, a ->
            val base = managedId(a.id ?: a.name)
            var id = base
            var n = 2
            while (!used.add(id)) id = "${base}_${n++}"
            Site(id, a.name, a.url, managed = true, policyIndex = i)
        }
    }

    /**
     * The id a managed web app with this policy "id" (or name) is stored under. Duplicates get
     * "_2", "_3" appended by [toSites], so this is always the id of the first one.
     */
    internal fun managedId(key: String): String = "mdm_" + slug(key).ifEmpty { "app" }

    private fun slug(s: String): String =
        s.lowercase().replace(Regex("[^a-z0-9æøå]+"), "-").trim('-')
}
