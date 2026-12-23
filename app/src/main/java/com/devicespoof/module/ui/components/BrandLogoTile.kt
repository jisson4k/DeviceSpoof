package com.devicespoof.module.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.devicespoof.module.T
import com.devicespoof.module.ui.theme.MirageThemeTokens
import kotlin.math.roundToInt

private val BRAND_SLUGS = mapOf(
    "apple" to "apple",
    "apple iphone" to "apple",
    "iphone" to "apple",
    "samsung" to "samsung",
    "google" to "google",
    "xiaomi" to "xiaomi",
    "redmi" to "redmi",
    "poco" to "poco",
    "huawei" to "huawei",
    "honor" to "honor",
    "huawei · honor" to "huawei",
    "oneplus" to "oneplus",
    "motorola" to "motorola",
    "sony" to "sony",
    "asus" to "asus",
    "lenovo" to "lenovo",
    "htc" to "htc",
    "lge" to "lg",
    "lg" to "lg",
    "nokia" to "nokia",
    "hmd" to "hmd",
    "zte" to "zte",
    "tcl" to "tcl",
    "meizu" to "meizu",
    "oppo" to "oppo",
    "vivo" to "vivo",
    "realme" to "realme",
    "nothing" to "nothing",
    "nubia" to "nubia",
    "infinix" to "infinix",
    "coolpad" to "coolpad",
    "gionee" to "gionee"
)

private val BRAND_COLORS = mapOf(
    "apple" to Color(0xFF000000),
    "google" to Color(0xFFFFFFFF),
    "redmi" to Color(0xFFFF6900),
    "poco" to Color(0xFFD4A500),
    "xiaomi" to Color(0xFFFF6900),
    "nubia" to Color(0xFFE60012),
    "infinix" to Color(0xFF21A863),
    "coolpad" to Color(0xFF0071C5),
    "gionee" to Color(0xFFB5942A),
    "huawei" to Color(0xFFCF0A2C),
    "honor" to Color(0xFF1A6DFF),
    "zte" to Color(0xFF0068B7),
    "oppo" to Color(0xFF1BA784),
    "vivo" to Color(0xFF415FFF),
    "realme" to Color(0xFFD9A700),
    "tcl" to Color(0xFFE4002B),
    "meizu" to Color(0xFF1C8BF0),
    "lg" to Color(0xFFA50034),
    "htc" to Color(0xFF5CA822),
    "motorola" to Color(0xFF4B7FE3),
    "lenovo" to Color(0xFFE2231A),
    "asus" to Color(0xFF00539B),
    "sony" to Color(0xFF1F2430),
    "nokia" to Color(0xFF124191),
    "hmd" to Color(0xFF111827),
    "oneplus" to Color(0xFFF50514),
    "samsung" to Color(0xFF1428A0),
    "nothing" to Color(0xFF18181B)
)

private val BRAND_DISPLAY = mapOf(
    "apple" to "Apple",
    "samsung" to "Samsung",
    "google" to "Google",
    "xiaomi" to "Xiaomi",
    "redmi" to "Redmi",
    "poco" to "POCO",
    "huawei" to "Huawei",
    "honor" to "Honor",
    "oneplus" to "OnePlus",
    "motorola" to "Motorola",
    "sony" to "Sony",
    "asus" to "ASUS",
    "lenovo" to "Lenovo",
    "htc" to "HTC",
    "lg" to "LG",
    "nokia" to "Nokia",
    "hmd" to "HMD",
    "zte" to "ZTE",
    "tcl" to "TCL",
    "meizu" to "Meizu",
    "oppo" to "OPPO",
    "vivo" to "vivo",
    "realme" to "realme",
    "nothing" to "Nothing",
    "nubia" to "nubia",
    "infinix" to "Infinix",
    "coolpad" to "Coolpad",
    "gionee" to "Gionee"
)

private data class WordmarkSpec(
    val text: String,
    val weight: FontWeight,
    val scale: Float,
    val letterSpacingSp: Float = 0f,
    val mono: Boolean = false,
    val hasDot: Boolean = false
)

private val WORDMARKS = mapOf(
    "coolpad" to WordmarkSpec("C", FontWeight.Black, 0.56f, hasDot = true),
    "hmd" to WordmarkSpec("HMD", FontWeight.Black, 0.27f, 0.4f),
    "infinix" to WordmarkSpec("Infinix", FontWeight.ExtraBold, 0.22f, -0.1f),
    "nothing" to WordmarkSpec("NOTHING", FontWeight.Bold, 0.175f, 0.3f, mono = true),
    "poco" to WordmarkSpec("POCO", FontWeight.Black, 0.25f, 0.3f),
    "realme" to WordmarkSpec("realme", FontWeight.ExtraBold, 0.22f, -0.1f),
    "redmi" to WordmarkSpec("Redmi", FontWeight.ExtraBold, 0.24f, -0.2f),
    "tcl" to WordmarkSpec("TCL", FontWeight.Black, 0.29f, 0.5f),
    "zte" to WordmarkSpec("ZTE", FontWeight.Black, 0.29f, 0.6f)
)

