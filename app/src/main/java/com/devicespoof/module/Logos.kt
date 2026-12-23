package com.devicespoof.module

import android.content.Context
import android.graphics.Color

/** Real brand logos (white vectors generated in CI from Simple Icons) with a coloured-letter fallback. */
object Logos {
    /** Build.BRAND / group name (lower case) -> Simple Icons slug. */
    private val SLUG = mapOf(
        "apple" to "apple", "apple iphone" to "apple", "iphone" to "apple",
        "samsung" to "samsung", "google" to "google", "xiaomi" to "xiaomi", "redmi" to "redmi", "poco" to "poco",
        "huawei" to "huawei", "honor" to "honor", "huawei · honor" to "huawei", "oneplus" to "oneplus",
        "motorola" to "motorola", "sony" to "sony", "asus" to "asus", "lenovo" to "lenovo", "htc" to "htc",
        "lge" to "lg", "lg" to "lg", "nokia" to "nokia", "hmd" to "nokia", "zte" to "zte", "tcl" to "tcl",
        "meizu" to "meizu", "oppo" to "oppo", "vivo" to "vivo", "realme" to "realme", "nothing" to "nothing",
        "nubia" to "nubia", "infinix" to "infinix", "coolpad" to "coolpad", "gionee" to "gionee"
    )
    /** Brand colours for the letter fallback (and a hint of identity on the tile). */
    private val COLOR = mapOf(
        "redmi" to "#FF6900", "poco" to "#FFD200", "xiaomi" to "#FF6900", "nubia" to "#E60012", "infinix" to "#3DDC84",
        "coolpad" to "#0071C5", "gionee" to "#D4AF37", "huawei" to "#CF0A2C", "honor" to "#1A6DFF", "zte" to "#0068B7",
        "oppo" to "#1BA784", "vivo" to "#415FFF", "realme" to "#FFC915", "tcl" to "#E4002B", "meizu" to "#1C8BF0",
        "lg" to "#A50034", "htc" to "#69BE28", "motorola" to "#5C92FA", "lenovo" to "#E2231A", "asus" to "#00539B",
        "sony" to "#BBBBBB", "nokia" to "#124191", "oneplus" to "#F50514", "google" to "#4285F4", "samsung" to "#1428A0"
    )

    fun slug(vararg names: String): String? = names.firstNotNullOfOrNull { SLUG[it.trim().lowercase()] }

    /** Drawable id of the brand's logo, 0 when CI couldn't fetch one. Tries both CI file names. */
    fun res(ctx: Context, vararg names: String): Int {
        val s = slug(*names) ?: return 0
        val r = ctx.resources
        return r.getIdentifier("logo_$s", "drawable", ctx.packageName)
            .takeIf { it != 0 } ?: r.getIdentifier("ic_brand_$s", "drawable", ctx.packageName)
    }

    fun color(vararg names: String): Int? = slug(*names)?.let { COLOR[it] }?.let { Color.parseColor(it) }
}
