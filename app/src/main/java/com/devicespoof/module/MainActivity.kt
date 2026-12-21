package com.devicespoof.module

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.TextView
import android.widget.FrameLayout
import android.widget.Toast
import org.json.JSONObject

class MainActivity : Activity() {

    private lateinit var prefs: SharedPreferences
    private val rows = LinkedHashMap<String, Row>()
    private val targets = LinkedHashSet<String>()
    private lateinit var modelInfo: TextView
    private lateinit var brandBox: FrameLayout
    private lateinit var headMeta: TextView
    private lateinit var imeiView: TextView
    private var imeiShown = false
    private lateinit var appsTitle: TextView
    private lateinit var appsEmpty: TextView
    private lateinit var targetBtn: Button
    private lateinit var configBtn: Button
    private lateinit var resetOverrideBtn: Button
    private lateinit var editRow: LinearLayout
    private lateinit var appsList: LinearLayout
    private lateinit var phoneBtn: Button
    private lateinit var systemSwitch: android.widget.CompoundButton

    /** 当前正在编辑的配置对象：null = 默认配置（所有未单独配置的生效应用共用）；非 null = 该包名应用的单独配置 */
    private var editingApp: String? = null

    /** 最近一次「由语言地区自动带出」的时区；用于判断用户是否手动改过时区 */
    private var lastAutoTz: String? = null

    private class Row(val check: CheckBox, val edit: EditText)

