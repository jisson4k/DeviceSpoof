package com.devicespoof.module.ui.screens

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.devicespoof.module.Place
import com.devicespoof.module.T
import com.devicespoof.module.ui.components.MirageButton
import com.devicespoof.module.ui.components.MirageButtonVariant
import com.devicespoof.module.ui.components.MirageTopAppBar
import com.devicespoof.module.ui.theme.MirageMonoStyle
import com.devicespoof.module.ui.theme.MiragePillShape
import com.devicespoof.module.ui.theme.MirageThemeTokens
import java.util.Locale

private class ComposeGpsBridge(private val onPick: (Double, Double) -> Unit) {
    private val main = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun onPick(lat: Double, lon: Double) {
        main.post { onPick(lat, lon) }
    }

    /**
     * 6.1.2: map diagnostics (size, land polygons drawn, land pixels in the canvas, JS errors) go to
     * Logcat tag "MirageMap". [landPx] is counted from the canvas bitmap, so it is proof even when a
     * screenshot cannot see a hardware-composited canvas.
     */
    @JavascriptInterface
    fun onStats(w: Int, h: Int, polys: Int, land: Int, errors: String, landPx: Int) {
        android.util.Log.i("MirageMap", "w=$w h=$h polys=$polys land=$land landpx=$landPx errors=[$errors]")
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun MapPickerScreen(
    places: List<Place>,
    initialLat: Double,
    initialLon: Double,
    onConfirm: (Double, Double) -> Unit,
    onBack: () -> Unit
) {
    val sem = MirageThemeTokens.colors
    val context = LocalContext.current
    fun fmt(v: Double) = String.format(Locale.US, "%.6f", v)

    var latText by remember { mutableStateOf(fmt(initialLat)) }
    var lonText by remember { mutableStateOf(fmt(initialLon)) }
    var query by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val webView = remember {
        WebView(context).apply {
            setBackgroundColor(android.graphics.Color.parseColor("#12202E"))
            // 6.1.2 (bug 3): draw the map in software. A hardware canvas is composited outside the
            // WebView layer, so on some devices and emulators it is never painted (blank map), and
            // it does not show up in a screenshot either. A 128-polygon world map costs little.
            setLayerType(View.LAYER_TYPE_SOFTWARE, null)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.cacheMode = WebSettings.LOAD_NO_CACHE
            // 6.1.0 (C): the map is fully offline (assets/map.html + assets/worldmap.js).
            // File access on, every network load blocked: the map can never ask for a tile.
            settings.allowFileAccess = true
            settings.allowContentAccess = true
            settings.blockNetworkLoads = true
            settings.loadWithOverviewMode = true
            settings.useWideViewPort = true
            settings.builtInZoomControls = false
            settings.displayZoomControls = false
        }
    }

    DisposableEffect(webView) {
        val bridge = ComposeGpsBridge { lat, lon ->
            latText = fmt(lat)
            lonText = fmt(lon)
            errorMsg = null
        }
        webView.addJavascriptInterface(bridge, "AndroidBridge")
        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                // 6.1.2: the WebView may finish loading before Compose has given it a real height.
                // Draw now, then again once the layout is done.
                val paint = Runnable {
                    // No usable point yet (0,0 means "empty" in the per-app editor): show the whole
                    // offline world map instead of a marker in the Gulf of Guinea.
                    val hasPoint = initialLat in -90.0..90.0 && initialLon in -180.0..180.0 &&
                        (initialLat != 0.0 || initialLon != 0.0)
                    if (hasPoint) {
                        view?.evaluateJavascript(
                            "window.redraw && window.redraw(); window.setPoint && window.setPoint(${fmt(initialLat)}, ${fmt(initialLon)}, 0, true);",
                            null
                        )
                    } else {
                        view?.evaluateJavascript("window.redraw && window.redraw(); window.fitWorld && window.fitWorld();", null)
                    }
                }
                paint.run()
                view?.postDelayed(paint, 400)
                view?.postDelayed(paint, 1200)
            }
        }
        webView.loadUrl("file:///android_asset/map.html")
        onDispose {
            try {
                webView.removeJavascriptInterface("AndroidBridge")
                webView.destroy()
            } catch (_: Throwable) {
            }
        }
    }

    val shownPlaces = remember(places, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) emptyList()
        else {
            val parts = q.split(Regex("\\s+")).filter { it.isNotEmpty() }
            places.filter { p ->
                val hay = "${p.name} ${p.en} ${p.country}".lowercase()
                parts.all { hay.contains(it) }
            }.take(40)
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(sem.canvas)) {
        MirageTopAppBar(title = T("GPS 地图选点（离线）", "GPS map picker (offline)"), onBack = onBack)

        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 640.dp)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    shape = MiragePillShape,
                    leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Rounded.Close, T("清空", "Clear"))
                            }
                        }
                    },
                    placeholder = {
                        Text(
                            T(
                                "搜索地名（离线库 ${places.size} 个地点）",
                                "Search places (${places.size} offline)"
                            )
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                if (shownPlaces.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 150.dp)
                    ) {
                        LazyColumn {
                            items(shownPlaces) { p ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            latText = fmt(p.lat)
                                            lonText = fmt(p.lon)
                                            query = ""
                                            errorMsg = null
                                            webView.evaluateJavascript(
                                                "window.setPoint && window.setPoint(${fmt(p.lat)}, ${fmt(p.lon)}, 11, true);",
                                                null
                                            )
                                        }
                                        .padding(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Text("${p.name}  ${p.en}", style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        "${p.country} · ${fmt(p.lat)}, ${fmt(p.lon)}",
                                        style = MirageMonoStyle.copy(fontSize = 11.sp),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                // Offline world map (canvas, assets/map.html; no tiles, no network)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        // 6.1.2: never collapse to 0 px; a 0-height WebView draws nothing.
                        .heightIn(min = 280.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .semantics { contentDescription = "Offline map" }
                ) {
                    AndroidView(
                        factory = { webView },
                        update = { it.post { it.evaluateJavascript("window.redraw && window.redraw();", null) } },
                        modifier = Modifier.fillMaxSize()
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = latText,
                        onValueChange = { latText = it; errorMsg = null },
                        label = { Text(T("纬度", "Latitude")) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        textStyle = MirageMonoStyle.copy(fontSize = 13.sp),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = lonText,
                        onValueChange = { lonText = it; errorMsg = null },
                        label = { Text(T("经度", "Longitude")) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        textStyle = MirageMonoStyle.copy(fontSize = 13.sp),
                        modifier = Modifier.weight(1f)
                    )
                }

                if (errorMsg != null) {
                    Text(
                        text = errorMsg!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = sem.bad
                    )
                } else {
                    Text(
                        text = T(
                            "离线地图：点地图选点，拖动平移，+ / − 缩放。不需要网络。",
                            "Offline map: tap to pick a point, drag to pan, + / − to zoom. No network needed."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                MirageButton(
                    label = T("使用此坐标", "Use these coordinates"),
                    variant = MirageButtonVariant.Filled,
                    onClick = {
                        val la = latText.trim().toDoubleOrNull()
                        val lo = lonText.trim().toDoubleOrNull()
                        when {
                            la == null || la !in -90.0..90.0 -> {
                                errorMsg = T("纬度需为 -90 ~ 90 的数字", "Latitude must be -90 to 90")
                            }
                            lo == null || lo !in -180.0..180.0 -> {
                                errorMsg = T("经度需为 -180 ~ 180 的数字", "Longitude must be -180 to 180")
                            }
                            else -> onConfirm(la, lo)
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(4.dp))
            }
        }
    }
}
