package com.profilepicker.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

/** A person using the device. Each one gets its own isolated WebView profile (cookies, storage). */
data class UserProfile(
    val id: String,
    val name: String,
    /** SHA-256 of the optional 4-digit PIN, or null when the profile has no PIN. */
    val pinHash: String?,
    val color: Int,
    /**
     * Scanner mode: the on-screen keyboard stays hidden in the web app so it doesn't cover the
     * screen while scanning. Sign-in pages still get the keyboard. Toggled from the browser bar.
     */
    val keyboardOff: Boolean = false,
) {
    val hasPin: Boolean get() = pinHash != null
    /** Name of the isolated WebView profile that holds this person's logins. */
    val webViewProfileName: String get() = "p_$id"
}

/**
 * A web app that can be opened (and pinned to the home screen).
 * [managed] web apps come from the MDM policy: the app keeps them in step with the policy,
 * and people can't edit or delete them on the device.
 * [policyIndex] is a managed web app's position in the policy (0 = first), used by the
 * launcher stubs' "Nth web app" fallback. -1 for web apps added on the device.
 */
data class Site(
    val id: String,
    val name: String,
    val url: String,
    val managed: Boolean = false,
    val policyIndex: Int = -1,
)

/** Tiny JSON-in-SharedPreferences store. Plenty for a handful of profiles and apps. */
object Store {
    private const val PREFS = "profile_picker"
    private const val K_PROFILES = "profiles"
    private const val K_SITES = "sites"
    private const val K_LAST_PROFILE = "last_profile"
    private const val K_ALLOW_USER_SITES = "policy_allow_user_sites"
    private const val K_PROMPT_SHORTCUTS = "policy_prompt_shortcuts"
    private const val K_PIN_APP_ICON = "policy_pin_app_icon"
    private const val K_ASKED_SHORTCUTS = "asked_shortcuts"
    private const val K_DYNAMIC_SIGNATURE = "dynamic_shortcuts_signature"

    val COLORS = intArrayOf(
        0xFF1F6FEB.toInt(), // blue
        0xFF2DA44E.toInt(), // green
        0xFFD9480F.toInt(), // orange
        0xFF8250DF.toInt(), // purple
        0xFFCF222E.toInt(), // red
        0xFF0E8A93.toInt(), // teal
        0xFFBF8700.toInt(), // amber
        0xFFC2185B.toInt(), // pink
        0xFF455A64.toInt(), // slate
        0xFF5D4037.toInt(), // brown
    )

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // ---- profiles ----

