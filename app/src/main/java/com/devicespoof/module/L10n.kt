package com.devicespoof.module

import android.content.Context
import java.util.Locale

/**
 * Tiny two-language switch (English / 中文).
 * Mode is stored in the module's local prefs under [KEY]: "auto", "en" or "zh".
 * "auto" follows the phone language: Chinese phones get Chinese, everyone else English.
 */
object L10n {
    const val KEY = "ui_lang"

    @Volatile
    var zh: Boolean = false
        private set

    fun init(ctx: Context) {
        val mode = SpoofSchema.prefs(ctx).getString(KEY, "auto") ?: "auto"
        zh = when (mode) {
            "zh" -> true
            "en" -> false
            else -> Locale.getDefault().language.equals("zh", ignoreCase = true)
        }
    }

    fun mode(ctx: Context): String = SpoofSchema.prefs(ctx).getString(KEY, "auto") ?: "auto"

    fun setMode(ctx: Context, mode: String) {
        SpoofSchema.prefs(ctx).edit().putString(KEY, mode).commit()
        init(ctx)
    }

    /** English name of a country by ISO code, e.g. "dz" -> "Algeria". */
    fun countryEn(iso: String): String = try {
        Locale("", iso.uppercase()).getDisplayCountry(Locale.ENGLISH).ifEmpty { iso.uppercase() }
    } catch (_: Throwable) {
        iso.uppercase()
    }
}

/** Pick the Chinese or English text for the current UI language. */
fun T(zh: String, en: String): String = if (L10n.zh) zh else en

/** Regional-indicator flag emoji for a 2-letter ISO country code, e.g. "dz" -> 🇩🇿. */
fun flagEmoji(iso: String): String {
    val c = iso.trim().uppercase()
    if (c.length != 2 || c.any { it < 'A' || it > 'Z' }) return "🏳️"
    val sb = StringBuilder()
    for (ch in c) sb.appendCodePoint(0x1F1E6 + (ch - 'A'))
    return sb.toString()
}
