package com.emrys.mikan.data

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import androidx.annotation.StringRes
import java.util.Locale

/**
 * In-app language. "system" leaves the configuration alone; anything else is a BCP-47 tag that
 * matches one of the res/values-* folders. Android 13+ also mirrors the choice into the system's
 * per-app language setting, so both places show the same thing.
 */
object Lang {

    const val SYSTEM = "system"

    val TAGS = listOf(SYSTEM, "zh-Hans", "zh-Hant", "en", "ja", "de", "fr", "es", "ru")

    /** Each language is listed under its own name; only "system" is translated. */
    private val NAMES = arrayOf(
        "简体中文", "繁體中文", "English", "日本語", "Deutsch", "Français", "Español", "Русский"
    )

    fun name(tag: String): String? = NAMES.getOrNull(TAGS.indexOf(tag) - 1)

    /** Android 13+ keeps the choice in the system settings; the preference serves older devices. */
    fun current(context: Context): String {
        val system = systemTag(context)
        return system ?: Prefs(context).lang
    }

    private fun systemTag(context: Context): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        val locales = context.getSystemService(LocaleManager::class.java).applicationLocales
        return if (locales.isEmpty) null else locales.get(0).toLanguageTag()
    }

    fun set(context: Context, tag: String) {
        Prefs(context).lang = tag
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // The system recreates the activity itself; on older versions the caller does it.
            val manager = context.getSystemService(LocaleManager::class.java)
            manager.applicationLocales = if (tag == SYSTEM) LocaleList.getEmptyLocaleList()
            else LocaleList.forLanguageTags(tag)
        } else {
            (context as? Activity)?.recreate()
        }
    }

    /** Call from attachBaseContext: swaps in the saved locale before any resource is read. */
    fun wrap(base: Context): Context {
        val tag = systemTag(base) ?: base.getSharedPreferences("mikan_prefs", Context.MODE_PRIVATE)
            .getString("lang", SYSTEM) ?: SYSTEM
        if (tag == SYSTEM) return base
        val locale = Locale.forLanguageTag(tag)
        if (locale.language.isBlank()) return base
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        return base.createConfigurationContext(config)
    }

    /** App-language text for places outside composables: toasts, services, error messages. */
    fun str(context: Context, @StringRes id: Int, vararg args: Any): String =
        if (args.isEmpty()) context.getString(id) else context.getString(id, *args)
}