    fun profiles(c: Context): List<UserProfile> {
        val arr = JSONArray(prefs(c).getString(K_PROFILES, "[]"))
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            UserProfile(
                id = o.getString("id"),
                name = o.getString("name"),
                pinHash = if (o.isNull("pin")) null else o.getString("pin").ifEmpty { null },
                color = o.optInt("color", COLORS[0]),
                keyboardOff = o.optBoolean("keyboardOff", false),
            )
        }.sortedBy { it.name.lowercase() }
    }

    fun profile(c: Context, id: String?): UserProfile? =
        if (id == null) null else profiles(c).firstOrNull { it.id == id }

    fun upsertProfile(c: Context, p: UserProfile) =
        saveProfiles(c, profiles(c).filter { it.id != p.id } + p)

    fun deleteProfile(c: Context, id: String) =
        saveProfiles(c, profiles(c).filter { it.id != id })

    fun nextColor(c: Context): Int {
        val used = profiles(c).map { it.color }.toSet()
        return COLORS.firstOrNull { it !in used } ?: COLORS[profiles(c).size % COLORS.size]
    }

    private fun saveProfiles(c: Context, list: List<UserProfile>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(
                JSONObject()
                    .put("id", it.id)
                    .put("name", it.name)
                    .put("pin", it.pinHash ?: JSONObject.NULL)
                    .put("color", it.color)
                    .put("keyboardOff", it.keyboardOff)
            )
        }
        prefs(c).edit().putString(K_PROFILES, arr.toString()).apply()
    }

    fun hashPin(pin: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest("profilepicker:$pin".toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }
    }

    // ---- sites ----

    fun sites(c: Context): List<Site> {
        val arr = JSONArray(prefs(c).getString(K_SITES, "[]"))
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Site(
                o.getString("id"), o.getString("name"), o.getString("url"),
                o.optBoolean("managed", false), o.optInt("policyIndex", -1),
            )
        }.sortedWith(compareBy<Site>({ !it.managed }, { it.name.lowercase() }))
    }

    fun site(c: Context, id: String?): Site? =
        if (id == null) null else sites(c).firstOrNull { it.id == id }

    /**
     * Finds a site for an MDM-configured deep link or launcher tile (site=). The key may be
     * the stored id (e.g. "mdm_picking"), a managed web app's policy "id" (e.g. "picking", any
     * case, surrounding spaces ignored) or a web app's name (case-insensitive). Ids are checked
     * before names, so if one web app's name equals another's policy id, the id wins.
     */
    fun findSite(c: Context, idOrName: String): Site? {
        val key = idOrName.trim()
        if (key.isEmpty()) return null
        val all = sites(c)
        val managedId = ManagedConfig.managedId(key)
        return all.firstOrNull { it.id == idOrName }
            ?: all.firstOrNull { it.managed && it.id == managedId }
            ?: all.firstOrNull { it.name.equals(key, ignoreCase = true) }
    }

    /**
     * Finds the web app for launcher stub "Slot [slot]" (profilepicker://open?slot=N): the
     * managed web app whose policy "id" is N, otherwise the Nth managed web app in policy order
     * (1 = first). Only managed web apps count; null when there is no such web app.
     */
    fun findSlot(c: Context, slot: Int): Site? {
        if (slot < 1) return null
        val managed = sites(c).filter { it.managed }
        val byId = ManagedConfig.managedId(slot.toString())
        return managed.firstOrNull { it.id == byId }
            ?: managed.filter { it.policyIndex >= 0 }.sortedBy { it.policyIndex }.getOrNull(slot - 1)
    }

    fun upsertSite(c: Context, s: Site) = saveSites(c, sites(c).filter { it.id != s.id } + s)

    fun deleteSite(c: Context, id: String) = saveSites(c, sites(c).filter { it.id != id })

    fun saveSites(c: Context, list: List<Site>) {
        val arr = JSONArray()
        list.forEach {
            val o = JSONObject().put("id", it.id).put("name", it.name).put("url", it.url).put("managed", it.managed)
            if (it.policyIndex >= 0) o.put("policyIndex", it.policyIndex)
            arr.put(o)
        }
        prefs(c).edit().putString(K_SITES, arr.toString()).apply()
    }

    // ---- MDM policy switches (written by ManagedConfig) ----

    data class PolicyFlags(val allowUserSites: Boolean, val promptShortcuts: Boolean, val pinAppIcon: Boolean)

    fun policyFlags(c: Context) = PolicyFlags(
        allowUserSites = prefs(c).getBoolean(K_ALLOW_USER_SITES, true),
        promptShortcuts = prefs(c).getBoolean(K_PROMPT_SHORTCUTS, true),
        pinAppIcon = prefs(c).getBoolean(K_PIN_APP_ICON, false),
    )

    fun setPolicyFlags(c: Context, f: PolicyFlags) = prefs(c).edit()
        .putBoolean(K_ALLOW_USER_SITES, f.allowUserSites)
        .putBoolean(K_PROMPT_SHORTCUTS, f.promptShortcuts)
        .putBoolean(K_PIN_APP_ICON, f.pinAppIcon)
        .apply()

    /** Shortcut ids the app has already offered to pin by itself, so it only asks once. */
    fun askedShortcuts(c: Context): Set<String> =
        prefs(c).getStringSet(K_ASKED_SHORTCUTS, null)?.toSet() ?: emptySet()

    fun markShortcutAsked(c: Context, id: String) =
        prefs(c).edit().putStringSet(K_ASKED_SHORTCUTS, askedShortcuts(c) + id).apply()

    fun dynamicSignature(c: Context): String? = prefs(c).getString(K_DYNAMIC_SIGNATURE, null)

    fun setDynamicSignature(c: Context, sig: String) =
        prefs(c).edit().putString(K_DYNAMIC_SIGNATURE, sig).apply()

    // ---- fallback mode bookkeeping ----

    fun lastProfileId(c: Context): String? = prefs(c).getString(K_LAST_PROFILE, null)

    fun setLastProfileId(c: Context, id: String?) =
        prefs(c).edit().putString(K_LAST_PROFILE, id).apply()
}