    companion object {
        private val BG = Color.parseColor("#0F1115")
        // Material 3 tokens (DESIGN-SPEC, dark)
        private val CARD = Color.parseColor("#171A21")
        private val BORDER = Color.parseColor("#384052")
        private val INPUT_BG = Color.parseColor("#13161C")
        private val ACCENT = Color.parseColor("#7C4DFF")
        private val ACCENT_LIGHT = Color.parseColor("#B9A6FF")
        private val WHITE = Color.parseColor("#F0F3F9")
        private val MUTED = Color.parseColor("#98A2B5")
        private val BTN_BG = Color.parseColor("#1E232D")
        private val CYAN = Color.parseColor("#00E5FF")
        private val PRIMARY_CONT = Color.parseColor("#2C2150")
        private val OK_CONT = Color.parseColor("#132F21")
        private val ON_OK = Color.parseColor("#9BF0BC")
        private val WARN_CONT = Color.parseColor("#33250C")
        private val ON_WARN = Color.parseColor("#FFD98A")
        private val BAD_CONT = Color.parseColor("#38151A")
        private val ON_BAD = Color.parseColor("#FFB3BB")
        private val SUBTLE = Color.parseColor("#242A36")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = SpoofSchema.prefs(this)
        L10n.init(this)
        targets.addAll(prefs.getStringSet(SpoofSchema.TARGETS_KEY, emptySet()) ?: emptySet())
        // Draw edge-to-edge on every version (Android 15 forces it anyway); insets pad the content
        try {
            window.statusBarColor = Color.TRANSPARENT
            window.navigationBarColor = Color.TRANSPARENT
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                window.setDecorFitsSystemWindows(false)
            } else {
                @Suppress("DEPRECATION")
                window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                    View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            }
        } catch (_: Throwable) {
        }
        setContentView(buildUi())
        loadSaved()
        refreshHeader()
        refreshTargetBtn()
        refreshConfigBtn()
        refreshModeHints()
    }

    // ------------------------------------------------------------------ 工具

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

    private fun rounded(color: Int, radiusDp: Int, strokeColor: Int? = null): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(radiusDp).toFloat()
            setColor(color)
            if (strokeColor != null) setStroke(dp(1), strokeColor)
        }

    private fun makeButton(text: String, primary: Boolean = false, onClick: () -> Unit): Button =
        Button(this).apply {
            this.text = text
            isAllCaps = false
            textSize = 14f
            setTextColor(WHITE)
            background = rounded(if (primary) ACCENT else BTN_BG, 24)
            stateListAnimator = null
            setOnClickListener { onClick() }
        }

    private fun makeInput(hintText: String): EditText = EditText(this).apply {
        hint = hintText
        textSize = 14f
        setTextColor(WHITE)
        setHintTextColor(MUTED)
        isSingleLine = true
        inputType = InputType.TYPE_CLASS_TEXT
        background = rounded(INPUT_BG, 12, SUBTLE)
        setPadding(dp(10), dp(8), dp(10), dp(8))
    }

    /** A flat card. Views added to the returned layout sit inside it. */
    private fun makeCard(title: String? = null): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = rounded(CARD, 24)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) }
        }
        if (title != null) {
            card.addView(TextView(this).apply {
                text = title
                textSize = 13f
                setTextColor(ACCENT_LIGHT)
                setTypeface(typeface, Typeface.BOLD)
                setPadding(0, 0, 0, dp(4))
            })
        }
        return card
    }

    /**
     * A collapsible card: a header row (title + chevron) always shown, a [content] column that folds
     * away. [summary] shows a one-line digest when collapsed. Returns the content column to fill.
     */
    private fun makeCollapsible(title: String, startOpen: Boolean, key: String, summaryOf: () -> String): Pair<LinearLayout, () -> Unit> {
        val card = makeCard(null)
        var open = startOpen
        val chevron = TextView(this).apply {
            textSize = 16f; setTextColor(MUTED)
        }
        val titleTv = TextView(this).apply {
            text = title; textSize = 15f; setTextColor(WHITE); setTypeface(typeface, Typeface.BOLD)
        }
        val summaryTv = TextView(this).apply {
            textSize = 12f; setTextColor(MUTED); setPadding(0, dp(2), 0, 0)
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(titleTv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(chevron)
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun render() {
            chevron.text = if (open) "⌃" else "⌄"
            content.visibility = if (open) View.VISIBLE else View.GONE
            summaryTv.visibility = if (open) View.GONE else View.VISIBLE
            if (!open) summaryTv.text = summaryOf()
        }
        val toggle = View.OnClickListener {
            open = !open
            render()
            val set = HashSet(prefs.getStringSet("ui_open", emptySet()) ?: emptySet())
            if (open) set.add(key) else set.remove(key)
            prefs.edit().putStringSet("ui_open", set).apply()
        }
        header.setOnClickListener(toggle)
        summaryTv.setOnClickListener(toggle)
        card.addView(header)
        card.addView(summaryTv)
        card.addView(content)
        render()
        return content to { render() }
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    // ------------------------------------------------------------------ 界面

    /** Refreshers for the collapsed-card summaries. */
    private val summaryRefreshers = ArrayList<() -> Unit>()
    private lateinit var systemHint: TextView
    private lateinit var scopeHint: TextView
    private lateinit var autoScopeHint: TextView

    private fun v(key: String): String = rows[key]?.let { if (it.check.isChecked) it.edit.text.toString().trim() else "" }.orEmpty()

    private fun groupSummary(group: String): String {
        val on = SpoofSchema.fields.count { it.group == group && v(it.key).isNotEmpty() }
        val off = T("未开启", "off")
        val text = when (group) {
            SpoofSchema.G_BUILD -> listOf(v("brand"), v("model")).filter { it.isNotEmpty() }.joinToString(" ")
            SpoofSchema.G_ID -> v("imei").let { if (it.isEmpty()) "" else "IMEI $it" }
            SpoofSchema.G_NET -> listOf(v("wifi_ssid"), v("wifi_mac")).filter { it.isNotEmpty() }.joinToString(" · ")
            SpoofSchema.G_SIM -> listOf(v("sim_operator_name"), v("sim_country").uppercase()).filter { it.isNotEmpty() }.joinToString(" · ")
            SpoofSchema.G_SIM2 -> listOf(v("sim2_operator_name"), v("sim2_country").uppercase()).filter { it.isNotEmpty() }.joinToString(" · ")
                .ifEmpty { if (on == 0 && v("sim_operator_name").isNotEmpty()) T("跟随 SIM 1", "follows SIM 1") else "" }
            SpoofSchema.G_CELL -> v("cell_tac").let { if (it.isEmpty()) "" else "TAC $it · CI ${v("cell_ci")}" }
            SpoofSchema.G_CELL2 -> v("cell2_tac").let { if (it.isEmpty()) "" else "TAC $it · CI ${v("cell2_ci")}" }
                .ifEmpty { if (v("cell_tac").isNotEmpty()) T("跟随 SIM 1", "follows SIM 1") else "" }
            SpoofSchema.G_SYS -> listOf(v("timezone"), v("locale")).filter { it.isNotEmpty() }.joinToString(" · ")
            SpoofSchema.G_HW -> listOf(v("soc_model"), v("gpu"), v("ram_gb").let { if (it.isEmpty()) "" else "$it GB" }).filter { it.isNotEmpty() }.joinToString(" · ")
            else -> ""
        }
        val count = if (on > 0) T("$on 项", "$on on") else off
        return if (text.isEmpty()) count else "$text  ·  $count"
    }

    private fun smallButton(text: String, onClick: () -> Unit): Button = makeButton(text, onClick = onClick).apply {
        textSize = 12f
        minHeight = dp(36); minimumHeight = dp(36)
        setPadding(dp(10), dp(6), dp(10), dp(6))
    }

    // ------------------------------------------------------------------ design kit: app icons, brand logos, text helpers

    private val iconCache = android.util.LruCache<String, android.graphics.Bitmap>(200)
    private val iconPool = java.util.concurrent.Executors.newFixedThreadPool(2)

    /** Full-bleed bitmap of an icon: adaptive icons keep their whole background layer, like the launcher shows them. */
    private fun iconBitmap(d: android.graphics.drawable.Drawable, px: Int): android.graphics.Bitmap {
        val b = android.graphics.Bitmap.createBitmap(px, px, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(b)
        if (d is android.graphics.drawable.AdaptiveIconDrawable) {
            val o = px / 4
            d.background?.let { it.setBounds(-o, -o, px + o, px + o); it.draw(c) }
            d.foreground?.let { it.setBounds(-o, -o, px + o, px + o); it.draw(c) }
        } else { d.setBounds(0, 0, px, px); d.draw(c) }
        return b
    }

    /** The app's real icon from Android (PackageManager), Mirage's rounded square, loaded off the main thread and cached. */
    private fun appIcon(pkg: String, sizeDp: Int): android.widget.ImageView {
        val r = if (sizeDp <= 28) 7 else 14
        val iv = android.widget.ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
            scaleType = android.widget.ImageView.ScaleType.FIT_XY
            background = rounded(BTN_BG, r)
            clipToOutline = true
            outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(view: View, outline: android.graphics.Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, dp(r).toFloat())
                }
            }
            contentDescription = pkg
        }
        val key = try { "$pkg:" + packageManager.getPackageInfo(pkg, 0).longVersionCode } catch (_: Throwable) { "$pkg:-" }
        iconCache.get(key)?.let { iv.setImageBitmap(it); return iv }
        iv.tag = key
        iconPool.execute {
            val bmp = try {
                val li = packageManager.getLaunchIntentForPackage(pkg)
                iconBitmap(if (li != null) packageManager.getActivityIcon(li) else packageManager.getApplicationIcon(pkg), 192)
            } catch (_: Throwable) { null }
            runOnUiThread {
                if (iv.tag != key) return@runOnUiThread
                if (bmp != null) { iconCache.put(key, bmp); iv.setImageBitmap(bmp) }
                else { iv.setImageResource(android.R.drawable.sym_def_app_icon); iv.alpha = 0.45f }
            }
        }
        return iv
    }

    private fun appLabel(pkg: String): String = try { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString() } catch (_: Throwable) { pkg }

    private val WORDMARK = mapOf("coolpad" to "Coolpad", "hmd" to "HMD", "infinix" to "Infinix", "nothing" to "NOTHING", "poco" to "POCO",
        "realme" to "realme", "redmi" to "Redmi", "tcl" to "TCL", "zte" to "ZTE", "gionee" to "GIONEE", "nubia" to "nubia")

    /** The phone maker's logo on its brand color (Apple on black, Google's 4-color G on white); a wordmark when no logo file. */
    private fun brandTile(brand: String, sizeDp: Int): View {
        val slug = Logos.slug(brand)
        val bg = when (slug) { "apple" -> Color.BLACK; "google" -> Color.WHITE; else -> Logos.color(brand) ?: BTN_BG }
        val frame = FrameLayout(this).apply {
            background = rounded(bg, (sizeDp * 0.29f).toInt())
            layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
            contentDescription = displayBrand(brand)
        }
        val gid = if (slug == "google") resources.getIdentifier("logo_google_color", "drawable", packageName) else 0
        val rid = if (gid != 0) gid else Logos.res(this, brand)
        if (rid != 0) {
            val m = (dp(sizeDp) * 0.22f).toInt()
            frame.addView(android.widget.ImageView(this).apply { setImageResource(rid); if (gid == 0) setColorFilter(Color.WHITE) },
                FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT).apply { setMargins(m, m, m, m) })
        } else {
            val word = slug?.let { WORDMARK[it] } ?: displayBrand(brand).take(1).ifEmpty { "?" }
            frame.addView(TextView(this).apply {
                text = word; setTextColor(if (bg == Color.WHITE) Color.BLACK else Color.WHITE); setTypeface(typeface, Typeface.BOLD)
                gravity = Gravity.CENTER; maxLines = 1
                textSize = if (word.length <= 2) sizeDp * 0.42f else (sizeDp * 0.95f / word.length).coerceIn(7f, sizeDp * 0.3f)
            }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
        return frame
    }

    /** Display-only brand casing; stored values never change. */
    private fun displayBrand(b: String): String {
        val t = b.trim()
        return when (t.lowercase()) {
            "oneplus" -> "OnePlus"; "lge", "lg" -> "LG"; "htc" -> "HTC"; "zte" -> "ZTE"; "tcl" -> "TCL"; "asus" -> "ASUS"
            "hmd" -> "HMD"; "poco" -> "POCO"; "vivo" -> "vivo"; "realme" -> "realme"; "iphone", "apple" -> "Apple"
            else -> t.replaceFirstChar { it.uppercase() }
        }
    }

    private fun deviceTitle(brand: String, model: String): String {
        val b = displayBrand(brand); val m = model.trim()
        return when { m.isEmpty() -> b; b.isEmpty() || m.lowercase().startsWith(b.lowercase()) -> m; else -> "$b $m" }
    }

    private fun plural(n: Int, zh: String, one: String, many: String): String = T("$n $zh", "$n " + if (n == 1) one else many)

    private fun flag(iso: String?): String {
        val c = iso?.trim()?.uppercase() ?: return ""
        if (c.length != 2 || !c.all { it in 'A'..'Z' }) return ""
        return String(Character.toChars(0x1F1E6 + (c[0] - 'A'))) + String(Character.toChars(0x1F1E6 + (c[1] - 'A')))
    }

    private fun chip(text: String, fg: Int, bg: Int): TextView = TextView(this).apply {
        this.text = text; textSize = 11f; setTextColor(fg); background = rounded(bg, 12)
        setPadding(dp(10), dp(4), dp(10), dp(4))
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(6) }
    }

    private fun mSwitch(on: Boolean, desc: String): android.widget.Switch = android.widget.Switch(this).apply {
        isChecked = on; contentDescription = desc
        thumbTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(Color.WHITE, MUTED))
        trackTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(ACCENT, BORDER))
    }

    // ------------------------------------------------------------------ shell: header, tab pages, bottom bar

    private val TAB_DEVICE = 0
    private val TAB_SIM = 1
    private val TAB_NET = 2
    private val TAB_APPS = 3
    private val MASTER_KEY = "master_on"
    private val TAB_SETTINGS = 4
    private val pages = ArrayList<LinearLayout>()
    private val pageScrolls = ArrayList<ScrollView>()
    private val tabViews = ArrayList<Triple<View, View, TextView>>()
    private var currentTab = 0
    private lateinit var statusChip: TextView
    private lateinit var saveBtn: Button
    private lateinit var boardBox: LinearLayout
    private val ui = android.os.Handler(android.os.Looper.getMainLooper())
    private val GREEN = Color.parseColor("#3DDC84")
    private val RED = Color.parseColor("#FF5C5C")
    private val NAV_BG = Color.parseColor("#14171D")

    /** Drawable id generated in CI (Material Symbols / Simple Icons), 0 when it wasn't fetched. */
    private fun icon(name: String): Int = resources.getIdentifier(name, "drawable", packageName)

    /** A white icon from CI, or a text glyph when the icon isn't there. */
    private fun iconView(name: String, glyph: String, sizeDp: Int, tint: Int = WHITE): View {
        val id = icon(name)
        return if (id != 0) android.widget.ImageView(this).apply {
            setImageResource(id); setColorFilter(tint)
            layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
        } else TextView(this).apply {
            text = glyph; textSize = (sizeDp * 0.7f); setTextColor(tint); gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(sizeDp + 4), dp(sizeDp + 4))
        }
    }

    private fun page(i: Int): LinearLayout = pages[i]

    private fun buildUi(): View {
        val frame = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(BG) }

        // ---- header: title, live status chip, language, help ----
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(8), dp(12), dp(8))
        }
        backBtn = TextView(this).apply {
            text = "‹"; textSize = 28f; setTextColor(WHITE); setPadding(0, 0, dp(14), dp(2))
            contentDescription = T("返回", "Back"); visibility = View.GONE
            setOnClickListener { goHome() }
        }
        top.addView(backBtn)
        logoView = android.widget.ImageView(this).apply {
            val id = resources.getIdentifier("ic_launcher", "drawable", packageName)
            if (id != 0) setImageResource(id)
        }
        top.addView(logoView, LinearLayout.LayoutParams(dp(32), dp(32)).apply { rightMargin = dp(10) })
        titleView = TextView(this).apply {
            text = "Mirage"; textSize = 21f; setTextColor(WHITE); setTypeface(typeface, Typeface.BOLD)
            maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
        }
        top.addView(titleView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        statusChip = TextView(this).apply {
            textSize = 11f; setTextColor(MUTED); setPadding(dp(10), dp(5), dp(10), dp(5))
            background = rounded(CARD, 14, BORDER)
            // Tap = Mirage on/off. Off serves real values everywhere and keeps every setting.
            setOnClickListener {
                val on = !prefs.getBoolean(MASTER_KEY, true)
                prefs.edit().putBoolean(MASTER_KEY, on).commit()
                saveAll(if (on) T("Mirage 已开启", "Mirage on") else T("Mirage 已关闭：设置都保留，重开应用后生效", "Mirage off: settings kept, reopen apps to see real values"))
                renderChip(); refreshPhones()
            }
        }
        top.addView(statusChip, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(8) })
        statusChip.visibility = View.GONE
        // profile page: the live switch sits in the top bar
        headLive = mSwitch(false, "Live")
        top.addView(headLive, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(4) })
        val langLabel = when (L10n.mode(this)) { "en" -> "EN"; "zh" -> "中文"; else -> T("自动", "Auto") }
        langBtn = smallButton(langLabel) { showLanguageDialog() }
        top.addView(langBtn, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(6) })
        gearBtn = smallButton("⚙") { goSettings() }.apply { contentDescription = T("设置", "Settings") }
        top.addView(gearBtn)
        frame.addView(top)

        // ---- tab pages ----
        val content = FrameLayout(this)
        frame.addView(content, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        for (i in 0 until 5) {
            val sv = ScrollView(this).apply { isFillViewport = true; clipToPadding = false; isVerticalScrollBarEnabled = false }
            val box = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(4), dp(12), dp(if (i == TAB_SETTINGS) 16 else 80))
            }
            sv.addView(box)
            content.addView(sv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            pages.add(box); pageScrolls.add(sv)
        }

        // ---- Device: quick actions + model, hardware, identifiers ----
        // identity header: brand logo, device, carrier, IMEI, quick actions, then the profile's apps
        val quick = makeCard(null).apply { setPadding(dp(20), dp(20), dp(20), dp(16)) }
        val idRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        brandBox = FrameLayout(this)
        idRow.addView(brandBox, LinearLayout.LayoutParams(dp(52), dp(52)).apply { rightMargin = dp(14) })
        val idCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        modelInfo = TextView(this).apply { textSize = 18f; setTextColor(WHITE); setTypeface(typeface, Typeface.BOLD); maxLines = 2 }
        idCol.addView(modelInfo)
        headMeta = TextView(this).apply { textSize = 12f; setTextColor(MUTED); setPadding(0, dp(2), 0, 0) }
        idCol.addView(headMeta)
        imeiView = TextView(this).apply {
            textSize = 12f; setTextColor(MUTED); typeface = Typeface.MONOSPACE; setPadding(0, dp(4), 0, 0)
            setOnClickListener { imeiShown = !imeiShown; refreshHeader() }
        }
        idCol.addView(imeiView)
        idRow.addView(idCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        quick.addView(idRow)
        val qp = { LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(8) } }
        val qRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(14), 0, 0) }
        qRow.addView(makeButton(T("选择机型", "Pick model")) { showModelDialog() }, qp())
        qRow.addView(makeButton(T("随机", "Random")) {
            randomAll()
            saveAll(T("已随机全部并保存", "Randomized and saved"))
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        quick.addView(qRow)
        val qRow2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(8), 0, 0) }
        qRow2.addView(makeButton(T("国家", "Country")) { showCarrierDialog(0) }, qp())
        qRow2.addView(makeButton(T("全关", "All off")) {
            for (r in rows.values) r.check.isChecked = false
            saveAll(T("已全部关闭", "All off")); refreshHeader()
        }.apply { background = rounded(Color.TRANSPARENT, 24, BORDER) }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        quick.addView(qRow2)
        val pRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(6), 0, 0) }
        editRow = pRow.apply { visibility = View.GONE }
        configBtn = smallButton(T("配置：默认", "Profile: Default")) { switchTo(null); selectTab(TAB_DEVICE) }
        pRow.addView(configBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        resetOverrideBtn = smallButton(T("跟随默认", "Use default")) { confirmResetOverride() }.apply { visibility = View.GONE }
        pRow.addView(resetOverrideBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(6) })
        quick.addView(pRow)
        quick.addView(View(this).apply { setBackgroundColor(SUBTLE) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)).apply { topMargin = dp(14); bottomMargin = dp(12) })
        val appsHead = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        appsTitle = TextView(this).apply { textSize = 14f; setTextColor(WHITE); setTypeface(typeface, Typeface.BOLD) }
        appsHead.addView(appsTitle, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        appsHead.addView(TextView(this).apply {
            text = T("选择", "Choose"); textSize = 14f; setTextColor(ACCENT_LIGHT); setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(12), dp(8), dp(4), dp(8)); setOnClickListener { showTargetsDialog() }
        })
        quick.addView(appsHead)
        appsList = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(8), 0, 0) }
        quick.addView(android.widget.HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(appsList) })
        appsEmpty = TextView(this).apply {
            text = T("还没有应用：加进来的应用在这个配置里有自己的数据和身份", "No apps yet - apps you add get their own data and IDs in this profile")
            textSize = 12f; setTextColor(MUTED); setPadding(0, dp(8), 0, 0)
        }
        quick.addView(appsEmpty)
        liveBar = makeCard(null).apply { visibility = View.GONE; background = rounded(WARN_CONT, 24) }
        liveBar.addView(TextView(this).apply {
            text = T("此配置未启用。这里的修改只保存到它自己。", "This profile isn't live. Changes here save to it only.")
            textSize = 13f; setTextColor(ON_WARN); setPadding(0, 0, 0, dp(10))
        })
        liveBar.addView(makeButton(T("启用此配置", "Make live"), primary = true) { viewingPhone?.let { n -> leaveProfile(); activatePhone(n); openPhone(n) } })
        page(TAB_DEVICE).addView(liveBar)
        page(TAB_DEVICE).addView(quick)

        // ---- field groups, folded, each on its tab ----
        val openState = prefs.getStringSet("ui_open", emptySet()) ?: emptySet()
        for (group in SpoofSchema.groups) {
            val tab = when (group) {
                // one page per profile: every section folded on it, in order
                else -> TAB_DEVICE
            }
            val (content2, refresh) = makeCollapsible(SpoofSchema.groupTitle(group), group in openState, group) { groupSummary(group) }
            summaryRefreshers.add(refresh)
            val action: Pair<String, () -> Unit>? = when (group) {
                SpoofSchema.G_SIM -> T("选择国家 / 运营商", "Choose country / carrier") to { showCarrierDialog(1) }
                SpoofSchema.G_SIM2 -> T("选择国家 / 运营商", "Choose country / carrier") to { showCarrierDialog(2) }
                SpoofSchema.G_CELL -> T("按 SIM 1 运营商生成", "Generate for SIM 1 carrier") to { fillCells(1, true) }
                SpoofSchema.G_CELL2 -> T("按 SIM 2 运营商生成", "Generate for SIM 2 carrier") to { fillCells(2, true) }
                else -> null
            }
            if (action != null) {
                content2.addView(smallButton(action.first) { action.second(); refreshHeader() }, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6); bottomMargin = dp(2) })
            }
            for (def in SpoofSchema.fields) if (def.group == group) addFieldRow(content2, def)
            page(tab).addView((content2.parent as View))
        }

        // ---- Apps: system-wide, all apps in scope, target apps ----
        val sysCard = makeCard(null)
        val sysRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val sysCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        sysCol.addView(TextView(this).apply {
            text = T("全局模式", "System-wide"); textSize = 15f; setTextColor(WHITE); setTypeface(typeface, Typeface.BOLD)
        })
        systemHint = TextView(this).apply { textSize = 12f; setTextColor(MUTED) }
        sysCol.addView(systemHint)
        sysRow.addView(sysCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        systemSwitch = android.widget.Switch(this).apply {
            isChecked = prefs.getBoolean(SpoofSchema.SYSTEM_KEY, false)
            thumbTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(ACCENT, MUTED))
            trackTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(ACCENT_LIGHT, BORDER))
            setOnCheckedChangeListener { _, _ -> refreshModeHints() }
        }
        sysRow.addView(systemSwitch)
        sysCard.addView(sysRow)
        val asRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(12), 0, 0) }
        val asCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        asCol.addView(TextView(this).apply {
            text = T("全部应用加入作用域", "All apps in scope"); textSize = 14f; setTextColor(WHITE); setTypeface(typeface, Typeface.BOLD)
        })
        autoScopeHint = TextView(this).apply { textSize = 12f; setTextColor(MUTED) }
        asCol.addView(autoScopeHint)
        asRow.addView(asCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        asRow.addView(android.widget.Switch(this).apply {
            isChecked = AutoScope.isOn(this@MainActivity)
            thumbTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(ACCENT, MUTED))
            trackTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(ACCENT_LIGHT, BORDER))
            setOnCheckedChangeListener { _, on ->
                prefs.edit().putBoolean(AutoScope.ON_KEY, on).commit()
                refreshModeHints()
                runAutoScope()
            }
        })
        sysCard.addView(asRow)
        sysCard.addView(smallButton(T("保持真实的应用", "Apps left real")) { showExcludeDialog() }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) })
        phoneBtn = smallButton(phoneLabel()) { showPhoneProfiles() }.apply { visibility = View.GONE }
        sysCard.addView(phoneBtn, 0, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        // Profiles tab: the list of profiles (one live), then the live profile's settings and its apps
        phoneList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        page(TAB_APPS).addView(phoneList, 0)
        settingsTop = sysCard
        refreshPhones()

        val scopeCard = makeCard(null)
        val scRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val scCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scCol.addView(TextView(this).apply {
            text = T("此配置中的应用", "Apps in this profile"); textSize = 14f; setTextColor(WHITE); setTypeface(typeface, Typeface.BOLD)
        })
        scopeHint = TextView(this).apply { textSize = 12f; setTextColor(MUTED) }
        scCol.addView(scopeHint)
        scRow.addView(scCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        targetBtn = smallButton(T("选择", "Choose")) { showTargetsDialog() }
        scRow.addView(targetBtn)
        scopeCard.addView(scRow)
        // apps live in the identity header now (scopeCard kept only for its hint text)
        renderAppsList()

        // ---- Settings: live status board ----
        page(TAB_SETTINGS).addView(settingsTop)
        buildSettingsPage(page(TAB_SETTINGS))

        // ---- compact Save, above the bottom bar ----
        saveBtn = makeButton(T("保存", "Save"), primary = true) { saveAll(T("已保存", "Saved")) }.apply {
            textSize = 14f; elevation = dp(6).toFloat()
            minHeight = dp(44); minimumHeight = dp(44)
            setPadding(dp(22), dp(8), dp(22), dp(8))
            background = rounded(ACCENT, 22)
        }
        content.addView(saveBtn, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.END).apply {
            rightMargin = dp(16); bottomMargin = dp(14)
        })

        // ---- bottom navigation bar, docked like major apps; its background runs under the system nav bar ----
        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; setBackgroundColor(NAV_BG)
            setPadding(0, dp(6), 0, dp(6))
        }
        val tabs = listOf(
            Triple("ic_m_smartphone", "▯", T("设备", "Device")),
            Triple("ic_m_sim_card", "▤", "SIM"),
            Triple("ic_m_wifi", "≋", T("网络", "Network")),
            Triple("ic_m_apps", "▦", T("配置", "Profiles")),
            Triple("ic_m_settings", "⚙", T("设置", "Settings"))
        )
        for ((i, t) in tabs.withIndex()) {
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
                setOnClickListener { selectTab(i) }
                contentDescription = t.third
            }
            val pill = LinearLayout(this).apply { gravity = Gravity.CENTER }
            val ic = iconView(t.first, t.second, 22, MUTED)
            pill.addView(ic)
            item.addView(pill, LinearLayout.LayoutParams(dp(60), dp(32)))
            val label = TextView(this).apply { text = t.third; textSize = 11f; setTextColor(MUTED); gravity = Gravity.CENTER; setPadding(0, dp(3), 0, 0) }
            item.addView(label)
            tabViews.add(Triple(pill, ic, label))
            nav.addView(item, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        // no bottom bar: Profiles is the front page, a profile opens its own page, ⚙ opens settings

        // Edge-to-edge (forced on Android 15): header clears the status bar, the bar clears the nav bar
        frame.setOnApplyWindowInsetsListener { _, insets ->
            var t: Int; var b: Int
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                val i = insets.getInsets(android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout())
                val ime = insets.getInsets(android.view.WindowInsets.Type.ime())
                t = i.top; b = maxOf(i.bottom, ime.bottom)
            } else {
                t = insets.systemWindowInsetTop
                b = insets.systemWindowInsetBottom
            }
            top.setPadding(dp(16), dp(8) + t, dp(12), dp(8))
            content.setPadding(0, 0, 0, b)
            insets
        }
        // Mirage opens on the Profiles list
        selectTab(TAB_APPS)
        return frame
    }

    private fun selectTab(i: Int) {
        currentTab = i
        prefs.edit().putInt("ui_tab", i).apply()
        for ((k, sv) in pageScrolls.withIndex()) sv.visibility = if (k == i) View.VISIBLE else View.GONE
        for ((k, tv) in tabViews.withIndex()) {
            val on = k == i
            tv.first.background = if (on) rounded(Color.parseColor("#24365C"), 16) else null
            val c = if (on) ACCENT_LIGHT else MUTED
            (tv.second as? android.widget.ImageView)?.setColorFilter(c)
            (tv.second as? TextView)?.setTextColor(c)
            tv.third.setTextColor(if (on) WHITE else MUTED)
            tv.third.setTypeface(null, if (on) Typeface.BOLD else Typeface.NORMAL)
        }
        // changes save on their own (leaving a profile, leaving the app)
        if (::saveBtn.isInitialized) saveBtn.visibility = View.GONE
        if (::titleView.isInitialized) {
            val home = i == TAB_APPS
            backBtn.visibility = if (home) View.GONE else View.VISIBLE
            statusChip.visibility = View.GONE
            logoView.visibility = if (home) View.VISIBLE else View.GONE
            val prof = i == TAB_DEVICE && editingApp == null
            headLive.visibility = if (prof) View.VISIBLE else View.GONE
            if (prof) {
                val n = viewingPhone ?: phoneRoot().optString("active", T("默认", "Default"))
                headLive.setOnCheckedChangeListener(null)
                headLive.isChecked = viewingPhone == null && prefs.getBoolean(MASTER_KEY, true)
                headLive.contentDescription = "Live: $n"
                headLive.setOnCheckedChangeListener { _, c ->
                    if (c) {
                        val vp = viewingPhone
                        if (vp != null) { leaveProfile(); activatePhone(vp); openPhone(vp) } else activatePhone(n)
                    } else if (viewingPhone == null) {
                        prefs.edit().putBoolean(MASTER_KEY, false).commit()
                        saveAll(T("Mirage 已关闭：设置都保留", "Mirage off: settings kept")); renderChip()
                    }
                }
            }
            langBtn.visibility = if (home) View.VISIBLE else View.GONE
            gearBtn.visibility = if (home) View.VISIBLE else View.GONE
            titleView.text = when {
                home -> "Mirage"
                i == TAB_SETTINGS -> T("设置", "Settings")
                editingApp != null -> appLabelMap()[editingApp!!] ?: editingApp!!
                else -> (viewingPhone ?: phoneRoot().optString("active", T("默认", "Default"))) + if (viewingPhone == null && prefs.getBoolean(MASTER_KEY, true)) T(" · 使用中", " · live") else ""
            }
            liveBar.visibility = if (i == TAB_DEVICE && viewingPhone != null) View.VISIBLE else View.GONE
            pageScrolls.getOrNull(i)?.scrollTo(0, 0)
        }
        if (i == TAB_SETTINGS) startBoard() else stopBoard()
    }

    // ------------------------------------------------------------------ sandbox profiles (per app)

    /** The default profile's enabled fields, as saved. */
    private fun savedDefaultFields(): LinkedHashMap<String, String> {
        val m = LinkedHashMap<String, String>()
        for (def in SpoofSchema.fields) {
            if (prefs.getBoolean(SpoofSchema.onKey(def.key), false)) {
                val v = (prefs.getString(SpoofSchema.valKey(def.key), "") ?: "").trim()
                if (v.isNotEmpty()) m[def.key] = v
            }
        }
        return m
    }

    /** Writes the default blob and every app blob from what is saved (no UI read) and publishes them. */
    private fun publishSaved(): Boolean {
        val sw = prefs.getBoolean(SpoofSchema.SYSTEM_KEY, false)
        val defaultBlob = SpoofSchema.makeBlob(savedDefaultFields(), targets, sw)
        val appJson = mapToJson(appBlobs())
        prefs.edit().putStringSet(SpoofSchema.TARGETS_KEY, HashSet(targets))
            .putString(SpoofSchema.BLOB_KEY, defaultBlob).putString(SpoofSchema.APP_BLOBS_KEY, appJson).commit()
        return RemotePrefs.publish(defaultBlob, appJson)
    }

    /** Makes [id] the app's own profile in the hook config (fields + its id). */
    private fun activateBlob(pkg: String, id: String) {
        if (Profiles.fieldsOf(this, pkg, id) == null) Profiles.putFields(this, pkg, id, Profiles.rerolled(savedDefaultFields()))
        Profiles.activate(this, pkg, id)
    }


    /** First use: the app's current data and identity become profile "Main" (p0). */
    private fun profilesInit(pkg: String): Profiles.AppProfiles {
        Profiles.get(this, pkg)?.let { return it }
        val own = appBlobs()[pkg]
        val base = try {
            val o = JSONObject(own ?: "").optJSONObject("fields")
            val m = LinkedHashMap<String, String>()
            if (o != null) { val it = o.keys(); while (it.hasNext()) { val k = it.next(); m[k] = o.optString(k) } }
            m
        } catch (_: Throwable) { LinkedHashMap() }
        val fields = if (base.isEmpty()) savedDefaultFields() else base
        val ap = Profiles.AppProfiles("p0", 1, listOf(Profiles.Profile("p0", T("主账号", "Main"))))
        Profiles.put(this, pkg, ap)
        Profiles.putFields(this, pkg, "p0", fields)
        activateBlob(pkg, "p0")
        if (targets.isNotEmpty() && pkg !in targets) targets.add(pkg)
        publishSaved()
        return ap
    }

    private fun showProfileApps() {
        val pm = packageManager
        val intent = Intent(Intent.ACTION_MAIN, null).addCategory(Intent.CATEGORY_LAUNCHER)
        val withProfiles = Profiles.apps(this)
        val apps = pm.queryIntentActivities(intent, 0).map { it.activityInfo }.distinctBy { it.packageName }
            .filter { it.packageName != packageName }
            .map { ai -> Triple(ai.packageName, ai.loadLabel(pm).toString(), ai) }
            .sortedBy { (if (it.first in withProfiles) "0" else "1") + it.second.lowercase() }
        val all = T("全部", "All")
        val hasChip = T("有配置", "With profiles")
        val items = apps.map { (pkg, label, ai) ->
            val ap = Profiles.get(this, pkg)
            PickerSheet.Item(
                badge = label.take(1).uppercase(), title = label,
                subtitle = if (ap != null) T("${ap.list.size} 个配置 · 当前 ", "${ap.list.size} profiles · using ") + (ap.list.firstOrNull { it.id == ap.active }?.name ?: ap.active) else pkg,
                keywords = pkg, chip = if (ap != null) hasChip else "-", key = pkg, iconLoader = { ai.loadIcon(pm) },
                onPick = { showProfiles(pkg, label) }
            )
        }
        PickerSheet(this).show(T("应用配置 · 沙盒", "App profiles · sandbox"), T("搜索应用", "Search apps"), items, listOf(all, hasChip), all, all)
    }

    // ------------------------------------------------------------------ system-wide phone profiles

    private fun phoneRoot(): JSONObject = try { JSONObject(prefs.getString("phone_profiles", "{}") ?: "{}") } catch (_: Throwable) { JSONObject() }
    private fun phoneLabel(): String = T("手机配置：", "Phone profile: ") + phoneRoot().optString("active", T("默认", "Default")) + " ▾"

    /** Saves the default identity as it is now under the active phone profile's name. */
    private fun storePhone(r: JSONObject, name: String, fresh: Boolean = false) {
        val list = r.optJSONObject("list") ?: JSONObject()
        // which app profile holds each of its apps' data right now (a fresh profile has none yet)
        val apps = JSONObject()
        val had = (r.optJSONObject("list")?.optJSONObject(name)?.optJSONObject("_apps"))
        if (!fresh) for (p in targets) (Profiles.get(this, p)?.active ?: had?.optString(p, "")?.ifEmpty { null })?.let { apps.put(p, it) }
        list.put(name, JSONObject(savedDefaultFields() as Map<*, *>).put("_targets", org.json.JSONArray(targets.toList())).put("_apps", apps))
        r.put("list", list).put("active", name)
        prefs.edit().putString("phone_profiles", r.toString()).commit()
    }

    private fun usePhone(name: String) {
        saveAll(null)
        val r = phoneRoot()
        storePhone(r, r.optString("active", T("默认", "Default")))
        val f = r.optJSONObject("list")?.optJSONObject(name) ?: return
        val e = prefs.edit()
        for (def in SpoofSchema.fields) {
            val v = f.optString(def.key, "")
            e.putBoolean(SpoofSchema.onKey(def.key), v.isNotEmpty()).putString(SpoofSchema.valKey(def.key), v)
        }
        e.commit()
        r.put("active", name); prefs.edit().putString("phone_profiles", r.toString()).commit()
        f.optJSONArray("_targets")?.let { a ->
            val before = HashSet(targets)
            targets.clear(); for (i in 0 until a.length()) targets.add(a.getString(i))
            val add = targets - before; val drop = before - targets - Profiles.apps(this)
            Thread { for (p in add) AutoScope.ensure(applicationContext, p); for (p in drop) AutoScope.release(applicationContext, p) }.start()
            refreshTargetBtn(); renderAppsList()
        }
        editingApp = null; loadSaved(); refreshHeader(); refreshConfigBtn()
        saveAll(T("已切换到 $name", "Switched to $name"))
        bindPhoneApps(name) { refreshPhones() }
        refreshPhones()
    }

    /** Puts each app's data on the app profile this phone profile owns; makes one when another phone profile holds it. */
    private fun bindPhoneApps(name: String, done: () -> Unit) {
        val r = phoneRoot(); val list = r.optJSONObject("list") ?: JSONObject()
        val me = list.optJSONObject(name) ?: JSONObject()
        val mine = me.optJSONObject("_apps") ?: JSONObject()
        val plan = LinkedHashMap<String, String>()
        val pkgs = (targets + Profiles.apps(this)).filter { it != packageName && Profiles.safe(it) && isInstalled(it) }.toSortedSet()
        for (pkg in pkgs) {
            if (pkg !in targets) { if (Profiles.get(this, pkg) != null) plan[pkg] = "p0"; continue }
            val others = ArrayList<String>()
            for (k in list.keys().asSequence().toList()) if (k != name) list.optJSONObject(k)?.let { o ->
                val t = o.optJSONArray("_targets"); var has = false
                if (t != null) for (i in 0 until t.length()) if (t.optString(i) == pkg) has = true
                if (has) others.add(o.optJSONObject("_apps")?.optString(pkg, "")?.ifEmpty { null } ?: "p0")
            }
            val exists = Profiles.get(this, pkg)?.list?.map { it.id } ?: listOf("p0")
            var id = Profiles.pickFor(mine.optString(pkg, "").ifEmpty { null }, exists, others)
            if (id == null) {
                val ap = Profiles.added(profilesInit(pkg), name)
                Profiles.put(this, pkg, ap)
                id = ap.list.last().id
                Profiles.putFields(this, pkg, id, Profiles.rerolled(savedDefaultFields()))
            }
            plan[pkg] = id
            mine.put(pkg, id)
        }
        me.put("_apps", mine); list.put(name, me)
        prefs.edit().putString("phone_profiles", phoneRoot().put("list", list).toString()).commit()
        val app = applicationContext
        Thread {
            val errs = ArrayList<String>()
            for ((pkg, id) in plan) {
                if (Profiles.get(app, pkg) == null) continue
                val e = try { Profiles.switchNow(app, pkg, id) } catch (t: Throwable) { t.toString() }
                if (e != null) errs.add("$pkg: $e")
            }
            runOnUiThread {
                if (errs.isNotEmpty()) toast(T("部分应用数据未切换：", "Some apps' data didn't switch: ") + errs.joinToString("; ").take(160))
                renderAppsList(); done()
            }
        }.start()
    }

    private fun showPhoneProfiles() { selectTab(TAB_APPS); refreshPhones() }

    /** + New profile: a random full phone identity, made live at once with its own sandboxed apps. */
    private fun newPhone() {
        saveAll(null)
        val r0 = phoneRoot(); val active = r0.optString("active", T("默认", "Default"))
        val count = (r0.optJSONObject("list")?.length() ?: 0) + 1
        val et = makeInput("profile-$count").apply { setText("profile-$count"); selectAll() }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle(T("新配置名称", "New profile name")).setView(et)
            .setPositiveButton("OK") { _, _ ->
                val n = et.text.toString().trim().take(40).ifEmpty { "profile-$count" }
                if (phoneRoot().optJSONObject("list")?.has(n) == true) { toast(T("名称已存在", "That name exists")); return@setPositiveButton }
                storePhone(phoneRoot(), active)
                // a new profile starts with its own identity and no apps; apps are added inside it
                targets.clear(); refreshTargetBtn()
                randomAll(); saveAll(null); storePhone(phoneRoot(), n, fresh = true)
                prefs.edit().putBoolean(MASTER_KEY, true).commit(); systemSwitch.isChecked = true
                editingApp = null; loadSaved(); refreshHeader(); refreshConfigBtn()
                saveAll(T("已创建并启用 $n", "Created $n, now live"))
                bindPhoneApps(n) { refreshPhones() }
                renderChip(); refreshPhones()
            }.setNegativeButton(T("取消", "Cancel"), null).show()
    }

    /** Makes [n] the live profile: the whole phone takes its identity (system-wide), Mirage on. */
    private fun activatePhone(n: String) {
        prefs.edit().putBoolean(MASTER_KEY, true).commit()
        systemSwitch.isChecked = true
        if (n != phoneRoot().optString("active", T("默认", "Default"))) usePhone(n)
        else saveAll(T("$n 已启用", "$n is live"))
        renderChip(); refreshPhones()
    }

    private fun phoneMenu(n: String) {
        val r0 = phoneRoot()
        val active = r0.optString("active", T("默认", "Default"))
        val last = (r0.optJSONObject("list")?.length() ?: 1) <= 1
        val acts = ArrayList<String>()
        if (n != active || !prefs.getBoolean(MASTER_KEY, true)) acts.add(T("启用", "Make live"))
        acts.add(T("编辑身份", "Edit identity")); acts.add(T("重命名", "Rename")); acts.add(T("复制", "Duplicate"))
        acts.add(if (last) T("重置", "Reset") else T("删除", "Delete"))
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle(n).setItems(acts.toTypedArray()) { _, i ->
            val a = acts[i]
            val cur = phoneRoot(); val l = cur.optJSONObject("list") ?: JSONObject()
            when (a) {
                T("编辑身份", "Edit identity") -> openPhone(n)
                T("启用", "Make live") -> activatePhone(n)
                T("重置", "Reset") -> AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setTitle(T("重置 $n？", "Reset $n?")).setMessage(T("最后一个配置不能删除：它会换成新的随机身份。", "The last profile can't be deleted: it gets a new random identity."))
                    .setPositiveButton(T("重置", "Reset")) { _, _ ->
                        if (n != active) usePhone(n)
                        editingApp = null; loadSaved(); randomAll(); saveAll(T("已重置 $n", "$n reset")); refreshHeader(); refreshPhones()
                    }.setNegativeButton(T("取消", "Cancel"), null).show()
                T("删除", "Delete") -> confirmDeletePhone(n)
                else -> {
                    val dup = a == T("复制", "Duplicate")
                    val et = makeInput(n).apply { setText(if (dup) "$n-copy" else n) }
                    AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle(a).setView(et)
                        .setPositiveButton("OK") { _, _ ->
                            val nn = et.text.toString().trim().take(40)
                            if (nn.isNotEmpty() && !l.has(nn)) {
                                if (n == active) storePhone(cur, n)
                                val l2 = phoneRoot().optJSONObject("list") ?: l
                                val src = l2.optJSONObject(n) ?: JSONObject()
                                // a copy gets its own app data (made when it goes live), never the original's
                                l2.put(nn, if (dup) JSONObject(src.toString()).apply { remove("_apps") } else src)
                                val c2 = phoneRoot()
                                if (!dup) { l2.remove(n); if (c2.optString("active") == n) c2.put("active", nn) }
                                prefs.edit().putString("phone_profiles", c2.put("list", l2).toString()).commit()
                                refreshPhones()
                            }
                        }.setNegativeButton(T("取消", "Cancel"), null).show()
                }
            }
        }.show()
    }

    /** Delete a phone profile; the live one hands over to another profile or turns Mirage off first. */
    private fun confirmDeletePhone(n: String) {
        val r = phoneRoot(); val active = r.optString("active", T("默认", "Default"))
        val list = r.optJSONObject("list") ?: JSONObject()
        val others = list.keys().asSequence().toList().filter { it != n }.sorted()
        val f = list.optJSONObject(n)
        val appN = f?.optJSONArray("_targets")?.length() ?: 0
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0) }
        box.addView(TextView(this).apply {
            text = T("会删除它的身份和应用列表（${appN} 个应用）。", "Its identity and its app list go (" + plural(appN, "个应用", "app", "apps") + ").")
            setTextColor(WHITE); textSize = 14f
        })
        val wipe = CheckBox(this).apply { text = T("同时删除它的应用沙盒数据", "Also delete its apps' sandboxed data"); setTextColor(WHITE); isChecked = false }
        box.addView(wipe)
        val isLive = n == active
        val group = android.widget.RadioGroup(this)
        if (isLive) {
            box.addView(TextView(this).apply { text = T("它正在使用，删除后：", "It's live. After deleting:"); setTextColor(MUTED); textSize = 13f; setPadding(0, dp(10), 0, dp(4)) })
            for ((i, o) in others.withIndex()) group.addView(android.widget.RadioButton(this).apply {
                id = 1000 + i; text = T("启用 $o", "Make $o live"); setTextColor(WHITE)
            })
            group.addView(android.widget.RadioButton(this).apply { id = 999; text = T("关闭 Mirage", "Turn Mirage off"); setTextColor(WHITE) })
            group.check(if (others.isNotEmpty()) 1000 else 999)
            box.addView(group)
        }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(T("删除 $n？", "Delete $n?")).setView(box)
            .setPositiveButton(T("删除", "Delete")) { _, _ ->
                val apps = f?.optJSONObject("_apps")
                if (isLive) {
                    val pick = group.checkedRadioButtonId
                    if (pick >= 1000 && pick - 1000 < others.size) activatePhone(others[pick - 1000])
                    else {
                        val next = others.firstOrNull()
                        prefs.edit().putBoolean(MASTER_KEY, false).commit()
                        if (next != null) usePhone(next)
                        saveAll(null); renderChip()
                    }
                }
                val c = phoneRoot(); val l = c.optJSONObject("list") ?: JSONObject()
                l.remove(n); prefs.edit().putString("phone_profiles", c.put("list", l).toString()).commit()
                if (wipe.isChecked && apps != null) {
                    // only parked sandboxes no other profile uses; never the app's live data or Main
                    val used = HashSet<String>()
                    for (k in l.keys().asSequence().toList()) l.optJSONObject(k)?.optJSONObject("_apps")?.let { o -> for (p in o.keys().asSequence().toList()) used.add(p + "/" + o.optString(p)) }
                    val app = applicationContext
                    val jobs = apps.keys().asSequence().toList().map { it to apps.optString(it) }
                        .filter { (p, id) -> id != "p0" && "$p/$id" !in used && Profiles.safe(p, id) }
                    Thread {
                        for ((p, id) in jobs) {
                            val ap = Profiles.get(app, p) ?: continue
                            if (ap.active == id) continue
                            if (RootProps.runSu(Profiles.deleteScript(p, id))?.contains("MIRAGE_OK") == true) {
                                Profiles.put(app, p, ap.copy(list = ap.list.filter { it.id != id }))
                                Profiles.putFields(app, p, id, null)
                            }
                        }
                        runOnUiThread { renderAppsList() }
                    }.start()
                }
                toast(T("已删除 $n", "Deleted $n")); refreshPhones()
            }.setNegativeButton(T("取消", "Cancel"), null).show()
    }

    private lateinit var phoneList: LinearLayout

    /** Home: status hero, then one card per phone profile (one live at a time). */
    private fun refreshPhones() {
        if (::phoneBtn.isInitialized) phoneBtn.text = phoneLabel()
        if (!::phoneList.isInitialized) return
        phoneList.removeAllViews()
        val r = phoneRoot(); val active = r.optString("active", T("默认", "Default"))
        if (r.optJSONObject("list")?.has(active) != true) storePhone(r, active)
        val list = phoneRoot().optJSONObject("list") ?: JSONObject()
        val names = list.keys().asSequence().toList().sortedBy { (if (it == active) "0" else "1") + it.lowercase() }
        val on = prefs.getBoolean(MASTER_KEY, true)

        // ---- hero status card
        val lsp = RemotePrefs.service != null
        val (state, sc, sbg) = when {
            !on -> Triple(T("Mirage 已关闭", "Mirage Off"), MUTED, CARD)
            lsp && lastStatus == null -> Triple(T("需要重启", "Reboot needed"), ON_WARN, WARN_CONT)
            lsp -> Triple(T("Mirage 运行中", "Mirage Active"), ON_OK, OK_CONT)
            else -> Triple(T("LSPosed 未连接", "LSPosed not connected"), ON_BAD, BAD_CONT)
        }
        val hero = makeCard(null).apply { background = rounded(sbg, 24); setPadding(dp(20), dp(18), dp(20), dp(14)) }
        val hRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val hCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        hCol.addView(TextView(this).apply { text = state; textSize = 18f; setTextColor(sc); setTypeface(typeface, Typeface.BOLD) })
        hCol.addView(TextView(this).apply { text = T("当前：$active", "Live: $active"); textSize = 13f; setTextColor(if (on) sc else MUTED); setPadding(0, dp(2), 0, 0) })
        hRow.addView(hCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        hRow.addView(mSwitch(on, T("Mirage 开关", "Mirage on/off")).apply {
            setOnCheckedChangeListener { _, c ->
                prefs.edit().putBoolean(MASTER_KEY, c).commit()
                saveAll(if (c) T("Mirage 已开启", "Mirage on") else T("Mirage 已关闭：设置都保留，重开应用后生效", "Mirage off: settings kept, reopen apps to see real values"))
                ui.post { refreshPhones() }
            }
        })
        hero.addView(hRow)
        val chips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(12), 0, 0) }
        val sw = prefs.getBoolean(SpoofSchema.SYSTEM_KEY, false)
        chips.addView(chip("LSPosed " + if (lsp) "✓" else "✗", if (lsp) ON_OK else ON_BAD, if (lsp) OK_CONT else BAD_CONT))
        chips.addView(chip("Root " + when (rootState) { true -> "✓"; false -> "✗"; else -> "…" }, if (rootState == false) ON_BAD else ON_OK, if (rootState == false) BAD_CONT else OK_CONT))
        chips.addView(chip(T("全局 ", "System-wide ") + if (sw) T("开", "on") else T("关", "off"), if (sw) ON_OK else MUTED, if (sw) OK_CONT else BTN_BG))
        hero.addView(android.widget.HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(chips) })
        hero.addView(TextView(this).apply {
            text = T("使用说明", "How it works"); textSize = 13f; setTextColor(ACCENT_LIGHT); setPadding(0, dp(10), dp(8), dp(4))
            setOnClickListener { showHelp() }
        })
        phoneList.addView(hero)

        // ---- header
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(4), dp(8), 0, dp(10)) }
        head.addView(TextView(this).apply {
            text = T("配置 · ${names.size}", "Profiles · ${names.size}"); textSize = 14f; setTextColor(MUTED); setTypeface(typeface, Typeface.BOLD)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        head.addView(makeButton(T("新建", "New"), primary = true) { newPhone() }.apply {
            textSize = 14f; minHeight = dp(40); minimumHeight = dp(40); setPadding(dp(18), dp(6), dp(20), dp(6))
            setCompoundDrawablesRelativeWithIntrinsicBounds(icon("ic_m_add"), 0, 0, 0); compoundDrawablePadding = dp(6)
            compoundDrawableTintList = ColorStateList.valueOf(Color.WHITE)
            contentDescription = T("新建配置", "New profile")
        })
        phoneList.addView(head)

        // ---- profile cards
        for (n in names) {
            val f = if (n == active) JSONObject(savedDefaultFields() as Map<*, *>).put("_targets", org.json.JSONArray(targets.toList())) else list.optJSONObject(n)
            val isLive = n == active && on
            val card = makeCard(null).apply { background = rounded(if (isLive) PRIMARY_CONT else CARD, 24) }
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val brand = f?.optString("brand").orEmpty()
            row.addView(brandTile(brand.ifEmpty { "?" }, 44), LinearLayout.LayoutParams(dp(44), dp(44)).apply { rightMargin = dp(12) })
            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            col.addView(TextView(this).apply {
                text = n + if (isLive) T(" · 使用中", " · live") else ""
                textSize = 16f; setTextColor(WHITE); setTypeface(typeface, Typeface.BOLD); maxLines = 1
            })
            col.addView(TextView(this).apply {
                text = deviceTitle(brand, f?.optString("model").orEmpty()).ifEmpty { T("未设置机型", "No model set") }
                textSize = 13f; setTextColor(WHITE); maxLines = 1
            })
            col.addView(TextView(this).apply {
                textSize = 12f; setTextColor(MUTED); maxLines = 1
                text = listOfNotNull(
                    f?.optString("sim_operator_name")?.ifEmpty { null }?.let { (flag(f.optString("sim_country")) + " " + it).trim() },
                    f?.optString("timezone")?.ifEmpty { null }
                ).joinToString("  ·  ")
            })
            row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(mSwitch(isLive, "Live: $n").apply {
                setOnCheckedChangeListener { _, c ->
                    if (c) activatePhone(n)
                    else if (n == active) {
                        prefs.edit().putBoolean(MASTER_KEY, false).commit()
                        saveAll(T("Mirage 已关闭：设置都保留", "Mirage off: settings kept")); renderChip()
                    }
                    ui.post { refreshPhones() }
                }
            })
            card.addView(row)
            // overlapping app icons + count + more
            val apps = ArrayList<String>()
            f?.optJSONArray("_targets")?.let { a -> for (i in 0 until a.length()) a.optString(i).takeIf { isInstalled(it) }?.let { apps.add(it) } }
            val foot = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(56), dp(8), 0, 0) }
            for ((i, pkg) in apps.take(5).withIndex()) foot.addView(appIcon(pkg, 24).apply {
                (layoutParams as LinearLayout.LayoutParams).leftMargin = if (i == 0) 0 else -dp(6)
            })
            if (apps.size > 5) foot.addView(TextView(this).apply { text = "+${apps.size - 5}"; textSize = 11f; setTextColor(MUTED); setPadding(dp(6), 0, 0, 0) })
            foot.addView(TextView(this).apply {
                text = plural(apps.size, "个应用", "app", "apps"); textSize = 12f; setTextColor(MUTED); setPadding(if (apps.isEmpty()) 0 else dp(8), 0, 0, 0)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            foot.addView(TextView(this).apply {
                text = "⋮"; textSize = 20f; setTextColor(MUTED); setPadding(dp(14), 0, dp(6), 0); contentDescription = T("更多", "More")
                setOnClickListener { phoneMenu(n) }
            })
            card.addView(foot)
            card.contentDescription = n
            card.setOnClickListener { openPhone(n) }
            card.setOnLongClickListener { phoneMenu(n); true }
            phoneList.addView(card)
        }
    }

    /** Takes an app out of Mirage: back to Main, its profiles, shortcuts, own identity and scope row go. */
    private fun removeApp(pkg: String, label: String, after: () -> Unit) {
        val box = android.widget.CheckBox(this).apply { text = T("同时删除配置数据", "Also delete profile data"); isChecked = true; setTextColor(WHITE) }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(T("从 Mirage 移除 $label？", "Remove $label from Mirage?"))
            .setMessage(T("应用的真实主账号数据保留。", "The app keeps its real Main data."))
            .setView(box)
            .setPositiveButton(T("移除", "Remove")) { _, _ ->
                val wipe = box.isChecked
                Thread {
                    val ap = Profiles.get(this, pkg)
                    var err: String? = null
                    if (ap != null && ap.active != "p0") err = Profiles.switchNow(applicationContext, pkg, "p0")
                    if (err == null && ap != null) {
                        if (wipe) for (p in ap.list) if (p.id != "p0") RootProps.runSu(Profiles.deleteScript(pkg, p.id))
                        try { getSystemService(android.content.pm.ShortcutManager::class.java)?.disableShortcuts(ap.list.map { "$pkg/${it.id}" }) } catch (_: Throwable) {}
                        for (p in ap.list) Profiles.putFields(this, pkg, p.id, null)
                        Profiles.remove(this, pkg)
                    }
                    if (err == null) AutoScope.release(applicationContext, pkg)
                    runOnUiThread {
                        if (err != null) { toast(T("移除失败：$err", "Remove failed: $err")); return@runOnUiThread }
                        val m = appBlobs(); m.remove(pkg); prefs.edit().putString(SpoofSchema.APP_BLOBS_KEY, mapToJson(m)).commit()
                        targets.remove(pkg); if (editingApp == pkg) { editingApp = null; loadSaved(); refreshHeader(); refreshConfigBtn() }
                        publishSaved(); renderAppsList(); toast(T("已移除 $label", "Removed $label")); after()
                    }
                }.start()
            }.setNegativeButton(T("取消", "Cancel"), null).show()
    }

    /** The faked apps (targets, apps with their own profile or sandbox profiles), each opening its page. */
    /** The profile's apps as a strip of real icons inside the identity header; a dashed + tile adds more. */
    private fun renderAppsList() {
        if (!::appsList.isInitialized) return
        appsList.removeAllViews()
        val pkgs = targets.filter { it != packageName && isInstalled(it) }.sortedBy { appLabel(it).lowercase() }
        if (::appsTitle.isInitialized) appsTitle.text = T("此配置中的应用 · ${pkgs.size}", "Apps in this profile · ${pkgs.size}")
        if (::appsEmpty.isInitialized) appsEmpty.visibility = if (pkgs.isEmpty()) View.VISIBLE else View.GONE
        val live = viewingPhone == null && prefs.getBoolean(MASTER_KEY, true)
        for (pkg in pkgs) {
            val ap = Profiles.get(this, pkg)
            val tile = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; contentDescription = "App: " + appLabel(pkg) }
            val iconBox = FrameLayout(this)
            iconBox.addView(appIcon(pkg, 52), FrameLayout.LayoutParams(dp(52), dp(52)))
            if (live && ap != null) iconBox.addView(View(this).apply { background = rounded(GREEN, 7, CARD) },
                FrameLayout.LayoutParams(dp(14), dp(14), Gravity.TOP or Gravity.END))
            tile.addView(iconBox, LinearLayout.LayoutParams(dp(56), dp(56)))
            tile.addView(TextView(this).apply {
                text = appLabel(pkg); textSize = 11f; setTextColor(WHITE); maxLines = 1; gravity = Gravity.CENTER
                ellipsize = android.text.TextUtils.TruncateAt.END
            }, LinearLayout.LayoutParams(dp(60), ViewGroup.LayoutParams.WRAP_CONTENT))
            val pname = ap?.list?.firstOrNull { it.id == ap.active }?.takeIf { it.id != "p0" }?.name
            if (pname != null) tile.addView(TextView(this).apply {
                text = pname; textSize = 10f; setTextColor(MUTED); maxLines = 1; gravity = Gravity.CENTER
                ellipsize = android.text.TextUtils.TruncateAt.END
            }, LinearLayout.LayoutParams(dp(60), ViewGroup.LayoutParams.WRAP_CONTENT))
            tile.setOnClickListener { if (viewingPhone != null) toast(T("先启用此配置", "Make this profile live first")) else showProfiles(pkg, appLabel(pkg)) }
            tile.setOnLongClickListener { appSheet(pkg); true }
            appsList.addView(tile, LinearLayout.LayoutParams(dp(64), ViewGroup.LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(6) })
        }
        // dashed add tile
        val add = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; contentDescription = T("添加应用", "Add apps") }
        add.addView(TextView(this).apply {
            text = "+"; textSize = 24f; setTextColor(MUTED); gravity = Gravity.CENTER
            background = GradientDrawable().apply { cornerRadius = dp(14).toFloat(); setStroke(dp(1), BORDER, dp(4).toFloat(), dp(3).toFloat()) }
        }, LinearLayout.LayoutParams(dp(52), dp(52)).apply { topMargin = dp(2) })
        add.setOnClickListener { showTargetsDialog() }
        appsList.addView(add, LinearLayout.LayoutParams(dp(64), ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    /** Long-press on an app tile: open its sandbox, take it out of this profile, or out of Mirage. */
    private fun appSheet(pkg: String) {
        val label = appLabel(pkg)
        val acts = arrayOf(T("打开沙盒", "Open sandbox"), T("从此配置移除", "Remove from this profile"), T("从 Mirage 移除", "Remove from Mirage"))
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle(label).setItems(acts) { _, i ->
            when (i) {
                0 -> if (viewingPhone != null) toast(T("先启用此配置", "Make this profile live first")) else showProfiles(pkg, label)
                1 -> {
                    targets.remove(pkg); saveAll(T("已从此配置移除 $label", "Removed $label from this profile"))
                    if (viewingPhone == null) storePhone(phoneRoot(), phoneRoot().optString("active", T("默认", "Default")))
                    renderAppsList()
                }
                else -> if (viewingPhone != null) toast(T("先启用此配置", "Make this profile live first")) else removeApp(pkg, label) { renderAppsList() }
            }
        }.show()
    }

    private fun profileSummary(f: Map<String, String>?): String {
        if (f == null) return T("未设置", "not set")
        val model = listOf(f["brand"], f["model"]).filter { !it.isNullOrEmpty() }.joinToString(" ")
        val imei = f["imei"]?.takeLast(4)?.let { "IMEI …$it" }
        val sim = f["sim_operator_name"]
        return listOfNotNull(model.ifEmpty { null }, imei, sim).joinToString(" · ").ifEmpty { T("${f.size} 项", "${f.size} fields") }
    }

    /** Full-screen profile manager for one app: launch, edit, rename, delete, add. */
    private fun showProfiles(pkg: String, label: String) {
        if (!Profiles.safe(pkg)) { toast(T("不支持这个包名", "This package name isn't supported")); return }
        profilesInit(pkg)
        val dlg = android.app.Dialog(this, android.R.style.Theme_DeviceDefault_NoActionBar)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(BG) }
        root.setOnApplyWindowInsetsListener { v, insets ->
            var t: Int; var b: Int
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                val i = insets.getInsets(android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout())
                t = i.top; b = i.bottom
            } else { t = insets.systemWindowInsetTop; b = insets.systemWindowInsetBottom }
            v.setPadding(dp(14), dp(10) + t, dp(14), dp(10) + b)
            insets
        }
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val icon = try { packageManager.getApplicationIcon(pkg) } catch (_: Throwable) { null }
        if (icon != null) head.addView(android.widget.ImageView(this).apply { setImageDrawable(icon) },
            LinearLayout.LayoutParams(dp(34), dp(34)).apply { rightMargin = dp(10) })
        val hc = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        hc.addView(TextView(this).apply { text = label; textSize = 18f; setTextColor(WHITE); setTypeface(typeface, Typeface.BOLD) })
        hc.addView(TextView(this).apply { text = T("每个配置 = 独立账号：自己的数据 + 自己的设备身份", "Each profile = its own account: own data + own device ID"); textSize = 11f; setTextColor(MUTED) })
        head.addView(hc, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        head.addView(TextView(this).apply { text = "✕"; textSize = 18f; setTextColor(MUTED); setPadding(dp(12), dp(4), dp(4), dp(4)); setOnClickListener { dlg.dismiss() } })
        root.addView(head)
        val sv = ScrollView(this)
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(12), 0, dp(12)) }
        sv.addView(list)
        root.addView(sv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        val busy = TextView(this).apply { textSize = 12f; setTextColor(ACCENT_LIGHT); gravity = Gravity.CENTER; visibility = View.GONE; setPadding(0, dp(6), 0, dp(6)) }
        root.addView(busy)

        lateinit var render: () -> Unit
        fun working(on: Boolean, msg: String = "") { busy.visibility = if (on) View.VISIBLE else View.GONE; busy.text = msg }

        fun launch(id: String, open: Boolean) {
            val ap = Profiles.get(this, pkg) ?: return
            working(true, T("切换中… 应用会被关闭", "Switching… the app is closed for a moment"))
            Thread {
                var err: String? = null
                if (id != ap.active) {
                    val out = RootProps.runSu(Profiles.switchScript(pkg, ap.active, id))
                    if (out == null) err = T("需要 root 权限", "Needs root")
                    else if (!out.contains("MIRAGE_OK")) err = Regex("MIRAGE_ERR (.*)").find(out)?.groupValues?.get(1) ?: out.takeLast(120)
                }
                runOnUiThread {
                    if (err == null) {
                        Profiles.put(this, pkg, ap.copy(active = id))
                        activateBlob(pkg, id)
                        if (targets.isNotEmpty() && pkg !in targets) targets.add(pkg)
                        publishSaved()
                        refreshModeHints()
                        if (editingApp == pkg) { loadSaved(); refreshHeader() }
                    }
                    working(false)
                    render()
                    if (err != null) { toast(T("切换失败：$err", "Switch failed: $err")); return@runOnUiThread }
                    // the app must be in Mirage's scope to get the identity
                    if (!AutoScope.isOn(this)) Thread { try { AutoScope.ensure(applicationContext, pkg) } catch (_: Throwable) {} }.start()
                    if (open) {
                        val li = packageManager.getLaunchIntentForPackage(pkg)
                        if (li != null) { li.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); ui.postDelayed({ try { startActivity(li) } catch (_: Throwable) {} }, 600) }
                    } else toast(T("已切换", "Switched"))
                }
            }.start()
        }

        render = {
            list.removeAllViews()
            val ap = Profiles.get(this, pkg)
            for (p in ap?.list ?: emptyList()) {
                val active = ap?.active == p.id
                val card = makeCard(null)
                val r1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
                r1.addView(TextView(this).apply { text = p.name; textSize = 15f; setTextColor(WHITE); setTypeface(typeface, Typeface.BOLD) },
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                if (active) r1.addView(TextView(this).apply {
                    text = T("使用中", "In use"); textSize = 11f; setTextColor(GREEN); setPadding(dp(8), dp(3), dp(8), dp(3))
                    background = rounded(Color.parseColor("#163A2A"), 10)
                })
                card.addView(r1)
                card.addView(TextView(this).apply {
                    text = profileSummary(Profiles.fieldsOf(this@MainActivity, pkg, p.id)); textSize = 12f; setTextColor(MUTED); setPadding(0, dp(3), 0, dp(8))
                    typeface = Typeface.MONOSPACE
                })
                val r2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                val lp = { LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(6) } }
                r2.addView(makeButton(T("启动", "Launch"), primary = true) { launch(p.id, true) }.apply { textSize = 12f; minHeight = dp(36); minimumHeight = dp(36) }, lp())
                if (active) r2.addView(smallButton(T("编辑", "Edit")) {
                    dlg.dismiss(); selectTab(TAB_DEVICE); switchTo(pkg)
                }, lp())
                else r2.addView(smallButton(T("切换", "Switch")) { launch(p.id, false) }, lp())
                r2.addView(smallButton(T("桌面", "Home")) {
                    toast(if (Profiles.pinShortcut(this, pkg, p.id, p.name)) T("已请求添加到桌面", "Adding to home screen") else T("桌面不支持快捷方式", "Launcher doesn't support shortcuts"))
                }, lp())
                r2.addView(smallButton(T("重命名", "Rename")) {
                    val et = makeInput(p.name).apply { setText(p.name) }
                    AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                        .setTitle(T("重命名", "Rename")).setView(et)
                        .setPositiveButton("OK") { _, _ ->
                            val n = et.text.toString().trim().take(40)
                            val cur = Profiles.get(this, pkg)
                            if (n.isNotEmpty() && cur != null) Profiles.put(this, pkg, cur.copy(list = cur.list.map { if (it.id == p.id) it.copy(name = n) else it }))
                            render(); renderAppsList()
                        }.setNegativeButton(T("取消", "Cancel"), null).show()
                }, lp())
                if (p.id != "p0") r2.addView(smallButton(T("删除", "Delete")) {
                    val wipe = CheckBox(this).apply { text = T("同时删除它的数据（登录、文件）", "Also delete its data (logins, files)"); isChecked = true; setTextColor(WHITE) }
                    AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                        .setTitle(T("删除「${p.name}」？", "Delete «${p.name}»?"))
                        .setMessage(if (active) T("它正在使用：先切回主账号，再删除。", "It's in use: switches to Main first, then deletes.") else null)
                        .setView(wipe)
                        .setPositiveButton(T("删除", "Delete")) { _, _ ->
                            working(true, T("删除中…", "Deleting…"))
                            Thread {
                                var out: String? = "MIRAGE_OK"
                                if (active) Profiles.switchNow(applicationContext, pkg, "p0")?.let { out = null }
                                if (out != null && wipe.isChecked) out = RootProps.runSu(Profiles.deleteScript(pkg, p.id))
                                runOnUiThread {
                                    working(false)
                                    if (out?.contains("MIRAGE_OK") == true) {
                                        val cur = Profiles.get(this, pkg)
                                        if (cur != null) Profiles.put(this, pkg, cur.copy(list = cur.list.filter { it.id != p.id }))
                                        Profiles.putFields(this, pkg, p.id, null)
                                    } else toast(T("需要 root 权限", "Needs root"))
                                    render()
                                }
                            }.start()
                        }.setNegativeButton(T("取消", "Cancel"), null).show()
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                card.addView(r2)
                list.addView(card)
            }
        }

        root.addView(makeButton(T("新建配置\n新账号 + 新身份", "New profile\nnew account + new ID"), primary = false) {
            val cur = Profiles.get(this, pkg) ?: return@makeButton
            val et = makeInput(label.lowercase() + "-" + (cur.list.size + 1)).apply { setText(label.lowercase().replace(' ', '-') + "-" + (cur.list.size + 1)); selectAll() }
            AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(T("新配置名称", "New profile name")).setView(et)
                .setPositiveButton("OK") { _, _ ->
                    val n = et.text.toString().trim().take(40).ifEmpty { label + "-" + (cur.list.size + 1) }
                    val next = Profiles.added(cur, n)
                    val id = next.list.last().id
                    Profiles.put(this, pkg, next)
                    Profiles.putFields(this, pkg, id, Profiles.rerolled(Profiles.fieldsOf(this, pkg, cur.active) ?: savedDefaultFields()))
                    render(); renderAppsList()
                    toast(T("已添加：启动后是全新的账号", "Added: it starts as a fresh install"))
                }.setNegativeButton(T("取消", "Cancel"), null).show()
        }.apply { minHeight = dp(56); minimumHeight = dp(56); contentDescription = T("新建配置", "New profile") })

        root.addView(smallButton(T("从 Mirage 移除", "Remove from Mirage")) { removeApp(pkg, label) { dlg.dismiss() } }.apply { setTextColor(ON_BAD); background = rounded(BAD_CONT, 24) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) })
        render()
        dlg.setContentView(root)
        dlg.window?.let { w ->
            w.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(BG))
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            try {
                w.statusBarColor = Color.TRANSPARENT; w.navigationBarColor = Color.TRANSPARENT
                if (android.os.Build.VERSION.SDK_INT >= 30) w.setDecorFitsSystemWindows(false)
                else {
                    @Suppress("DEPRECATION")
                    w.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                }
            } catch (_: Throwable) {}
        }
        dlg.setOnDismissListener { renderAppsList() }
        dlg.show()
        root.requestApplyInsets()
    }

    // ------------------------------------------------------------------ export / import

    /** Asks for a password (empty = none when [optional]). */
    private fun askPassword(title: String, optional: Boolean, done: (CharArray?) -> Unit) {
        val et = makeInput(if (optional) T("密码（留空 = 不加密）", "Password (empty = not locked)") else T("密码", "Password")).apply {
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle(title).setView(et)
            .setPositiveButton("OK") { _, _ -> val t = et.text.toString(); done(if (t.isEmpty()) null else t.toCharArray()) }
            .setNegativeButton(T("取消", "Cancel"), null).show()
    }

    private fun doExport() {
        saveAll(null)
        askPassword(T("导出到 Download/Mirage", "Export to Download/Mirage"), true) { pw ->
            toast(T("正在导出到 Download/Mirage…", "Exporting to Download/Mirage…"))
            val labels = labelCache ?: appLabelMap().also { labelCache = it }
            Thread {
                var out = try { Backup.export(applicationContext, labels) } catch (_: Throwable) { null }
                var locked = false
                if (out != null && pw != null) {
                    locked = try { Backup.lock(applicationContext, out, pw) } catch (_: Throwable) { false }
                    java.util.Arrays.fill(pw, ' ')
                    if (!locked) out = null
                }
                runOnUiThread {
                    val name = out?.substringAfterLast('/')?.let { if (locked) "$it.mirage" else it }
                    toast(if (name != null) T("已导出：Download/Mirage/$name", "Exported: Download/Mirage/$name")
                    else T("导出失败：需要 root", "Export failed: needs root"))
                }
            }.start()
        }
    }

    private fun doImport() {
        Thread {
            val list = try { Backup.list() } catch (_: Throwable) { emptyList() }
            runOnUiThread {
                if (list.isEmpty()) { toast(T("Download/Mirage 里没有导出", "No exports in Download/Mirage")); return@runOnUiThread }
                AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setTitle(T("从 Download/Mirage 导入", "Import from Download/Mirage"))
                    .setItems(list.map { if (it.endsWith(".mirage")) "🔒 $it" else it }.toTypedArray()) { _, i ->
                        val pick = list[i]
                        fun go(pw: CharArray?) {
                        toast(T("导入中…", "Importing…"))
                        Thread {
                            var folder = pick
                            var bad = false
                            if (pick.endsWith(".mirage")) {
                                folder = pick.removeSuffix(".mirage")
                                bad = !(try { Backup.unlock(applicationContext, pick, pw ?: CharArray(0)) } catch (_: Throwable) { false })
                                pw?.let { java.util.Arrays.fill(it, ' ') }
                            }
                            val r = if (bad) null else try { Backup.import(applicationContext, folder) } catch (_: Throwable) { null }
                            if (!bad && pick.endsWith(".mirage")) RootProps.runSu("rm -rf '${Backup.DIR}/$folder'\necho MIRAGE_OK\n")
                            runOnUiThread {
                                if (bad) { toast(T("密码错误或文件损坏", "Wrong password or damaged file")); return@runOnUiThread }
                                if (r == null) { toast(T("导入失败：需要 root", "Import failed: needs root")); return@runOnUiThread }
                                targets.clear(); targets.addAll(prefs.getStringSet(SpoofSchema.TARGETS_KEY, emptySet()) ?: emptySet())
                                editingApp = null; loadSaved(); refreshHeader(); refreshConfigBtn(); refreshModeHints()
                                publishSaved()
                                var msg = T("已导入 ${r.profiles} 个配置", "Imported ${r.profiles} profiles")
                                if (r.skipped.isNotEmpty()) msg += T("；未安装，跳过：", "; not installed, skipped: ") + r.skipped.joinToString()
                                if (r.older.isNotEmpty()) msg += T("；本机版本更旧，先更新：", "; older app version here, update first: ") + r.older.joinToString()
                                AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle(T("导入完成", "Import done")).setMessage(msg).setPositiveButton("OK", null).show()
                                renderAppsList()
                            }
                        }.start()
                        }
                        if (pick.endsWith(".mirage")) askPassword(T("解锁 $pick", "Unlock $pick"), false) { go(it) } else go(null)
                    }.setNegativeButton(T("取消", "Cancel"), null).show()
            }
        }.start()
    }

    // ------------------------------------------------------------------ Settings: live monitor

    private lateinit var monBox: LinearLayout
    private lateinit var monChips: LinearLayout
    private lateinit var monPauseBtn: Button
    private var monSince = 0L
    private var monPaused = false
    private var monFilter: String? = null
    /** newest first: [time, pkg, where, key, value, count] */
    private val monEvents = java.util.ArrayDeque<org.json.JSONArray>()
    private val monCounts = LinkedHashMap<String, Int>()

    private fun buildMonitorCard(p: LinearLayout) {
        val card = makeCard(null)
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(TextView(this).apply {
            text = T("实时监控", "Live monitor"); textSize = 15f; setTextColor(WHITE); setTypeface(typeface, Typeface.BOLD)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        monPauseBtn = smallButton(T("暂停", "Pause")) {
            monPaused = !monPaused
            monPauseBtn.text = if (monPaused) T("继续", "Resume") else T("暂停", "Pause")
        }
        head.addView(monPauseBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(6) })
        head.addView(smallButton(T("清空", "Clear")) { monEvents.clear(); monCounts.clear(); renderMonitor() })
        card.addView(head)
        card.addView(TextView(this).apply {
            text = T("应用读取了什么，Mirage 给了什么", "What each app read, and what Mirage gave it"); textSize = 11f; setTextColor(MUTED); setPadding(0, dp(2), 0, dp(6))
        })
        val hs = android.widget.HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        monChips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        hs.addView(monChips)
        card.addView(hs)
        monBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(6), 0, 0) }
        card.addView(monBox)
        p.addView(card)
        renderMonitor()
    }

    private fun pollMonitor() {
        if (monPaused || !::monBox.isInitialized) return
        val since = monSince
        Thread {
            val r = Status.readEvents(contentResolver, since)
            runOnUiThread {
                if (r == null) return@runOnUiThread
                val ev = r.optJSONArray("ev") ?: org.json.JSONArray()
                for (i in 0 until ev.length()) {
                    val e = ev.optJSONArray(i) ?: continue
                    // [seq, time, pkg, where, key, value, count]
                    val row = org.json.JSONArray().put(e.optLong(1)).put(e.optString(2)).put(e.optString(3)).put(e.optString(4)).put(e.optString(5)).put(e.optInt(6))
                    monEvents.addFirst(row)
                    monCounts[e.optString(2)] = (monCounts[e.optString(2)] ?: 0) + e.optInt(6)
                    while (monEvents.size > 600) monEvents.removeLast()
                }
                monSince = r.optLong("seq", monSince)
                if (ev.length() > 0 || since == 0L) renderMonitor()
            }
        }.start()
    }

    private fun fieldLabel(key: String): String = SpoofSchema.fields.firstOrNull { it.key == key }?.label ?: key

    private fun renderMonitor() {
        if (!::monBox.isInitialized) return
        val labels = labelCache ?: appLabelMap().also { labelCache = it }
        fun pkgOf(p: String) = p.substringBefore('#')
        // app chips with read counts
        val perApp = LinkedHashMap<String, Int>()
        for ((p, n) in monCounts) perApp[pkgOf(p)] = (perApp[pkgOf(p)] ?: 0) + n
        monChips.removeAllViews()
        fun chip(text: String, key: String?) {
            val on = monFilter == key
            monChips.addView(TextView(this).apply {
                this.text = text; textSize = 12f; setPadding(dp(12), dp(6), dp(12), dp(6))
                setTextColor(if (on) Color.WHITE else MUTED)
                background = if (on) rounded(ACCENT, 14) else rounded(CARD, 14, BORDER)
                setOnClickListener { monFilter = key; renderMonitor() }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(6) })
        }
        chip(T("全部", "All") + " " + perApp.values.sum(), null)
        for ((p, n) in perApp.entries.sortedByDescending { it.value }.take(12)) chip((labels[p] ?: p.substringAfterLast('.')) + " " + n, p)
        monBox.removeAllViews()
        // app -> profile -> field: [count, last time, last value, where]
        data class Agg(var n: Int, var t: Long, var v: String, var w: String)
        val tree = LinkedHashMap<String, LinkedHashMap<String, LinkedHashMap<String, Agg>>>()
        for (e in monEvents) { // newest first
            val p = e.optString(1); val pkg = pkgOf(p)
            if (monFilter != null && pkg != monFilter) continue
            val prof = p.substringAfter('#', "")
            val f = tree.getOrPut(pkg) { LinkedHashMap() }.getOrPut(prof) { LinkedHashMap() }
            val a = f.getOrPut(e.optString(3)) { Agg(0, e.optLong(0), e.optString(4), e.optString(2)) }
            a.n += e.optInt(5)
        }
        if (tree.isEmpty()) {
            monBox.addView(TextView(this).apply {
                text = if (lastStatus == null) T("系统框架钩子未运行，监控需要它", "The monitor needs the System framework hooks running")
                else T("打开一个作用域内的应用，它读取的内容会实时出现在这里", "Open an app in scope; what it reads shows up here live")
                textSize = 12f; setTextColor(MUTED); setPadding(0, dp(8), 0, dp(8))
            })
            return
        }
        val fmt = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US)
        val beats = lastStatus?.optJSONObject("beats")
        for ((pkg, profs) in tree.entries.take(10)) {
            val beat = beats?.optJSONObject(pkg)
            val failed = beat?.optJSONObject("g")?.let { g -> Status.GROUPS.filter { g.optString(it) == "fail" || g.optString(it) == "part" } } ?: emptyList()
            val leaked = profs.values.any { m -> m.keys.any { it.startsWith("!") } }
            val total = profs.values.sumOf { m -> m.values.sumOf { it.n } }
            val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(10), 0, dp(4)) }
            val okApp = failed.isEmpty() && !leaked
            head.addView(iconView(if (okApp) "ic_m_check_circle" else "ic_m_cancel", if (okApp) "✓" else "✗", 18, if (okApp) GREEN else RED)
                .apply { (layoutParams as LinearLayout.LayoutParams).rightMargin = dp(8) })
            head.addView(TextView(this).apply { text = labels[pkg] ?: pkg; textSize = 14f; setTextColor(WHITE); setTypeface(typeface, Typeface.BOLD) },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            head.addView(TextView(this).apply { text = T("$total 次", "$total reads"); textSize = 11f; setTextColor(MUTED) })
            monBox.addView(head)
            for (g in failed) monBox.addView(TextView(this).apply {
                text = "✗ " + groupName(g) + T(" 钩子失败（点状态板里的应用看原因）", " hook failed (tap the app on the board for why)")
                textSize = 11f; setTextColor(RED); setPadding(dp(26), dp(2), 0, dp(2))
            })
            val ap = Profiles.get(this, pkg)
            for ((prof, fields) in profs) {
                val pname = if (prof.isEmpty()) T("默认身份", "Default identity") else (ap?.list?.firstOrNull { it.id == prof }?.name ?: prof)
                monBox.addView(TextView(this).apply {
                    text = T("配置 · ", "Profile · ") + pname; textSize = 11f; setTextColor(ACCENT_LIGHT); setPadding(dp(26), dp(4), 0, dp(2))
                })
                for ((key, a) in fields.entries.take(20)) {
                    val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(26), dp(3), 0, dp(3)) }
                    val leak = key.startsWith("!")
                    row.addView(TextView(this).apply { text = if (leak) "✗" else "✓"; textSize = 12f; setTextColor(if (leak) RED else GREEN); setPadding(0, 0, dp(8), 0) })
                    val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                    col.addView(TextView(this).apply {
                        text = fieldLabel(key.removePrefix("!")) + (if (leak) T(" · 真实值泄露", " · real value leaked") else "") + (if (a.n > 1) "  ×${a.n}" else ""); textSize = 12f; setTextColor(if (leak) RED else WHITE); maxLines = 1
                        ellipsize = android.text.TextUtils.TruncateAt.END
                    })
                    col.addView(TextView(this).apply {
                        text = a.w + " → " + a.v; textSize = 10f; setTextColor(MUTED); typeface = Typeface.MONOSPACE; maxLines = 1
                        ellipsize = android.text.TextUtils.TruncateAt.END
                    })
                    row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                    row.addView(TextView(this).apply { text = fmt.format(java.util.Date(a.t)); textSize = 10f; setTextColor(MUTED) })
                    monBox.addView(row)
                }
            }
        }
    }

    // ------------------------------------------------------------------ Settings: live status board

    private var boardRunning = false
    private var rootState: Boolean? = null
    private var propsState: Boolean? = null
    private var lastStatus: org.json.JSONObject? = null
    private var labelCache: Map<String, String>? = null
    private var boardKey = ""
    private var boardDrawn = 0L

    private fun buildSettingsPage(p: LinearLayout) {
        val card = makeCard(null)
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(TextView(this).apply {
            text = T("实时状态", "Live status"); textSize = 15f; setTextColor(WHITE); setTypeface(typeface, Typeface.BOLD)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        head.addView(smallButton(T("重新检查", "Recheck")) { rootState = null; propsState = null; checkRoot(); pollBoard() })
        card.addView(head)
        boardBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(6), 0, 0) }
        card.addView(boardBox)
        p.addView(card)

        buildMonitorCard(p)

        val about = makeCard(null)
        about.addView(TextView(this).apply {
            text = T("关于", "About"); textSize = 14f; setTextColor(WHITE); setTypeface(typeface, Typeface.BOLD)
        })
        val ver = try { packageManager.getPackageInfo(packageName, 0).versionName } catch (_: Throwable) { "" }
        about.addView(TextView(this).apply {
            text = "Mirage $ver · app.mirage.zh"; textSize = 12f; setTextColor(MUTED); setPadding(0, dp(4), 0, dp(8))
        })
        val aRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        aRow.addView(smallButton(T("语言", "Language")) { showLanguageDialog() }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(6) })
        aRow.addView(smallButton(T("使用说明", "How it works")) { showHelp() }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        about.addView(aRow)
        val bRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(6), 0, 0) }
        bRow.addView(smallButton(T("导出", "Export")) { doExport() }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(6) })
        bRow.addView(smallButton(T("导入", "Import")) { doImport() }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        about.addView(bRow)
        p.addView(about)
    }

    private val boardTick = object : Runnable {
        override fun run() {
            if (!boardRunning) return
            pollBoard()
            pollMonitor()
            ui.postDelayed(this, 2000)
        }
    }

    private fun startBoard() {
        if (boardRunning) return
        boardRunning = true
        if (rootState == null) checkRoot()
        ui.post(boardTick)
    }

    private fun stopBoard() {
        boardRunning = false
        ui.removeCallbacks(boardTick)
    }

    override fun onResume() {
        super.onResume()
        if (currentTab == TAB_SETTINGS) startBoard()
        if (rootState == null) checkRoot()
        pollChip()
        renderAppsList()
    }

    override fun onPause() {
        super.onPause()
        stopBoard()
        if (currentTab == TAB_DEVICE) saveAll(null)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (currentTab != TAB_APPS) goHome() else super.onBackPressed()
    }

    private lateinit var backBtn: TextView
    private lateinit var titleView: TextView
    private lateinit var logoView: android.widget.ImageView
    private lateinit var headLive: android.widget.Switch
    private lateinit var langBtn: Button
    private lateinit var gearBtn: Button
    private lateinit var liveBar: LinearLayout
    private lateinit var settingsTop: View
    /** The profile open on the profile page when it isn't the live one (null = the live one). */
    private var viewingPhone: String? = null
    private val liveTargets = LinkedHashSet<String>()

    /** Opens a profile's own page. The live one edits the phone; another one edits only its saved record. */
    private fun openPhone(n: String) {
        if (currentTab == TAB_DEVICE) leaveProfile()
        val live = phoneRoot().optString("active", T("默认", "Default"))
        editingApp = null
        if (n == live) { viewingPhone = null; loadSaved() }
        else {
            viewingPhone = n
            liveTargets.clear(); liveTargets.addAll(targets)
            val f = phoneRoot().optJSONObject("list")?.optJSONObject(n) ?: JSONObject()
            targets.clear(); f.optJSONArray("_targets")?.let { a -> for (i in 0 until a.length()) targets.add(a.getString(i)) }
            for ((k, row) in rows) { val v = f.optString(k, ""); row.edit.setText(v); row.check.isChecked = v.isNotEmpty() }
        }
        refreshHeader(); refreshConfigBtn(); refreshTargetBtn(); renderAppsList()
        selectTab(TAB_DEVICE)
    }

    /** Saves what's open on the profile page and puts the live identity back in the editor. */
    private fun leaveProfile() {
        saveAll(null)
        if (editingApp != null) { editingApp = null; if (viewingPhone == null) loadSaved() }
        if (viewingPhone != null) {
            targets.clear(); targets.addAll(liveTargets); viewingPhone = null
            loadSaved()
        }
        refreshHeader(); refreshConfigBtn(); refreshTargetBtn(); renderAppsList()
    }

    private fun goHome() {
        if (currentTab == TAB_DEVICE) leaveProfile()
        selectTab(TAB_APPS); refreshPhones()
    }

    private fun goSettings() { selectTab(TAB_SETTINGS) }

    /** Root and the props module, checked once per visit (su remembers the grant). */
    private fun checkRoot() {
        Thread {
            val out = RootProps.runSu("id -u\n[ -d ${RootProps.MOD_DIR} ] && [ ! -f ${RootProps.MOD_DIR}/disable ] && echo MIRAGE_PROPS\necho MIRAGE_OK\n")
            rootState = out != null && out.contains("MIRAGE_OK")
            propsState = out?.contains("MIRAGE_PROPS") == true
            runOnUiThread { renderBoard(); renderChip() }
        }.start()
    }

    private fun pollBoard() {
        Thread {
            val s = Status.read(contentResolver)
            runOnUiThread {
                // redraw only when something changed (or every 10 s for the "ago" times): no flicker, no load
                val key = (s?.optJSONObject("beats")?.toString() ?: "-") + rootState + propsState + (RemotePrefs.service != null)
                val now = System.currentTimeMillis()
                lastStatus = s
                if (key != boardKey || now - boardDrawn > 10000) { boardKey = key; boardDrawn = now; renderBoard() }
                renderChip()
            }
        }.start()
    }

    private fun pollChip() {
        Thread {
            val s = Status.read(contentResolver)
            runOnUiThread { lastStatus = s; renderChip() }
        }.start()
    }

    private var heroKey = ""

    private fun renderChip() {
        if (!::statusChip.isInitialized) return
        val lsp = RemotePrefs.service != null
        val server = lastStatus != null
        val (txt, c) = when {
            !lsp -> T("● 未连接 LSPosed", "● LSPosed off") to RED
            !prefs.getBoolean(MASTER_KEY, true) -> T("● 已关闭", "● Off") to MUTED
            !server -> T("● 待重启", "● Reboot needed") to Color.parseColor("#FFB020")
            else -> T("● 运行中", "● Active") to GREEN
        }
        statusChip.text = txt
        statusChip.setTextColor(c)
        // the home hero card shows the same state
        val key = "$txt|$rootState|${prefs.getBoolean(SpoofSchema.SYSTEM_KEY, false)}"
        if (currentTab == TAB_APPS && key != heroKey) { heroKey = key; refreshPhones() }
    }

    /** 0 = off / waiting (grey), 1 = ok (green), 2 = failed (red) */
    private fun boardRow(state: Int, title: String, detail: String, onTap: (() -> Unit)? = null) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(7), 0, dp(7))
            if (onTap != null) setOnClickListener { onTap() }
        }
        val (name, glyph, tint) = when (state) {
            1 -> Triple("ic_m_check_circle", "✓", GREEN)
            2 -> Triple("ic_m_cancel", "✗", RED)
            else -> Triple("ic_m_do_not_disturb_on", "–", MUTED)
        }
        row.addView(iconView(name, glyph, 20, tint).apply {
            (layoutParams as LinearLayout.LayoutParams).rightMargin = dp(10)
        })
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(TextView(this).apply { text = title; textSize = 13f; setTextColor(WHITE) })
        if (detail.isNotEmpty()) col.addView(TextView(this).apply { text = detail; textSize = 11f; setTextColor(MUTED) })
        row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (onTap != null) row.addView(TextView(this).apply { text = "›"; textSize = 18f; setTextColor(MUTED) })
        boardBox.addView(row)
    }

    private fun boardSection(title: String) {
        boardBox.addView(TextView(this).apply {
            text = title; textSize = 11f; setTextColor(ACCENT_LIGHT); setTypeface(typeface, Typeface.BOLD)
            setPadding(0, dp(12), 0, dp(2)); letterSpacing = 0.06f
        })
    }

    private fun ago(ms: Long): String {
        val s = ((System.currentTimeMillis() - ms) / 1000).coerceAtLeast(0)
        return when {
            s < 60 -> T("${s} 秒前", "${s}s ago")
            s < 3600 -> T("${s / 60} 分钟前", "${s / 60} min ago")
            else -> T("${s / 3600} 小时前", "${s / 3600} h ago")
        }
    }

    private fun groupName(g: String): String = when (g) {
        "build" -> T("机型", "Model")
        "hw" -> T("硬件/网页", "Hardware/web")
        "ids" -> T("标识", "IDs")
        "sim" -> "SIM"
        "towers" -> T("基站", "Towers")
        "net" -> T("网络", "Network")
        "location" -> T("位置", "Location")
        else -> g
    }

    /** One beat as ok / failed plus a one-line digest. */
    private fun beatState(b: org.json.JSONObject): Pair<Int, String> {
        val g = b.optJSONObject("g") ?: org.json.JSONObject()
        var ok = 0; var bad = 0
        val parts = ArrayList<String>()
        for (k in Status.GROUPS) {
            val v = g.optString(k, "")
            if (v.isEmpty()) continue
            when (v) { "ok" -> ok++; "off" -> {}; else -> bad++ }
            parts.add(groupName(k) + if (v == "ok") " ✓" else if (v == "off") "" else " ✗")
        }
        val state = if (bad > 0) 2 else if (ok > 0) 1 else 0
        return state to (parts.joinToString(" · ") + "  ·  " + ago(b.optLong("rx", b.optLong("t"))))
    }

    private fun showBeat(title: String, b: org.json.JSONObject) {
        val g = b.optJSONObject("g") ?: org.json.JSONObject()
        val sb = StringBuilder()
        sb.append(T("配置：", "Profile: ")).append(b.optString("prof")).append("\n")
        sb.append(T("字段：", "Fields: ")).append(b.optInt("n")).append("\n\n")
        for (k in Status.GROUPS) {
            val v = g.optString(k, "")
            if (v.isEmpty()) continue
            sb.append(when (v) { "ok" -> "✓ "; "off" -> "– "; else -> "✗ " }).append(groupName(k)).append("\n")
        }
        val e = b.optJSONArray("e")
        if (e != null && e.length() > 0) {
            sb.append("\n").append(T("失败的钩子：", "Failed hooks:")).append("\n")
            for (i in 0 until e.length()) sb.append("• ").append(e.optString(i)).append("\n")
        }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(title).setMessage(sb.toString().trim()).setPositiveButton("OK", null).show()
    }

    private fun renderBoard() {
        if (!::boardBox.isInitialized) return
        boardBox.removeAllViews()
        val svc = RemotePrefs.service
        val st = lastStatus
        val beats = st?.optJSONObject("beats") ?: org.json.JSONObject()
        fun beat(p: String): org.json.JSONObject? = beats.optJSONObject(p)
        val sysWide = prefs.getBoolean(SpoofSchema.SYSTEM_KEY, false)

        // ---- System ----
        boardSection(T("系统", "SYSTEM"))
        boardRow(when (rootState) { true -> 1; false -> 2; else -> 0 }, "Root",
            when (rootState) { true -> T("已授权", "Granted"); false -> T("未授权：在 APatch 里给 Mirage 授权", "Not granted: allow Mirage in APatch"); else -> T("检查中…", "Checking…") })
        boardRow(if (svc != null) 1 else 2, "LSPosed",
            if (svc != null) (try { "${svc.frameworkName} ${svc.frameworkVersion} · API ${svc.apiVersion}" } catch (_: Throwable) { T("已连接", "Connected") })
            else T("未连接：在 LSPosed 启用 Mirage 后重开", "Not connected: enable Mirage in LSPosed, reopen"))
        val scopeN = try { svc?.scope?.size } catch (_: Throwable) { null }
        boardRow(if ((scopeN ?: 0) > 0) 1 else if (svc == null) 0 else 2, T("作用域", "Scope"),
            if (scopeN != null) T("$scopeN 个应用/进程", "$scopeN apps / processes") + (if (AutoScope.isOn(this)) T(" · 全部应用", " · all apps") else "") else "–")
        val sb = beat("android")
        if (sb != null) { val (s, d) = beatState(sb); boardRow(s, T("系统框架钩子", "System framework hooks"), d) { showBeat(T("系统框架", "System framework"), sb) } }
        else boardRow(2, T("系统框架钩子", "System framework hooks"), T("未运行：作用域勾选 系统框架 并重启", "Not running: scope System Framework and reboot"))
        for ((p, name) in listOf("com.android.phone" to T("电话进程", "Phone process"), "com.android.systemui" to T("系统界面", "System UI"), "com.android.settings" to T("设置", "Settings"))) {
            val b = beat(p)
            if (b != null) { val (s, d) = beatState(b); boardRow(s, name, d) { showBeat(name, b) } }
            else boardRow(0, name, T("尚未上报（勾选作用域后启动或重启）", "No report yet (scope it, then open or reboot)"))
        }
        boardRow(if (sysWide) 1 else 0, T("全局模式", "System-wide"), if (sysWide) T("开", "On") else T("关 · 只作用于勾选的应用", "Off · ticked apps only"))
        if (sysWide) {
            val needProps = prefs.getBoolean(SpoofSchema.SYSTEM_KEY, false) && RootProps.propsFor(savedDefaultFields()).isNotEmpty()
            if (!needProps && propsState != true) boardRow(0, T("机型属性模块", "Model props module"), T("不需要：全局配置没有机型", "Not needed: no model in the system-wide profile"))
            else boardRow(when (propsState) { true -> 1; false -> 2; else -> 0 }, T("机型属性模块", "Model props module"),
                when (propsState) { true -> "mirage_props " + T("已加载", "loaded"); false -> T("未安装：保存一次", "Not installed: tap Save once"); else -> "…" })
            val want = prefs.getString(SpoofSchema.valKey("model"), "").orEmpty()
            val on = prefs.getBoolean(SpoofSchema.onKey("model"), false) && want.isNotEmpty()
            if (on) boardRow(if (android.os.Build.MODEL == want) 1 else 2, T("机型生效", "Model live"),
                "Build.MODEL = ${android.os.Build.MODEL}" + if (android.os.Build.MODEL == want) "" else T("（应为 $want，软重启或重启）", " (want $want: soft restart or reboot)"))
        }

        // ---- Apps ----
        val labels = labelCache ?: appLabelMap().also { labelCache = it }
        val sysPk = setOf("android", "com.android.phone", "com.android.systemui", "com.android.settings")
        val apps = ArrayList<Pair<String, org.json.JSONObject>>()
        val keysIt = beats.keys()
        while (keysIt.hasNext()) { val k = keysIt.next(); if (k !in sysPk) beats.optJSONObject(k)?.let { b -> apps.add(k to b) } }
        apps.sortByDescending { it.second.optLong("rx") }
        boardSection(T("应用（${apps.size}）", "APPS (${apps.size})"))
        if (apps.isEmpty()) boardRow(0, T("还没有应用上报", "No app has reported yet"), T("打开一个作用域内的应用，它启动时会出现在这里", "Open an app in scope; it shows up here when it starts"))
        for ((p, b) in apps.take(40)) {
            val (s, d) = beatState(b)
            val prof = when (b.optString("prof")) { "own" -> T("单独配置", "own profile"); "system-wide" -> T("全局", "system-wide"); else -> T("默认", "default") }
            boardRow(s, labels[p] ?: p, "$prof · $d") { showBeat(labels[p] ?: p, b) }
        }

        // ---- Profiles ----
        boardSection(T("配置", "PROFILES"))
        val defOn = SpoofSchema.fields.count { prefs.getBoolean(SpoofSchema.onKey(it.key), false) && !prefs.getString(SpoofSchema.valKey(it.key), "").isNullOrEmpty() }
        boardRow(if (defOn > 0) 1 else 0, T("默认配置", "Default profile"), T("$defOn 项开启", "$defOn fields on") + if (editingApp == null) T(" · 正在编辑", " · editing") else "")
        for ((p, blob) in appBlobs()) {
            val n = try { org.json.JSONObject(blob).optJSONObject("fields")?.length() ?: 0 } catch (_: Throwable) { 0 }
            val b = beat(p)
            val live = b != null && b.optString("prof") == "own"
            boardRow(if (live) 1 else 0, labels[p] ?: p,
                T("$n 项", "$n fields") + " · " + (if (live) T("已生效 ", "live ") + ago(b!!.optLong("rx")) else T("等待应用启动", "waiting for the app to start")))
        }
    }

    /**
     * System-wide, applied live through root (see [RootProps]):
     *  - SIM / carrier / tower changes: System UI restarts (~2 s) so the status bar re-reads both SIMs.
     *  - Model / build changes: props are set in memory now and kept for real reboots; a 10-second
     *    soft restart (zygote only) then lets every app read the new model. Cancellable.
     * su only runs when what would change actually changed.
     */
    private fun syncRootProps(systemWide: Boolean, fields: Map<String, String>) {
        val props = if (systemWide) RootProps.propsFor(fields) else LinkedHashMap()
        val sig = props.entries.joinToString("\n") { "${it.key}=${it.value}" }.hashCode().toString()
        val last = prefs.getString("root_props_sig", null)
        val carrierKeys = SpoofSchema.fields.filter { it.group in setOf(SpoofSchema.G_SIM, SpoofSchema.G_SIM2, SpoofSchema.G_CELL, SpoofSchema.G_CELL2) }.map { it.key }
        val carrierSig = (if (systemWide) carrierKeys.joinToString("|") { fields[it].orEmpty() } else "off").hashCode().toString()
        val lastCarrier = prefs.getString("carrier_sig", null)
        val propsChanged = last != sig && !(last == null && props.isEmpty())
        val carrierChanged = lastCarrier != null && lastCarrier != carrierSig
        prefs.edit().putString("carrier_sig", carrierSig).apply()
        if (!propsChanged) {
            if (last == null) prefs.edit().putString("root_props_sig", sig).apply()
            if (carrierChanged) Thread { RootProps.restartSystemUi() }.start()
            return
        }
        val version = try { packageManager.getPackageInfo(packageName, 0).versionName ?: "" } catch (_: Throwable) { "" }
        Thread {
            val r = RootProps.sync(if (systemWide) fields else null, version)
            runOnUiThread {
                if (!r.rooted) {
                    Toast.makeText(this, T("未获得 Root：机型只在作用域应用里改变", "No root access: the model changes only in scoped apps"), Toast.LENGTH_LONG).show()
                    return@runOnUiThread
                }
                if (!r.ok) {
                    Toast.makeText(this, T("Root 写入失败，请重试", "Root write failed; tap Save again"), Toast.LENGTH_LONG).show()
                    return@runOnUiThread
                }
                prefs.edit().putString("root_props_sig", sig).apply()
                confirmSoftRestart()
            }
        }.start()
    }

    /** 3-second countdown, then a soft restart (zygote only). Cancel keeps the change for the next restart. */
    private fun confirmSoftRestart() {
        val tv = TextView(this).apply {
            textSize = 14f; setTextColor(WHITE); setPadding(dp(22), dp(12), dp(22), dp(4))
        }
        var left = 3
        val dlg = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(T("应用新机型", "Applying new model"))
            .setView(tv)
            .setNegativeButton(T("稍后", "Later"), null)
            .setPositiveButton(T("立即", "Now"), null)
            .create()
        val h = android.os.Handler(mainLooper)
        var done = false
        fun go() {
            if (done) return
            done = true
            try { dlg.dismiss() } catch (_: Throwable) {}
            Thread { RootProps.softRestart() }.start()
        }
        val tick = object : Runnable {
            override fun run() {
                if (done || !dlg.isShowing) return
                tv.text = T("$left 秒后软重启（约 10 秒，信号会短暂重连）", "Soft restart in $left s (about 10 s, signal reconnects briefly)")
                if (left <= 0) go() else { left--; h.postDelayed(this, 1000) }
            }
        }
        dlg.setOnShowListener {
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { go() }
            dlg.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener {
                done = true; dlg.dismiss()
                toast(T("新机型将在下次重启时生效", "The new model applies at the next restart"))
            }
            h.post(tick)
        }
        dlg.show()
    }

    private fun isInstalled(pkg: String): Boolean = try {
        packageManager.getApplicationInfo(pkg, 0); true
    } catch (_: Throwable) { false }

    private fun refreshModeHints() {
        if (!::systemHint.isInitialized) return
        val on = systemSwitch.isChecked
        systemHint.text = if (on) T("所有应用，无需勾选", "Every app, no ticks needed") else T("仅勾选的应用", "Only the apps you tick")
        if (::autoScopeHint.isInitialized) {
            val ex = AutoScope.excludes(this).count { isInstalled(it) }
            autoScopeHint.text = if (AutoScope.isOn(this)) T("已开 · $ex 个保持真实", "On · $ex left real") else T("关 · 只用 LSPosed 里勾选的", "Off · LSPosed ticks only")
        }
        scopeHint.text = when {
            on && targets.isEmpty() -> T("全局已覆盖所有应用", "All apps (system-wide)")
            on -> T("全部应用 · ${targets.size} 个可单独配置", "All apps · ${targets.size} can have own profile")
            targets.isEmpty() -> T("LSPosed 作用域内全部", "Whole LSPosed scope")
            else -> T("已选 ${targets.size} 个", "${targets.size} picked")
        }
    }

    private fun showLanguageDialog() {
        val modes = listOf("auto", "en", "zh")
        val labels = arrayOf(T("跟随系统", "Auto"), "English", "中文")
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(T("语言", "Language"))
            .setSingleChoiceItems(labels, modes.indexOf(L10n.mode(this)).coerceAtLeast(0)) { d, w ->
                d.dismiss()
                if (modes[w] != L10n.mode(this)) {
                    saveAll(null)
                    L10n.setMode(this, modes[w])
                    recreate()
                }
            }
            .show()
    }

    private fun showHelp() {
        val msg = T(
            "1. LSPosed 启用 Mirage。\n2. 全局模式：作用域勾选 系统框架、电话服务、设置、系统界面，授予 Mirage Root，首次重启一次。之后开关和保存即时生效；更换机型会自动软重启约 10 秒。\n3. 单应用模式：关闭全局开关，在 LSPosed 勾选目标应用。\n4. 选机型 / 国家，点保存。\n5. 单独配置：点「配置」给某个应用单独的值。\n\n运营商网络与基带始终看到真实值。关闭全局并保存即恢复。",
            "1. Enable Mirage in LSPosed.\n2. System-wide: scope System Framework, Phone, Settings and System UI, grant Mirage root, reboot once. After that the switch and every Save apply live; a model change does a 10-second soft restart.\n3. Per app: switch off system-wide and tick apps in LSPosed.\n4. Pick a model and country, then Save.\n5. Own profile: tap Profile to give one app its own values.\n\nYour carrier and the modem always see the real values. Switch off and Save to go back."
        )
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(T("使用说明", "How it works"))
            .setMessage(msg)
            .setPositiveButton("OK", null)
            .show()
    }

    /** Per-field generator for the dice icon; null = no dice for this field. */
    private fun generatorFor(key: String): (() -> String?)? {
        fun cur(k: String) = rows[k]?.edit?.text?.toString()?.trim().orEmpty()
        return when (key) {
            "android_id" -> { { Rand.androidId() } }
            "imei", "imei2" -> { { Gen.imeiFor(cur("brand")) } }
            "meid" -> { { Rand.meid() } }
            "eid" -> { { Rand.eid() } }
            "serial" -> { { Gen.serialFor(cur("brand")) } }
            "wifi_mac", "wifi_bssid", "bt_mac" -> { { Rand.mac() } }
            "wifi_ssid" -> { { Rand.ssid() } }
            "subscriber_id" -> { { cur("sim_operator").takeIf { it.length >= 5 }?.let { Rand.imsi(it) } } }
            "subscriber_id2" -> { { cur("sim2_operator").takeIf { it.length >= 5 }?.let { Rand.imsi(it) } } }
            "cell_tac", "cell_ci", "cell_pci", "cell_earfcn" -> { { fillCells(1, false); null } }
            "cell2_tac", "cell2_ci", "cell2_pci", "cell2_earfcn" -> { { fillCells(2, false); null } }
            else -> null
        }
    }

    private fun iconButton(name: String, glyph: String, desc: String, onClick: () -> Unit): View {
        val v = iconView(name, glyph, 18, MUTED)
        return FrameLayout(this).apply {
            contentDescription = desc
            setPadding(dp(6), dp(6), dp(6), dp(6))
            addView(v, FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER))
            setOnClickListener { onClick() }
        }
    }

    /** One dense field row: switch, label over a monospace value, then dice / copy / pick icons. */
    private fun addFieldRow(parent: LinearLayout, def: FieldDef) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, dp(4))
        }
        val cb = CheckBox(this).apply {
            buttonTintList = ColorStateList.valueOf(ACCENT)
            scaleX = 0.85f; scaleY = 0.85f
            setPadding(0, 0, 0, 0)
        }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(TextView(this).apply {
            text = def.label; textSize = 11f; setTextColor(MUTED); maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(dp(2), 0, 0, dp(2))
        })
        val et = makeInput(def.hint).apply {
            textSize = 13f
            typeface = Typeface.MONOSPACE
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }
        col.addView(et, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        row.addView(cb, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val gen = generatorFor(def.key)
        if (gen != null) row.addView(iconButton("ic_m_casino", "⚄", T("随机生成", "Generate")) {
            val v = gen()
            if (v != null) { et.setText(v); cb.isChecked = true }
            refreshHeader()
        })
        row.addView(iconButton("ic_m_content_copy", "⧉", T("复制", "Copy")) {
            val v = et.text.toString()
            if (v.isNotEmpty()) {
                (getSystemService(CLIPBOARD_SERVICE) as? android.content.ClipboardManager)
                    ?.setPrimaryClip(android.content.ClipData.newPlainText(def.key, v))
                toast(T("已复制", "Copied"))
            }
        })
        if (def.key == "locale" || def.key == "gps_lat") {
            val b = if (def.key == "locale") smallButton(T("选择", "Pick")) { showLocaleDialog() }
            else smallButton(T("地图", "Map")) { showGpsDialog() }
            row.addView(b, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(4) })
            if (def.key == "locale") {
                et.setOnFocusChangeListener { _, hasFocus ->
                    if (!hasFocus) syncTimeZoneFromLocale(et.text.toString().trim())
                }
            }
        }
        parent.addView(row)
        rows[def.key] = Row(cb, et)
    }

    // ------------------------------------------------------------------ 数据读写

    private fun loadSaved() {
        val pkg = editingApp
        if (pkg == null) {
            for (def in SpoofSchema.fields) {
                val row = rows[def.key] ?: continue
                row.check.isChecked = prefs.getBoolean(SpoofSchema.onKey(def.key), false)
                row.edit.setText(prefs.getString(SpoofSchema.valKey(def.key), "") ?: "")
            }
        } else {
            for (row in rows.values) {
                row.check.isChecked = false
                row.edit.setText("")
            }
            val blob = appBlobs()[pkg]
            if (!blob.isNullOrBlank()) {
                try {
                    val fields = JSONObject(blob).optJSONObject("fields")
                    if (fields != null) {
                        val it = fields.keys()
                        while (it.hasNext()) {
                            val k = it.next()
                            val v = fields.optString(k, "")
                            val row = rows[k] ?: continue
                            row.edit.setText(v)
                            if (v.isNotEmpty()) row.check.isChecked = true
                        }
                    }
                } catch (_: Throwable) {
                }
            }
        }
        lastAutoTz = rows["timezone"]?.edit?.text?.toString()?.trim()?.ifEmpty { null }
    }

    private fun setField(key: String, value: String, enable: Boolean = true) {
        val row = rows[key] ?: return
        row.edit.setText(value)
        if (enable) row.check.isChecked = true
    }

    private fun saveAll(tip: String? = null): Boolean {
        // GPS 坐标校验：填写了就必须是合法经纬度
        val latText = rows["gps_lat"]?.edit?.text?.toString()?.trim().orEmpty()
        val lonText = rows["gps_lon"]?.edit?.text?.toString()?.trim().orEmpty()
        if (latText.isNotEmpty() || lonText.isNotEmpty()) {
            val la = latText.toDoubleOrNull()
            val lo = lonText.toDoubleOrNull()
            if (la == null || la < -90.0 || la > 90.0 || lo == null || lo < -180.0 || lo > 180.0) {
                toast(T("GPS 坐标无效：纬度需在 -90 ~ 90、经度需在 -180 ~ 180（可点「地图选点」重新选择）", "Invalid GPS: latitude must be -90 to 90 and longitude -180 to 180 (tap «Map» to pick again)"))
                return false
            }
        }
        // 保存前再尝试一次「语言地区 → 时区」自动匹配（处理恰好在输入框里编辑完直接点保存的情况）
        rows["locale"]?.edit?.text?.toString()?.trim()?.let { syncTimeZoneFromLocale(it) }

        viewingPhone?.takeIf { editingApp == null }?.let { vp ->
            val r = phoneRoot(); val l = r.optJSONObject("list") ?: JSONObject()
            val old = l.optJSONObject(vp) ?: JSONObject()
            val o = JSONObject()
            for ((k, row) in rows) { val v = row.edit.text.toString().trim(); if (row.check.isChecked && v.isNotEmpty()) o.put(k, v) }
            o.put("_targets", org.json.JSONArray(targets.toList()))
            old.optJSONObject("_apps")?.let { o.put("_apps", it) }
            l.put(vp, o); prefs.edit().putString("phone_profiles", r.put("list", l).toString()).commit()
            if (tip != null) toast(tip)
            return true
        }
        val fieldMap = LinkedHashMap<String, String>()
        val editor = prefs.edit()
        val pkg = editingApp
        if (pkg == null) {
            // 默认配置：沿用原有的本地 on_/v_ 键保存
            for ((key, row) in rows) {
                val on = row.check.isChecked
                val value = row.edit.text.toString().trim()
                editor.putBoolean(SpoofSchema.onKey(key), on)
                editor.putString(SpoofSchema.valKey(key), value)
                if (on && value.isNotEmpty()) fieldMap[key] = value
            }
        } else {
            // 单独配置：只更新该 APP 的 blob，不动默认配置的字段
            for ((key, row) in rows) {
                val on = row.check.isChecked
                val value = row.edit.text.toString().trim()
                if (on && value.isNotEmpty()) fieldMap[key] = value
            }
        }
        editor.putStringSet(SpoofSchema.TARGETS_KEY, HashSet(targets))

        // 默认 blob 始终根据「默认配置的本地字段 + 最新 targets」重新生成，保证白名单同步
        val defaultFieldMap = LinkedHashMap<String, String>()
        if (pkg == null) {
            // 正在编辑默认配置：默认 blob 就是本次从界面收集到的字段
            defaultFieldMap.putAll(fieldMap)
        } else {
            for (def in SpoofSchema.fields) {
                if (prefs.getBoolean(SpoofSchema.onKey(def.key), false)) {
                    val v = (prefs.getString(SpoofSchema.valKey(def.key), "") ?: "").trim()
                    if (v.isNotEmpty()) defaultFieldMap[def.key] = v
                }
            }
        }
        val systemWide = systemSwitch.isChecked
        editor.putBoolean(SpoofSchema.SYSTEM_KEY, systemWide)
        val defaultBlob = SpoofSchema.makeBlob(defaultFieldMap, targets, systemWide)
        editor.putString(SpoofSchema.BLOB_KEY, defaultBlob)

        val map = appBlobs()
        if (pkg != null) {
            // Sandbox profile in use: keep its identity with the profile and tag the blob with its id
            Profiles.get(this, pkg)?.let { ap ->
                Profiles.putFields(this, pkg, ap.active, fieldMap)
                fieldMap["_profile"] = ap.active
            }
            map[pkg] = SpoofSchema.makeBlob(fieldMap, targets)
        }
        var appJson = mapToJson(map)
        editor.putString(SpoofSchema.APP_BLOBS_KEY, appJson)
        // 用 commit() 同步落盘
        editor.commit()
        if (pkg == null) {
            // sandboxed apps keep only their app-level IDs; the essentials follow the live profile
            Profiles.relayerAll(this)
            appJson = prefs.getString(SpoofSchema.APP_BLOBS_KEY, "{}") ?: "{}"
        }
        // 同时写入 LSPosed 远程偏好（被 Hook 的目标进程通过 getRemotePreferences 读取）
        val on = prefs.getBoolean(MASTER_KEY, true)
        val remoteOk = if (on) RemotePrefs.publish(defaultBlob, appJson) else RemotePrefs.publish(SpoofSchema.makeBlob(emptyMap(), emptySet()), "{}")
        if (pkg == null) {
            syncRootProps(systemWide && on, defaultFieldMap)
            // the phone's own clock follows the live profile's time zone; the user's comes back when off
            val tzOn = systemWide && on; val tz = defaultFieldMap["timezone"]
            val app = applicationContext
            Thread {
                val e = try { SysTime.sync(app, tzOn, tz) } catch (t: Throwable) { t.toString() }
                if (e != null && e != "root") runOnUiThread { toast(T("时区未能设置：$e", "Time zone not set: $e")) }
            }.start()
        }
        if (tip != null) {
            toast(
                if (remoteOk) tip
                else T("$tip（未连接到 LSPosed，重新打开本应用后会自动补同步）", "$tip (not connected to LSPosed; it syncs next time you open the app)")
            )
        }
        return true
    }

    private fun refreshHeader() {
        val model = rows["model"]?.edit?.text?.toString()?.trim().orEmpty()
        val brand = rows["brand"]?.edit?.text?.toString()?.trim().orEmpty()
        val checked = rows.values.count { it.check.isChecked && it.edit.text.toString().isNotBlank() }
        modelInfo.text = if (model.isEmpty()) T("未设置机型", "No model set") else deviceTitle(brand, model)
        brandBox.removeAllViews()
        brandBox.addView(brandTile(brand.ifEmpty { "?" }, 52), FrameLayout.LayoutParams(dp(52), dp(52)))
        val fp = v("fingerprint")
        val os = Regex(":(\\d+(\\.\\d+)?)/").find(fp)?.groupValues?.get(1)?.let { if (Logos.slug(brand) == "apple") "iOS $it" else "Android $it" }
        val carrier = v("sim_operator_name").let { if (it.isEmpty()) "" else (flag(v("sim_country")) + " " + it).trim() }
        headMeta.text = listOfNotNull(os, carrier.ifEmpty { null }, plural(checked, "项已伪装", "field faked", "fields faked")).joinToString("  ·  ")
        val imei = v("imei")
        imeiView.visibility = if (imei.isEmpty()) View.GONE else View.VISIBLE
        imeiView.text = "IMEI " + (if (imeiShown || imei.length < 9) imei else imei.take(4) + "•••••" + imei.takeLast(4)) + if (imeiShown) "  ◉" else "  ◎"
        for (r in summaryRefreshers) r()
    }

    private fun refreshTargetBtn() {
        targetBtn.text = T("选择", "Choose")
        refreshModeHints()
    }

    // ------------------------------------------------------------------ 配置对象 / 按应用单独配置

    /** 读取本地保存的「按应用单独配置」映射 { 包名 -> blob } */
    private fun appBlobs(): LinkedHashMap<String, String> {
        val result = LinkedHashMap<String, String>()
        try {
            val obj = JSONObject(prefs.getString(SpoofSchema.APP_BLOBS_KEY, "{}") ?: "{}")
            val it = obj.keys()
            while (it.hasNext()) {
                val k = it.next()
                val v = obj.optString(k, "")
                if (v.isNotBlank()) result[k] = v
            }
        } catch (_: Throwable) {
        }
        return result
    }

    private fun mapToJson(map: Map<String, String>): String {
        val obj = JSONObject()
        for ((k, v) in map) obj.put(k, v)
        return obj.toString()
    }

    private fun appLabelMap(): Map<String, String> {
        return try {
            val pm = packageManager
            val intent = Intent(Intent.ACTION_MAIN, null).addCategory(Intent.CATEGORY_LAUNCHER)
            pm.queryIntentActivities(intent, 0)
                .associate { it.activityInfo.packageName to it.loadLabel(pm).toString() }
        } catch (_: Throwable) {
            emptyMap()
        }
    }

    private fun refreshConfigBtn() {
        val pkg = editingApp
        if (pkg == null) {
            editRow.visibility = View.GONE
            resetOverrideBtn.visibility = View.GONE
        } else {
            val label = appLabelMap()[pkg]
            val ap = Profiles.get(this, pkg)
            val pn = ap?.list?.firstOrNull { it.id == ap.active }?.name
            configBtn.text = T("正在编辑 ${label ?: pkg}", "Editing ${label ?: pkg}") + (if (pn != null) " · $pn" else "") + T(" · 完成 ✓", " · Done ✓")
            editRow.visibility = View.VISIBLE
            resetOverrideBtn.visibility = View.GONE
        }
    }

    /** 切换配置对象前先保存当前编辑内容（校验失败则中止切换） */
    private fun switchTo(pkg: String?) {
        if (pkg == editingApp) return
        if (!saveAll(null)) return
        editingApp = pkg
        loadSaved()
        refreshHeader()
        refreshConfigBtn()
        toast(if (pkg == null) T("已切换到默认配置", "Switched to the default profile") else T("已切换到 $pkg 的单独配置", "Switched to $pkg's own profile"))
    }

    private fun showConfigDialog() {
        val apps = appLabelMap()
        val overrides = appBlobs().keys.sorted()
        val items = ArrayList<String>()
        val actions = ArrayList<String?>()
        items.add((if (editingApp == null) "● " else "○ ") + T("默认配置（所有未单独配置的生效应用共用）", "Default profile (shared by every target app without its own)"))
        actions.add(null)
        for (p in overrides) {
            val label = apps[p]
            items.add((if (editingApp == p) "● " else "○ ") + T("单独配置：${if (label != null) "$label ($p)" else p}", "Own profile: ${if (label != null) "$label ($p)" else p}"))
            actions.add(p)
        }
        val canAdd = targets.isNotEmpty()
        if (canAdd) {
            items.add(T("＋ 为某个已生效应用单独配置…（从默认配置复制一份再修改）", "+ Give a target app its own profile… (copied from default)"))
            actions.add("__add__")
        }
        val builder = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(T("选择要编辑的配置对象", "Choose which profile to edit"))
            .setItems(items.toTypedArray()) { _, which ->
                val act = actions[which]
                when (act) {
                    null -> switchTo(null)
                    "__add__" -> showAppPickForOverride()
                    else -> switchTo(act)
                }
            }
            .setNegativeButton(T("关闭", "Close"), null)
        if (!canAdd) builder.setMessage(T("要按应用单独配置，请先在「生效应用」里勾选具体应用并保存。", "To give an app its own profile, first tick it in «Target apps» and save."))
        builder.show()
    }

    private fun showAppPickForOverride() {
        if (targets.isEmpty()) {
            toast(T("请先在「生效应用」里勾选具体 APP 并保存，再为它单独配置", "First tick the app in «Target apps» and save, then give it its own profile"))
            return
        }
        val apps = appLabelMap()
        val overrides = appBlobs()
        val list = targets.toList()
        val labels = list.map { p ->
            val label = apps[p]
            val name = if (label != null) "$label ($p)" else p
            if (overrides.containsKey(p)) T("$name（已有单独配置，点击进入编辑）", "$name (has own profile, tap to edit)") else name
        }.toTypedArray()
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(T("为哪个 APP 单独配置？", "Which app gets its own profile?"))
            .setItems(labels) { _, which ->
                val pkg = list[which]
                val existed = overrides.containsKey(pkg)
                if (!existed) {
                    // 先把当前默认配置保存好，再复制默认 blob 作为该 APP 的初始单独配置
                    if (!saveAll(null)) return@setItems
                    val map = appBlobs()
                    val defBlob = prefs.getString(SpoofSchema.BLOB_KEY, "{}") ?: "{}"
                    map[pkg] = defBlob
                    val appJson = mapToJson(map)
                    prefs.edit().putString(SpoofSchema.APP_BLOBS_KEY, appJson).commit()
                    RemotePrefs.publish(defBlob, appJson)
                }
                editingApp = pkg
                loadSaved()
                refreshHeader()
                refreshConfigBtn()
                toast(T("已进入 ${if (apps[pkg] != null) apps[pkg]!! + " " else ""}($pkg) 的单独配置，修改后点「保存并应用」", "Now editing ${if (apps[pkg] != null) apps[pkg]!! + " " else ""}($pkg)'s own profile; tap «Save & apply» when done"))
            }
            .setNegativeButton(T("取消", "Cancel"), null)
            .show()
    }

    private fun confirmResetOverride() {
        val pkg = editingApp ?: return
        val label = appLabelMap()[pkg]
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(T("恢复为跟随默认？", "Follow default again?"))
            .setMessage(T("将删除 ${if (label != null) "$label ($pkg)" else pkg} 的单独配置，之后它重新使用「默认配置」。", "This deletes the own profile of ${if (label != null) "$label ($pkg)" else pkg}; it will use the default profile again."))
            .setPositiveButton(T("恢复跟随默认", "Follow default")) { _, _ ->
                val map = appBlobs()
                map.remove(pkg)
                val appJson = mapToJson(map)
                prefs.edit().putString(SpoofSchema.APP_BLOBS_KEY, appJson).commit()
                val defBlob = prefs.getString(SpoofSchema.BLOB_KEY, "{}") ?: "{}"
                val ok = RemotePrefs.publish(defBlob, appJson)
                editingApp = null
                loadSaved()
                refreshHeader()
                refreshConfigBtn()
                refreshTargetBtn()
                toast(if (ok) T("已删除单独配置，$pkg 重新跟随默认配置", "Own profile deleted; $pkg follows the default profile again") else T("已删除单独配置（未连接到 LSPosed，重新打开本应用后自动补同步）", "Own profile deleted (not connected to LSPosed; it syncs next time you open the app)"))
            }
            .setNegativeButton(T("取消", "Cancel"), null)
            .show()
    }

    // ------------------------------------------------------------------ 语言地区 / 时区联动

    /** 根据语言地区标签匹配国家档案，并把时区自动设为当地默认时区；用户手动改过时区时尊重手动值 */
    private fun syncTimeZoneFromLocale(localeTag: String) {
        if (localeTag.isEmpty()) return
        val c = Presets.byLocale(localeTag) ?: return
        val tzRow = rows["timezone"] ?: return
        val current = tzRow.edit.text.toString().trim()
        if (current.isEmpty() || current == lastAutoTz) {
            tzRow.edit.setText(c.timezone)
            tzRow.check.isChecked = true
            lastAutoTz = c.timezone
        }
    }

    private fun applyLocale(tag: String) {
        setField("locale", tag)
        val c = Presets.byLocale(tag)
        val tzRow = rows["timezone"]
        if (c != null && tzRow != null) {
            tzRow.edit.setText(c.timezone)
            tzRow.check.isChecked = true
            lastAutoTz = c.timezone
            toast(T("已选择 ${c.locale}（${c.label}），时区自动设为 ${c.timezone}", "Picked ${c.locale} (${c.name}); time zone set to ${c.timezone}"))
        }
    }

    private fun showLocaleDialog() {
        val cur = rows["locale"]?.edit?.text?.toString()?.trim().orEmpty()
        val items = Presets.countries.sortedBy { it.name.lowercase() }.map { c ->
            PickerSheet.Item(
                badge = flagEmoji(c.iso),
                title = c.name,
                subtitle = "${c.locale} · ${c.timezone}",
                keywords = "${c.locale} ${c.label} ${L10n.countryEn(c.iso)} ${c.iso}",
                selected = c.locale == cur,
                onPick = { applyLocale(c.locale) }
            )
        }
        PickerSheet(this).show(T("语言地区（自动匹配时区）", "Language & region (sets time zone)"), T("搜索", "Search"), items)
    }

    // ------------------------------------------------------------------ GPS 地图选点

    /** 供 WebView 地图页面回调：用户在地图上点击或拖动标记后把经纬度回传原生层 */
    private inner class GpsBridge(val cb: (Double, Double) -> Unit) {
        @JavascriptInterface
        fun onPick(lat: Double, lon: Double) {
            cb(lat, lon)
        }
    }

    /**
     * GPS 地图选点对话框：
     * - 顶部搜索框：搜索内置离线地名库（各国首都 + 主要城市），点候选即定位并回填坐标
     * - 中部：内嵌 Leaflet + OpenStreetMap 瓦片地图（瓦片需联网；无网时仍可点击/拖动选点，只是底图为深色）
     * - 底部：纬度 / 经度输入框，可直接手动输入；「使用此坐标」写回字段
     */
    private fun showGpsDialog() {
        val places = Presets.places(this)

        // 初始坐标：已填的合法坐标 > 当前国家首都 > 北京
        var curLat = rows["gps_lat"]?.edit?.text?.toString()?.trim()?.toDoubleOrNull() ?: Double.NaN
        var curLon = rows["gps_lon"]?.edit?.text?.toString()?.trim()?.toDoubleOrNull() ?: Double.NaN
        var hasPoint = curLat in -90.0..90.0 && curLon in -180.0..180.0
        if (!hasPoint) {
            val c = currentCountry()
            if (c != null && (c.lat != 0.0 || c.lon != 0.0)) {
                curLat = c.lat; curLon = c.lon
            } else {
                curLat = 39.9042; curLon = 116.4074
            }
            hasPoint = true
        }

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), 0)
        }

        // ---- 搜索行 ----
        val searchRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val search = makeInput(T("搜索地名：北京 / 东京 / Tokyo / 巴黎（离线库 ${places.size} 个地点）", "Search places: Tokyo / Paris / Algiers (${places.size} offline places)"))
        searchRow.addView(search, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val clearBtn = makeButton(T("清空", "Clear")) { search.setText("") }.apply { textSize = 13f }
        searchRow.addView(clearBtn, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { leftMargin = dp(6) })
        box.addView(searchRow)

        // ---- 搜索结果列表 ----
        val resultList = ListView(this).apply {
            divider = null
            background = rounded(INPUT_BG, 8, BORDER)
        }
        box.addView(resultList, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(118)
        ).apply { topMargin = dp(6) })

        // ---- 地图 ----
        val web = WebView(this).apply {
            setBackgroundColor(Color.parseColor("#1A1D24"))
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.cacheMode = WebSettings.LOAD_DEFAULT
        }
        box.addView(web, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(236)
        ).apply { topMargin = dp(6) })

        // ---- 坐标输入 ----
        val numType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
        val latIn = makeInput(T("纬度 -90~90", "Latitude -90~90")).apply { inputType = numType; setText(fmtCoord(curLat)) }
        val lonIn = makeInput(T("经度 -180~180", "Longitude -180~180")).apply { inputType = numType; setText(fmtCoord(curLon)) }
        val coordRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        coordRow.addView(latIn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(6) })
        coordRow.addView(lonIn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        box.addView(coordRow, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(6) })
        box.addView(TextView(this).apply {
            text = T("点击地图或拖动标记选点，经纬度会同步到上方输入框，也可直接手动修改；底图瓦片需联网加载，无网时仍可选点。", "Tap the map or drag the marker; coordinates sync to the fields above and can be edited. Map tiles need internet, but picking works offline.")
            textSize = 11f
            setTextColor(MUTED)
            setPadding(dp(2), dp(4), 0, 0)
        })

        // ---- 搜索结果适配器 ----
        val shown = ArrayList<Place>()
        val adapter = object : BaseAdapter() {
            override fun getCount(): Int = shown.size
            override fun getItem(position: Int): Any = shown[position]
            override fun getItemId(position: Int): Long = position.toLong()
            override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
                val p = shown[position]
                val col = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(10), dp(6), dp(10), dp(6))
                }
                col.addView(TextView(this@MainActivity).apply {
                    text = "${p.name}  ${p.en}"
                    textSize = 14f
                    setTextColor(WHITE)
                })
                col.addView(TextView(this@MainActivity).apply {
                    text = "${p.country} · ${fmtCoord(p.lat)}, ${fmtCoord(p.lon)}"
                    textSize = 11f
                    setTextColor(MUTED)
                })
                return col
            }
        }
        resultList.adapter = adapter

        // ---- 地图 <-> 原生 同步 ----
        web.addJavascriptInterface(GpsBridge { lat, lon ->
            runOnUiThread {
                curLat = lat; curLon = lon
                latIn.setText(fmtCoord(lat))
                lonIn.setText(fmtCoord(lon))
            }
        }, "AndroidBridge")
        web.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                val zoom = if (curLat in -80.0..80.0) 11 else 4
                val safeLat = if (curLat in -85.0..85.0) curLat else 35.0
                val safeLon = if (curLon in -180.0..180.0) curLon else 105.0
                view?.evaluateJavascript(
                    "window.setPoint && window.setPoint(${fmtCoord(safeLat)}, ${fmtCoord(safeLon)}, $zoom, true);",
                    null
                )
            }
        }
        web.loadUrl("file:///android_asset/map.html")

        fun moveTo(lat: Double, lon: Double, zoom: Int) {
            curLat = lat; curLon = lon
            latIn.setText(fmtCoord(lat))
            lonIn.setText(fmtCoord(lon))
            web.evaluateJavascript(
                "window.setPoint && window.setPoint(${fmtCoord(lat)}, ${fmtCoord(lon)}, $zoom, true);",
                null
            )
        }

        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val q = s?.toString()?.trim()?.lowercase().orEmpty()
                shown.clear()
                if (q.isNotEmpty()) {
                    val parts = q.split(Regex("\\s+")).filter { it.isNotEmpty() }
                    for (p in places) {
                        val hay = (p.name + " " + p.en + " " + p.country).lowercase()
                        if (parts.all { hay.contains(it) }) {
                            shown.add(p)
                            if (shown.size >= 40) break
                        }
                    }
                }
                adapter.notifyDataSetChanged()
            }
        })
        resultList.setOnItemClickListener { _, _, position, _ ->
            val p = shown[position]
            moveTo(p.lat, p.lon, 11)
        }

        val dlg = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(T("GPS 地图选点", "GPS map picker"))
            .setView(box)
            .setPositiveButton(T("使用此坐标", "Use these coordinates"), null)
            .setNegativeButton(T("取消", "Cancel"), null)
            .create()
        dlg.setOnShowListener {
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val la = latIn.text.toString().trim().toDoubleOrNull()
                val lo = lonIn.text.toString().trim().toDoubleOrNull()
                if (la == null || la < -90.0 || la > 90.0) {
                    toast(T("纬度需为 -90 ~ 90 的数字", "Latitude must be a number from -90 to 90"))
                    return@setOnClickListener
                }
                if (lo == null || lo < -180.0 || lo > 180.0) {
                    toast(T("经度需为 -180 ~ 180 的数字", "Longitude must be a number from -180 to 180"))
                    return@setOnClickListener
                }
                setField("gps_lat", fmtCoord(la))
                setField("gps_lon", fmtCoord(lo))
                dlg.dismiss()
                toast(T("已填入 GPS 坐标（${fmtCoord(la)}, ${fmtCoord(lo)}），点「保存并应用」生效", "GPS set to (${fmtCoord(la)}, ${fmtCoord(lo)}); tap «Save & apply» to apply"))
            }
        }
        dlg.setOnDismissListener {
            try {
                web.removeJavascriptInterface("AndroidBridge")
                web.destroy()
            } catch (_: Throwable) {
            }
        }
        dlg.show()
    }

    // ------------------------------------------------------------------ 通用：可模糊搜索的单选列表对话框

    /**
     * @param items 每项为 (显示文本, 搜索辅助文本)
     * @param onPick 回调参数为命中项在 items 中的下标
     */
    private fun showSearchSingleChoice(
        title: String,
        items: List<Pair<String, String>>,
        onPick: (Int) -> Unit
    ) {
        val rows = items.mapIndexed { idx, (label, hay) ->
            PickerSheet.Item(badge = label.take(1).uppercase(), title = label, keywords = hay, onPick = { onPick(idx) })
        }
        PickerSheet(this).show(title, T("搜索", "Search"), rows)
    }

    // ------------------------------------------------------------------ 机型 / 随机

    private fun applyModel(preset: ModelPreset) {
        // 机型库未提供的字段（board/hardware/display/bootloader）为空：清空并取消勾选，避免残留上一个机型的值
        for ((k, v) in preset.toMap()) {
            if (v.isNotEmpty()) {
                setField(k, v, true)
            } else {
                rows[k]?.edit?.setText("")
                rows[k]?.check?.isChecked = false
            }
        }
        // identifiers that belong to this brand (IMEI TAC, serial format)
        setField("imei", Gen.imeiFor(preset.brand))
        setField("imei2", Gen.imeiFor(preset.brand))
        setField("serial", Gen.serialFor(preset.brand))
        refreshHeader()
    }

    /**
     * 机型选择对话框：上方品牌框 + 下方型号框 + 顶部模糊搜索；点型号直接应用。
     * 搜索时按「品牌名 / 型号代码 / 设备代号 / 市场名」模糊匹配，只保留有命中的品牌并在下方列出命中型号。
     */
    private fun showModelDialog() {
        val groups = Presets.groups(this)
        if (groups.isEmpty()) {
            toast(T("机型库读取失败，请重新安装应用", "Couldn't read the model library; please reinstall the app"))
            return
        }
        val curModel = rows["model"]?.edit?.text?.toString()?.trim().orEmpty()
        val curDevice = rows["device"]?.edit?.text?.toString()?.trim().orEmpty()
        val all = T("全部", "All")
        val items = ArrayList<PickerSheet.Item>()
        var curChip: String? = null
        for (g in groups) {
            val chipName = T(g.name, g.en)
            for (m in g.models) {
                val sel = m.model == curModel && m.device == curDevice
                if (sel) curChip = chipName
                val os = if (m.release.isEmpty()) "" else (if (m.isApple) " · iOS " else " · Android ") + m.release
                val hw = listOf(m.socModel, m.ramGb.let { if (it.isEmpty()) "" else "${it} GB" }).filter { it.isNotEmpty() }.joinToString(" · ")
                items.add(PickerSheet.Item(
                    badge = g.en.take(1).uppercase(),
                    iconRes = Logos.res(this, m.brand, g.en),
                    badgeColor = Logos.color(m.brand, g.en),
                    title = m.name,
                    subtitle = listOf(m.model.takeIf { it != m.name } ?: m.device, hw).filter { it.isNotEmpty() }.joinToString(" · ") + os,
                    keywords = listOf(m.model, m.device, m.product, m.brand, m.manufacturer, g.name, g.en, m.socModel, m.gpu).joinToString(" "),
                    chip = chipName,
                    selected = sel,
                    onPick = {
                        applyModel(m)
                        toast(T("已选择 ${m.name}", "${m.name} ready · tap Save"))
                    }
                ))
            }
        }
        val chips = listOf(all) + groups.map { T(it.name, it.en) }
        PickerSheet(this).show(
            T("选择机型", "Pick model"),
            T("搜索品牌 / 机型 / 型号 / 芯片", "Search brand, model, code or chip"),
            items, chips, curChip ?: all, all
        )
    }

    /** 随机全部：随机机型 + 随机设备标识 + 当前国家下重新随机号码 */
    private fun randomAll() {
        val all = Presets.allModels(this)
        if (all.isEmpty()) {
            toast(T("机型库为空，无法随机机型", "Model library is empty; can't randomize"))
            return
        }
        val preset = all.random()
        applyModel(preset)

        setField("android_id", Rand.androidId())
        setField("imei", Gen.imeiFor(preset.brand))
        setField("imei2", Gen.imeiFor(preset.brand))
        setField("meid", Rand.meid())
        setField("eid", Rand.eid())
        setField("serial", Gen.serialFor(preset.brand))
        setField("wifi_mac", Rand.mac())
        setField("wifi_bssid", Rand.mac())
        setField("wifi_ssid", Rand.ssid())
        setField("bt_mac", Rand.mac())

        // Random = everything: a new country with both SIMs, towers, EID, time zone, language, GPS
        val country = Presets.countries.random()
        applyCountry(country, country.operators.randomOrNull())
        refreshHeader()
    }

    /** 随机国家/地区：运营商、时区、语言、号码一起切换，保持自洽 */
    private fun randomCountry() {
        val c = Presets.countries.random()
        fillMobile(c)
        fillSim(2, c, c.operators.getOrNull(1) ?: c.operators.firstOrNull())
        val gpsTip = if (c.capital.isNotEmpty()) T("，GPS 默认为${c.capital}（${fmtCoord(c.lat)}, ${fmtCoord(c.lon)}）", ", GPS set to the capital (${fmtCoord(c.lat)}, ${fmtCoord(c.lon)})") else ""
        saveAll(T("已切换到 ${c.label}（${c.operatorName}），时区 ${c.timezone}$gpsTip，已保存", "Switched to ${c.name} (${c.operatorName}), time zone ${c.timezone}$gpsTip; saved"))
    }

    /** Fill SIM 1 (plus time zone, language, GPS and towers) from a country profile. */
    private fun fillMobile(c: CountryProfile, op: Pair<String, String>? = null) {
        fillSim(1, c, op)
        setField("timezone", c.timezone)
        setField("locale", c.locale)
        lastAutoTz = c.timezone
        // GPS defaults to the capital (change it any time with «Map»)
        if (c.lat != 0.0 || c.lon != 0.0) {
            setField("gps_lat", fmtCoord(c.lat))
            setField("gps_lon", fmtCoord(c.lon))
        }
        fillCells(1, false)
    }

    /** Fill one SIM slot's fields so operator code, IMSI, ICCID, country and number all agree. */
    private fun fillSim(slot: Int, c: CountryProfile, op: Pair<String, String>? = null) {
        val (code, name) = op ?: (c.simOperator to c.operatorName)
        val s = if (slot == 2) "2" else ""
        setField(if (slot == 2) "sim2_operator" else "sim_operator", code)
        setField(if (slot == 2) "sim2_operator_name" else "sim_operator_name", name)
        setField(if (slot == 2) "sim2_country" else "sim_country", c.iso)
        setField("subscriber_id$s", Rand.imsi(code))
        setField("sim_serial$s", Rand.iccid(c.callingCode, code.drop(3)))
        setField("phone_number$s", Rand.phone(c))
        if (slot == 2) {
            fillCells(2, false)
            setField("eid", Rand.eid())
        }
    }

    /** Fill SIM [slot]'s tower fields; the towers take that SIM's carrier (MCC/MNC) when hooked. */
    private fun fillCells(slot: Int, toastIt: Boolean) {
        for ((k, v) in Gen.cellFields(slot)) setField(k, v)
        if (toastIt) {
            val op = rows[if (slot == 2) "sim2_operator_name" else "sim_operator_name"]?.edit?.text?.toString()?.trim().orEmpty()
            toast(T("已生成基站：${op.ifEmpty { "SIM $slot" }}", "Towers ready: ${op.ifEmpty { "SIM $slot" }}"))
        }
    }

    /** Country list, then that country's carriers, for SIM [slot]. */
    /**
     * Country sheet with flags. [slot] 0 = the whole country (both SIMs, towers, EID, time zone,
     * language, GPS, Wi-Fi); 1 or 2 = only that SIM. Countries with several carriers open them inline.
     */
    private fun showCarrierDialog(slot: Int) {
        val curIso = rows[if (slot == 2) "sim2_country" else "sim_country"]?.edit?.text?.toString()?.trim()?.lowercase().orEmpty()
        val curOp = rows[if (slot == 2) "sim2_operator" else "sim_operator"]?.edit?.text?.toString()?.trim().orEmpty()
        val items = Presets.countries.sortedBy { it.name.lowercase() }.map { c ->
            val ops = c.operators
            val pick = { op: Pair<String, String> ->
                when (slot) {
                    0 -> applyCountry(c, op)
                    1 -> fillMobile(c, op)
                    else -> fillSim(2, c, op)
                }
                refreshHeader()
                toast(T("${c.name} · ${op.second}，记得保存", "${c.name} · ${op.second} ready · tap Save"))
            }
            val children = ops.map { op ->
                PickerSheet.Item(badge = "", title = op.second, subtitle = op.first,
                    keywords = op.first, selected = c.iso == curIso && op.first == curOp, onPick = { pick(op) })
            }
            PickerSheet.Item(
                badge = flagEmoji(c.iso),
                title = c.name,
                subtitle = "+${c.callingCode} · " + if (ops.size == 1) ops[0].second else T("${ops.size} 个运营商", "${ops.size} carriers"),
                keywords = "${c.label} ${L10n.countryEn(c.iso)} ${c.iso} ${c.timezone} " + ops.joinToString(" ") { it.second + " " + it.first },
                selected = c.iso == curIso,
                children = children
            )
        }
        val title = when (slot) {
            0 -> T("选择国家", "Choose country")
            else -> T("SIM $slot：国家 / 运营商", "SIM $slot: country & carrier")
        }
        PickerSheet(this).show(title, T("搜索国家 / 运营商 / 代码", "Search country, carrier or code"), items)
    }

    /** Whole country: SIM 1 = [op1], SIM 2 = the next carrier, towers for both, EID, tz, language, GPS, Wi-Fi name. */
    private fun applyCountry(c: CountryProfile, op1: Pair<String, String>? = null) {
        val first = op1 ?: c.operators.firstOrNull()
        fillMobile(c, first)
        val second = c.operators.firstOrNull { it != first } ?: first
        fillSim(2, c, second)
        setField("wifi_ssid", Rand.ssid())
        setField("wifi_bssid", Rand.mac())
    }

    private fun fmtCoord(v: Double): String = String.format(java.util.Locale.US, "%.6f", v)

    /** 根据当前填入的时区/国家码/语言匹配国家档案 */
    private fun currentCountry(): CountryProfile? {
        val tz = rows["timezone"]?.edit?.text?.toString()?.trim().orEmpty()
        val iso = rows["sim_country"]?.edit?.text?.toString()?.trim()?.lowercase().orEmpty()
        val loc = rows["locale"]?.edit?.text?.toString()?.trim().orEmpty()
        return Presets.countries.firstOrNull { it.timezone == tz }
            ?: Presets.byIso(iso)
            ?: Presets.byLocale(loc)
    }

    // ------------------------------------------------------------------ 生效应用（可模糊搜索的多选列表）

    private fun showTargetsDialog() {
        val pm = packageManager
        val intent = Intent(Intent.ACTION_MAIN, null).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(intent, 0)
            .map { it.activityInfo }
            .distinctBy { it.packageName }
            .filter { it.packageName != packageName }
            .map { ai -> Triple(ai.packageName, ai.loadLabel(pm).toString(), ai) }
            .sortedBy { it.second.lowercase() }
        if (apps.isEmpty()) {
            toast(T("没有找到可选择的已安装应用", "No installed apps found"))
            return
        }
        val all = T("全部", "All")
        val pickedChip = T("已选", "Picked")
        val ownChip = T("单独配置", "Own profile")
        val own = appBlobs().keys
        val items = apps.map { (pkg, label, ai) ->
            PickerSheet.Item(
                badge = label.take(1).uppercase(), title = label,
                subtitle = if (pkg in own) "$pkg · " + T("单独配置", "own profile") else pkg,
                keywords = pkg, chip = if (pkg in own) ownChip else "-", key = pkg,
                iconLoader = { ai.loadIcon(pm) }
            )
        }
        PickerSheet(this).show(
            T("生效应用", "Target apps"), T("搜索应用名或包名", "Search app or package"),
            items, listOf(all, pickedChip, ownChip), all, all,
            picked = LinkedHashSet(targets.filter { t -> apps.any { it.first == t } }),
            onDone = { set ->
                val before = HashSet(targets)
                targets.clear(); targets.addAll(set)
                refreshTargetBtn(); renderAppsList()
                // Mirage owns app scope: ticked apps go into its LSPosed scope, unticked ones come out (only those Mirage added)
                val add = set - before; val drop = before - set - Profiles.apps(this)
                if (add.isNotEmpty() || drop.isNotEmpty()) Thread {
                    var err = ""
                    for (p in add) AutoScope.ensure(applicationContext, p).let { if (!it.ok) err = it.error }
                    for (p in drop) AutoScope.release(applicationContext, p).let { if (!it.ok) err = it.error }
                    runOnUiThread { if (err.isNotEmpty()) toast(if (err == "root") T("作用域未更新：需要 root", "Scope not updated: needs root") else T("作用域未更新：$err", "Scope not updated: $err")) }
                }.start()
                // apps added inside the live profile get their own sandboxed data at once
                if (editingApp == null && viewingPhone == null) {
                    saveAll(null)
                    val live = phoneRoot().optString("active", T("默认", "Default"))
                    storePhone(phoneRoot(), live)
                    bindPhoneApps(live) { refreshPhones() }
                }
                toast(T("已选择 ${targets.size} 个应用", "${targets.size} apps in this profile"))
            },
            pickedChip = pickedChip
        )
    }

    /** Apps Mirage leaves real while "All apps in scope" is on (every installed package, system ones too). */
    private fun showExcludeDialog() {
        val pm = packageManager
        @Suppress("DEPRECATION")
        val pkgs = (try { pm.getInstalledApplications(0) } catch (_: Throwable) { emptyList() })
            .filter { it.packageName != packageName && it.packageName !in AutoScope.FIXED }
            .map { ai -> Triple(ai.packageName, ai.loadLabel(pm).toString(), ai) }
            .sortedBy { it.second.lowercase() }
        val all = T("全部", "All")
        val pickedChip = T("保持真实", "Left real")
        val userChip = T("用户应用", "User")
        val sysChip = T("系统应用", "System")
        val items = pkgs.map { (pkg, label, ai) ->
            val sys = (ai.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0
            PickerSheet.Item(
                badge = label.take(1).uppercase(), title = label, subtitle = pkg, keywords = pkg,
                chip = if (sys) sysChip else userChip, key = pkg, iconLoader = { ai.loadIcon(pm) }
            )
        }
        PickerSheet(this).show(
            T("保持真实的应用", "Leave these real"), T("搜索应用名或包名", "Search app or package"),
            items, listOf(all, pickedChip, userChip, sysChip), pickedChip, all,
            picked = AutoScope.excludes(this).filter { ex -> pkgs.any { it.first == ex } }.toSet(),
            onDone = { set ->
                prefs.edit().putStringSet(AutoScope.EXCLUDE_KEY, HashSet(set)).apply()
                refreshModeHints()
                if (AutoScope.isOn(this)) runAutoScope()
            },
            pickedChip = pickedChip
        )
    }

    /** Applies "All apps in scope" through root, off the main thread. */
    private fun runAutoScope() {
        val t = HashSet(targets)
        Thread {
            val r = try { AutoScope.sync(applicationContext, t) } catch (e: Throwable) { AutoScope.Result(false, 0, 0, e.message ?: "error") }
            runOnUiThread {
                toast(when {
                    !r.ok && r.error == "root" -> T("需要 root 权限（APatch 里给 Mirage 授权）", "Needs root: grant Mirage in APatch")
                    !r.ok -> T("作用域未更新：${r.error}", "Scope not updated: ${r.error}")
                    AutoScope.isOn(this) -> T("已加入 ${r.added} 个应用 · 应用下次启动生效，重启一次全部生效",
                        "${r.added} apps added · each applies on its next start, a reboot covers all")
                    else -> T("已移除 Mirage 加入的 ${r.removed} 个应用", "Removed the ${r.removed} apps Mirage added")
                })
                refreshModeHints()
            }
        }.start()
    }
}