fun brandSlug(vararg names: String?): String? {
    for (n in names) {
        if (n.isNullOrBlank()) continue
        BRAND_SLUGS[n.trim().lowercase()]?.let { return it }
    }
    return null
}

fun brandTileColor(vararg names: String?): Color {
    val slug = brandSlug(*names)
    return if (slug != null) BRAND_COLORS[slug] ?: Color(0xFF7C4DFF) else Color(0xFF7C4DFF)
}

fun displayBrand(raw: String?): String {
    if (raw.isNullOrBlank()) return ""
    val slug = brandSlug(raw)
    if (slug != null) BRAND_DISPLAY[slug]?.let { return it }
    return raw.trim().replaceFirstChar { it.uppercase() }
}

fun displayDeviceTitle(brand: String?, model: String?): String {
    val b = displayBrand(brand)
    val m = model.orEmpty().trim()
    if (b.isEmpty()) return m
    if (m.isEmpty()) return b
    if (m.lowercase().startsWith(b.lowercase())) return m
    if (b == "Apple" && m.lowercase().startsWith("iphone")) return "Apple $m"
    return "$b $m"
}

fun pluralApps(n: Int): String =
    T("$n 个应用", if (n == 1) "1 app" else "$n apps")

fun pluralProfiles(n: Int): String =
    T("$n 个配置", if (n == 1) "1 profile" else "$n profiles")

fun pluralFieldsFaked(n: Int): String =
    T("已伪装 $n 项", if (n == 1) "1 field faked" else "$n fields faked")

/**
 * Manufacturer brand logo tile (R4):
 * - Uses ic_brand_<slug> VectorDrawable for path-based SVGs.
 * - Draws text-only wordmarks cleanly with Compose Text.
 * - Apple sits on #000000 with subtle white ring; Google 4-color G sits on #FFFFFF.
 */
@Composable
fun BrandLogoTile(
    brand: String?,
    groupName: String? = null,
    size: Dp = 48.dp,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val slug = remember(brand, groupName) { brandSlug(brand, groupName) }
    val bg = remember(brand, groupName) { brandTileColor(brand, groupName) }
    val wordmark = remember(slug) { slug?.let { WORDMARKS[it] } }
    // CI writes logo_<slug>.xml; older builds shipped ic_brand_<slug>.xml. Accept both, so a change
    // in the generator's file name can never drop the logos back to first-letter tiles.
    val drawRes = remember(slug) {
        if (slug == null || wordmark != null) 0 else {
            val res = context.resources
            res.getIdentifier("ic_brand_$slug", "drawable", context.packageName)
                .takeIf { it != 0 }
                ?: res.getIdentifier("logo_$slug", "drawable", context.packageName)
        }
    }
    val radius = (size.value * 0.29f).roundToInt().dp
    val shape = RoundedCornerShape(radius)
    val borderMod = when (slug) {
        "google" -> Modifier.border(1.dp, MirageThemeTokens.colors.outlineSubtle, shape)
        "apple" -> Modifier.border(1.dp, Color.White.copy(alpha = 0.12f), shape)
        else -> Modifier
    }
    val pad = (size.value * 0.22f).dp

    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(bg)
            .then(borderMod),
        contentAlignment = Alignment.Center
    ) {
        when {
            wordmark != null -> {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = wordmark.text,
                        color = Color.White,
                        fontWeight = wordmark.weight,
                        fontFamily = if (wordmark.mono) FontFamily.Monospace else FontFamily.SansSerif,
                        fontSize = (size.value * wordmark.scale).sp,
                        letterSpacing = wordmark.letterSpacingSp.sp,
                        maxLines = 1
                    )
                    if (wordmark.hasDot) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .offset(x = (size.value * 0.08f).dp, y = (-size.value * 0.02f).dp)
                                .size((size.value * 0.14f).dp)
                                .clip(CircleShape)
                                .background(Color.White)
                        )
                    }
                }
            }
            drawRes != 0 -> {
                Image(
                    painter = painterResource(drawRes),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    // 6.1.1: CI logos are white vectors. Google's tile is white, so its G was
                    // white-on-white (invisible). Tint it Google blue on that one tile.
                    colorFilter = if (slug == "google") ColorFilter.tint(Color(0xFF4285F4)) else null,
                    modifier = Modifier
                        .size(size)
                        .padding(pad)
                )
            }
            else -> {
                val initial = listOf(brand, groupName)
                    .firstOrNull { !it.isNullOrBlank() }
                    ?.trim()?.firstOrNull()?.uppercase() ?: "M"
                Text(
                    text = initial,
                    color = if (slug == "google") Color(0xFF0F172A) else Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = (size.value * 0.42f).sp
                )
            }
        }
    }
}
