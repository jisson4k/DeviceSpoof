package com.devicespoof.module.ui.components

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.LruCache
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.devicespoof.module.T
import com.devicespoof.module.ui.theme.MirageAppIconShape
import com.devicespoof.module.ui.theme.MirageAppIconSmallShape
import com.devicespoof.module.ui.theme.MirageThemeTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * In-memory LRU cache (~200 entries) keyed by "<packageName>:<versionCode>".
 * Invalidated on ACTION_PACKAGE_REPLACED / ACTION_PACKAGE_REMOVED.
 */
object AppIconCache {
    private const val MAX_ENTRIES = 200
    private val cache = LruCache<String, ImageBitmap>(MAX_ENTRIES)
    private val invalidationTick = mutableIntStateOf(0)

    val version: Int get() = invalidationTick.intValue

    fun get(key: String): ImageBitmap? = synchronized(cache) { cache.get(key) }

    fun put(key: String, bitmap: ImageBitmap) = synchronized(cache) {
        cache.put(key, bitmap)
    }

    fun invalidate(packageName: String) {
        val prefix = "$packageName:"
        synchronized(cache) {
            val snapshot = cache.snapshot()
            for (k in snapshot.keys) {
                if (k.startsWith(prefix)) cache.remove(k)
            }
        }
        invalidationTick.intValue++
    }
}

private data class LoadedAppIcon(
    val bitmap: ImageBitmap?,
    val installed: Boolean
)

private fun drawableToBitmapFull(drawable: Drawable, px: Int): Bitmap {
    val size = px.coerceAtLeast(48)
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    if (drawable is AdaptiveIconDrawable) {
        // Draw adaptive icon background and foreground layers edge-to-edge
        val bg = drawable.background
        val fg = drawable.foreground
        if (bg != null) {
            bg.setBounds(0, 0, size, size)
            bg.draw(canvas)
        }
        if (fg != null) {
            // Adaptive icon foreground has a 108dp canvas with a 72dp safe zone (18dp inset each side)
            val inset = (size * 0.25f).toInt()
            fg.setBounds(-inset, -inset, size + inset, size + inset)
            fg.draw(canvas)
        }
    } else {
        drawable.setBounds(0, 0, size, size)
        drawable.draw(canvas)
    }
    return bmp
}

private fun loadAppIconFromPm(context: Context, packageName: String, px: Int): LoadedAppIcon {
    val pm = context.packageManager
    val versionCode = try {
        val pi = pm.getPackageInfo(packageName, 0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) pi.longVersionCode else @Suppress("DEPRECATION") pi.versionCode.toLong()
    } catch (_: PackageManager.NameNotFoundException) {
        return LoadedAppIcon(null, installed = false)
    } catch (_: Throwable) {
        return LoadedAppIcon(null, installed = false)
    }

    val cacheKey = "$packageName:$versionCode"
    AppIconCache.get(cacheKey)?.let { return LoadedAppIcon(it, installed = true) }

    val drawable: Drawable? = try {
        val launchIntent = pm.getLaunchIntentForPackage(packageName)
        if (launchIntent != null) {
            try {
                pm.getActivityIcon(launchIntent)
            } catch (_: Throwable) {
                pm.getApplicationIcon(packageName)
            }
        } else {
            pm.getApplicationIcon(packageName)
        }
    } catch (_: Throwable) {
        null
    }

    return if (drawable != null) {
        val bmp = drawableToBitmapFull(drawable, px).asImageBitmap()
        AppIconCache.put(cacheKey, bmp)
        LoadedAppIcon(bmp, installed = true)
    } else {
        LoadedAppIcon(null, installed = false)
    }
}

/**
 * Unified AppIcon component (R3):
 * - Always reads from Android PackageManager (getActivityIcon preferred, else getApplicationIcon).
 * - Clipped to one 14dp rounded square everywhere (7dp at <= 28dp so miniature tiles stay square).
 * - Loads off the main thread with a shimmer placeholder.
 * - On failure/uninstalled: greyed android.R.drawable.sym_def_app_icon + "not installed" badge.
 * - Never draws letter tiles or random hash colors.
 */
@Composable
fun AppIcon(
    packageName: String,
    size: Dp,
    modifier: Modifier = Modifier,
    contentDescription: String? = null
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val px = with(density) { size.roundToPx().coerceAtLeast(96) }
    val shape = if (size <= 28.dp) MirageAppIconSmallShape else MirageAppIconShape
    val tick = AppIconCache.version

    var state by remember(packageName, tick) { mutableStateOf<LoadedAppIcon?>(null) }

    LaunchedEffect(packageName, px, tick) {
        val result = withContext(Dispatchers.IO) {
            loadAppIconFromPm(context, packageName, px)
        }
        state = result
    }

    val current = state
    Box(
        modifier = modifier
            .size(size)
            .clip(shape),
        contentAlignment = Alignment.Center
    ) {
        when {
            current == null -> {
                val inf = rememberInfiniteTransition(label = "icon_shimmer")
                val shimmerAlpha by inf.animateFloat(
                    initialValue = 0.35f,
                    targetValue = 0.75f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(850, easing = LinearEasing),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "shimmer_alpha"
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MirageThemeTokens.colors.surfaceHighest.copy(alpha = shimmerAlpha))
                )
            }
            current.bitmap != null -> {
                Image(
                    bitmap = current.bitmap,
                    contentDescription = contentDescription,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            else -> {
                val grayMatrix = remember { ColorMatrix().apply { setToSaturation(0f) } }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MirageThemeTokens.colors.surfaceHighest),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(android.R.drawable.sym_def_app_icon),
                        contentDescription = contentDescription ?: T("未安装", "Not installed"),
                        colorFilter = ColorFilter.colorMatrix(grayMatrix),
                        modifier = Modifier
                            .fillMaxSize(0.7f)
                            .alpha(0.55f)
                    )
                    if (size >= 36.dp) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 2.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color.Black.copy(alpha = 0.72f))
                                .padding(horizontal = 3.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = T("未安装", "N/A"),
                                color = Color.White,
                                fontSize = if (size >= 52.dp) 8.sp else 7.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Clip
                            )
                        }
                    }
                }
            }
        }
    }
}
