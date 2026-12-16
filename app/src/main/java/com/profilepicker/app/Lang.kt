package com.profilepicker.app

import android.content.Context
import android.content.res.Resources
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import java.util.Locale

/**
 * App language. By default the app follows the phone's language (Norwegian phones get
 * Norwegian, everything else gets English). The choice in settings overrides that, and
 * AppCompat remembers it across restarts.
 */
object Lang {

    enum class Choice(val tag: String) { SYSTEM(""), ENGLISH("en"), NORWEGIAN("nb") }

    fun current(): Choice {
        val tag = AppCompatDelegate.getApplicationLocales().toLanguageTags()
        return when {
            tag.isEmpty() -> Choice.SYSTEM
            tag.startsWith("nb") || tag.startsWith("no") || tag.startsWith("nn") -> Choice.NORWEGIAN
            else -> Choice.ENGLISH
        }
    }

    /** Switches language; open screens are recreated in the new language straight away. */
    fun set(choice: Choice) {
        AppCompatDelegate.setApplicationLocales(
            if (choice == Choice.SYSTEM) LocaleListCompat.getEmptyLocaleList()
            else LocaleListCompat.forLanguageTags(choice.tag)
        )
    }

    fun label(c: Context, choice: Choice): String = when (choice) {
        Choice.SYSTEM -> c.getString(R.string.lang_system, phoneLanguageName())
        Choice.ENGLISH -> c.getString(R.string.lang_english)
        Choice.NORWEGIAN -> c.getString(R.string.lang_norwegian)
    }

    /** The phone's own language, written in that language (e.g. "Norsk bokmål", "English"). */
    private fun phoneLanguageName(): String {
        val locale: Locale = Resources.getSystem().configuration.locales[0]
        return locale.getDisplayLanguage(locale).replaceFirstChar { it.titlecase(locale) }
    }
}
