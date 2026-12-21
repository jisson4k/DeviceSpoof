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
    private lateinit var targetBtn: Button
    private lateinit var configBtn: Button
    private lateinit var resetOverrideBtn: Button
    private lateinit var systemSwitch: android.widget.CompoundButton

    /** 当前正在编辑的配置对象：null = 默认配置（所有未单独配置的生效应用共用）；非 null = 该包名应用的单独配置 */
    private var editingApp: String? = null

    /** 最近一次「由语言地区自动带出」的时区；用于判断用户是否手动改过时区 */
    private var lastAutoTz: String? = null

    private class Row(val check: CheckBox, val edit: EditText)

    companion object {
        private val BG = Color.parseColor("#0F1115")
        private val CARD = Color.parseColor("#1A1D24")
        private val BORDER = Color.parseColor("#2C3240")
        private val INPUT_BG = Color.parseColor("#12151B")
        private val ACCENT = Color.parseColor("#4F8CFF")
        private val ACCENT_LIGHT = Color.parseColor("#8FB4FF")
        private val WHITE = Color.parseColor("#F2F5FA")
        private val MUTED = Color.parseColor("#8A93A6")
        private val BTN_BG = Color.parseColor("#2A3140")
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
            background = rounded(if (primary) ACCENT else BTN_BG, 10)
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
        background = rounded(INPUT_BG, 8, BORDER)
        setPadding(dp(10), dp(8), dp(10), dp(8))
    }

    /** A flat card. Views added to the returned layout sit inside it. */
    private fun makeCard(title: String? = null): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = rounded(CARD, 12, BORDER)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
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
            textSize = 13f; setTextColor(MUTED)
        }
        val titleTv = TextView(this).apply {
            text = title; textSize = 13f; setTextColor(ACCENT_LIGHT); setTypeface(typeface, Typeface.BOLD)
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

    private fun buildUi(): View {
        val frame = FrameLayout(this).apply { setBackgroundColor(BG) }
        val root = ScrollView(this).apply { isFillViewport = true; clipToPadding = false }
        frame.addView(root, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(88))
        }
        root.addView(box)

        // ---- top bar: title, language chip, help ----
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2), 0, 0, dp(8))
        }
        top.addView(TextView(this).apply {
            text = "Mirage"; textSize = 22f; setTextColor(WHITE); setTypeface(typeface, Typeface.BOLD)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val langLabel = when (L10n.mode(this)) { "en" -> "EN"; "zh" -> "中文"; else -> T("自动", "Auto") }
        top.addView(smallButton(langLabel) { showLanguageDialog() }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(6) })
        top.addView(smallButton("?") { showHelp() })
        box.addView(top)

        // ---- system-wide ----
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
        box.addView(sysCard)

        // ---- device + quick actions ----
        val quick = makeCard(null)
        modelInfo = TextView(this).apply {
            textSize = 13f; setTextColor(WHITE); setPadding(0, 0, 0, dp(8))
        }
        quick.addView(modelInfo)
        val qRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val qp = { LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(6) } }
        qRow.addView(smallButton(T("选择机型", "Pick model")) { showModelDialog() }, qp())
        qRow.addView(smallButton(T("随机", "Random")) {
            randomAll()
            saveAll(T("已随机全部并保存", "Randomized and saved"))
        }, qp())
        qRow.addView(smallButton(T("国家", "Country")) { randomCountry() }, qp())
        qRow.addView(smallButton(T("全关", "All off")) {
            for (r in rows.values) r.check.isChecked = false
            refreshHeader()
            toast(T("已全部关闭，记得保存", "All off; tap Save"))
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        quick.addView(qRow)
        val pRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(6), 0, 0) }
        configBtn = smallButton(T("配置：默认", "Profile: Default")) { showConfigDialog() }
        pRow.addView(configBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        resetOverrideBtn = smallButton(T("跟随默认", "Use default")) { confirmResetOverride() }.apply { visibility = View.GONE }
        pRow.addView(resetOverrideBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(6) })
        quick.addView(pRow)
        box.addView(quick)

        // ---- field groups, folded ----
        val openState = prefs.getStringSet("ui_open", emptySet()) ?: emptySet()
        for (group in SpoofSchema.groups) {
            val (content, refresh) = makeCollapsible(SpoofSchema.groupTitle(group), group in openState, group) { groupSummary(group) }
            summaryRefreshers.add(refresh)
            val action: Pair<String, () -> Unit>? = when (group) {
                SpoofSchema.G_SIM -> T("选择国家 / 运营商", "Choose country / carrier") to { showCarrierDialog(1) }
                SpoofSchema.G_SIM2 -> T("选择国家 / 运营商", "Choose country / carrier") to { showCarrierDialog(2) }
                SpoofSchema.G_CELL -> T("按 SIM 1 运营商生成", "Generate for SIM 1 carrier") to { fillCells(1, true) }
                SpoofSchema.G_CELL2 -> T("按 SIM 2 运营商生成", "Generate for SIM 2 carrier") to { fillCells(2, true) }
                else -> null
            }
            if (action != null) {
                content.addView(smallButton(action.first) { action.second(); refreshHeader() }, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6); bottomMargin = dp(2) })
            }
            for (def in SpoofSchema.fields) if (def.group == group) addFieldRow(content, def)
            box.addView((content.parent as View))
        }

        // ---- target apps ----
        val scopeCard = makeCard(null)
        val scRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val scCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scCol.addView(TextView(this).apply {
            text = T("生效应用", "Target apps"); textSize = 13f; setTextColor(ACCENT_LIGHT); setTypeface(typeface, Typeface.BOLD)
        })
        scopeHint = TextView(this).apply { textSize = 12f; setTextColor(MUTED) }
        scCol.addView(scopeHint)
        scRow.addView(scCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        targetBtn = smallButton(T("选择", "Choose")) { showTargetsDialog() }
        scRow.addView(targetBtn)
        scopeCard.addView(scRow)
        box.addView(scopeCard)

        // ---- floating save ----
        val btnSave = makeButton(T("保存并应用", "Save & apply"), primary = true) { saveAll(T("已保存", "Saved")) }.apply {
            textSize = 15f
            elevation = dp(6).toFloat()
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        frame.addView(btnSave, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM).apply {
            leftMargin = dp(12); rightMargin = dp(12); bottomMargin = dp(12)
        })

        // Edge-to-edge (forced on Android 15): keep the title clear of the status bar and Save clear of the nav bar
        frame.setOnApplyWindowInsetsListener { _, insets ->
            @Suppress("DEPRECATION")
            val t = insets.systemWindowInsetTop
            @Suppress("DEPRECATION")
            val b = insets.systemWindowInsetBottom
            box.setPadding(dp(12), dp(8) + t, dp(12), dp(88) + b)
            (btnSave.layoutParams as FrameLayout.LayoutParams).bottomMargin = dp(12) + b
            btnSave.requestLayout()
            insets
        }
        return frame
    }

    /**
     * System-wide model props through root (see [RootProps]). Only runs su when what would be
     * written changed, so a plain Save doesn't ask for root every time.
     */
    private fun syncRootProps(systemWide: Boolean, fields: Map<String, String>) {
        val props = if (systemWide) RootProps.propsFor(fields) else LinkedHashMap()
        val sig = props.entries.joinToString("\n") { "${it.key}=${it.value}" }.hashCode().toString()
        val last = prefs.getString("root_props_sig", null)
        if (last == sig) return
        if (last == null && props.isEmpty()) {
            prefs.edit().putString("root_props_sig", sig).apply()
            return
        }
        val version = try { packageManager.getPackageInfo(packageName, 0).versionName ?: "" } catch (_: Throwable) { "" }
        Thread {
            val r = RootProps.sync(if (systemWide) fields else null, version)
            runOnUiThread {
                if (r.ok) prefs.edit().putString("root_props_sig", sig).apply()
                val msg = when {
                    !r.rooted -> T("未获得 Root：机型只在作用域应用里改变", "No root access: the model changes only in scoped apps")
                    !r.ok -> T("Root 写入失败，请重试", "Root write failed; tap Save again")
                    props.isEmpty() -> T("整机机型已移除，重启生效", "Phone-wide model removed; reboot to apply")
                    else -> T("整机机型已就绪（${r.count} 项），重启生效", "Phone-wide model ready (${r.count} props); reboot to apply")
                }
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
            }
        }.start()
    }

    private fun refreshModeHints() {
        if (!::systemHint.isInitialized) return
        val on = systemSwitch.isChecked
        systemHint.text = if (on) T("所有应用，无需勾选", "Every app, no ticks needed") else T("仅勾选的应用", "Only the apps you tick")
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
            "1. LSPosed 启用 Mirage。\n2. 全局模式：作用域勾选 系统框架、电话服务、设置、系统界面，授予 Mirage Root，打开开关，保存，重启。所有应用无需勾选。\n3. 单应用模式：关闭全局开关，在 LSPosed 勾选目标应用。\n4. 选机型 / 国家，点保存。\n5. 单独配置：点「配置」给某个应用单独的值。\n\n运营商网络与基带始终看到真实值。关闭全局并重启即恢复。",
            "1. Enable Mirage in LSPosed.\n2. System-wide: scope System Framework, Phone, Settings and System UI, grant Mirage root, switch on, Save, reboot. No app ticks needed.\n3. Per app: switch off system-wide and tick apps in LSPosed.\n4. Pick a model and country, then Save.\n5. Own profile: tap Profile to give one app its own values.\n\nYour carrier and the modem always see the real values. Switch off and reboot to go back."
        )
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(T("使用说明", "How it works"))
            .setMessage(msg)
            .setPositiveButton("OK", null)
            .show()
    }

    private fun addFieldRow(parent: LinearLayout, def: FieldDef) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(3), 0, dp(3))
        }
        val cb = CheckBox(this).apply {
            buttonTintList = ColorStateList.valueOf(ACCENT)
            scaleX = 0.85f; scaleY = 0.85f
            setPadding(0, 0, 0, 0)
        }
        val label = TextView(this).apply {
            text = def.label
            textSize = 12f
            setTextColor(WHITE)
            maxLines = 2
            setPadding(0, 0, dp(6), 0)
        }
        val et = makeInput(def.hint).apply {
            textSize = 13f
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }
        row.addView(cb, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        row.addView(label, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.38f))
        row.addView(et, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.62f))
        if (def.key == "locale" || def.key == "gps_lat") {
            val b = if (def.key == "locale") smallButton(T("选择", "Pick")) { showLocaleDialog() }
            else smallButton(T("地图", "Map")) { showGpsDialog() }
            row.addView(b, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(6) })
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
            map[pkg] = SpoofSchema.makeBlob(fieldMap, targets)
        }
        val appJson = mapToJson(map)
        editor.putString(SpoofSchema.APP_BLOBS_KEY, appJson)
        // 用 commit() 同步落盘
        editor.commit()
        // 同时写入 LSPosed 远程偏好（被 Hook 的目标进程通过 getRemotePreferences 读取）
        val remoteOk = RemotePrefs.publish(defaultBlob, appJson)
        if (pkg == null) syncRootProps(systemWide, defaultFieldMap)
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
        val checked = rows.values.count { it.check.isChecked }
        val base = if (model.isEmpty()) T("未设置机型", "No model set") else "$brand $model"
        modelInfo.text = base + T("  ·  已开启 $checked 项", "  ·  $checked on")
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
            configBtn.text = T("配置：默认", "Profile: Default")
            resetOverrideBtn.visibility = View.GONE
        } else {
            val label = appLabelMap()[pkg]
            configBtn.text = T("配置：${label ?: pkg}", "Profile: ${label ?: pkg}")
            resetOverrideBtn.visibility = View.VISIBLE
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
        val items = Presets.countries
            .map { "${it.locale}  ·  ${it.name}" to "${it.locale} ${it.label} ${L10n.countryEn(it.iso)} ${it.iso}" }
            .sortedBy { it.first.lowercase() }
        showSearchSingleChoice(T("选择语言地区（自动匹配当地时区）", "Pick language/region (sets the local time zone)"), items) { idx ->
            val display = items[idx].first
            val tag = display.substringBefore("  ·").trim()
            applyLocale(tag)
        }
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
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(10), dp(20), 0)
        }
        val search = makeInput(T("输入关键字模糊搜索", "Type to search"))
        val listView = ListView(this).apply {
            divider = null
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(360))
        }
        box.addView(search)
        box.addView(listView, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(360)
        ).apply { topMargin = dp(8) })

        val filtered = ArrayList<Pair<String, String>>(items)
        val adapter = object : BaseAdapter() {
            override fun getCount(): Int = filtered.size
            override fun getItem(position: Int): Any = filtered[position]
            override fun getItemId(position: Int): Long = position.toLong()
            override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
                val tv = convertView as? TextView ?: TextView(this@MainActivity).apply {
                    textSize = 15f
                    setTextColor(WHITE)
                    setPadding(dp(6), dp(14), dp(6), dp(14))
                }
                tv.text = filtered[position].first
                return tv
            }
        }
        listView.adapter = adapter

        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val q = s?.toString()?.trim()?.lowercase().orEmpty()
                filtered.clear()
                if (q.isEmpty()) {
                    filtered.addAll(items)
                } else {
                    val parts = q.split(Regex("\\s+")).filter { it.isNotEmpty() }
                    for (item in items) {
                        val hay = (item.first + " " + item.second).lowercase()
                        if (parts.all { hay.contains(it) }) filtered.add(item)
                    }
                }
                adapter.notifyDataSetChanged()
            }
        })

        val dlg = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(title)
            .setView(box)
            .setNegativeButton(T("取消", "Cancel"), null)
            .create()

        listView.setOnItemClickListener { _, _, position, _ ->
            val picked = filtered[position]
            val originalIndex = items.indexOf(picked)
            if (originalIndex >= 0) onPick(originalIndex)
            dlg.dismiss()
        }
        dlg.show()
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
        refreshHeader()
    }

    /**
     * 机型选择对话框：上方品牌框 + 下方型号框 + 顶部模糊搜索；点型号直接应用。
     * 搜索时按「品牌名 / 型号代码 / 设备代号 / 市场名」模糊匹配，只保留有命中的品牌并在下方列出命中型号。
     */
    private fun showModelDialog() {
        val groups = Presets.groups(this)
        val total = groups.sumOf { it.models.size }
        if (groups.isEmpty()) {
            toast(T("机型库读取失败，请重新安装应用", "Couldn't read the model library; please reinstall the app"))
            return
        }

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(10), dp(20), 0)
        }
        val search = makeInput(T("模糊搜索：品牌 / 机型名 / 型号代码 / 设备代号", "Search: brand / name / model code / codename"))
        box.addView(search)

        fun sectionLabel(t: String) = TextView(this).apply {
            text = t
            textSize = 12f
            setTextColor(MUTED)
            setPadding(dp(2), dp(8), 0, dp(4))
        }

        box.addView(sectionLabel(T("品牌", "Brands")))
        val brandList = ListView(this).apply {
            divider = null
            background = rounded(INPUT_BG, 8, BORDER)
        }
        box.addView(brandList, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(136)))

        box.addView(sectionLabel(T("型号（点击直接应用）", "Models (tap to apply)")))
        val modelList = ListView(this).apply {
            divider = null
            background = rounded(INPUT_BG, 8, BORDER)
        }
        box.addView(modelList, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(250)).apply {
            bottomMargin = dp(4)
        })

        var query = ""
        var selBrand = 0
        val shownBrands = ArrayList<Int>()
        val shownModels = ArrayList<ModelPreset>()

        fun hayModel(m: ModelPreset): String =
            listOf(m.name, m.model, m.device, m.product, m.brand, m.manufacturer, "android" + m.release).joinToString(" ").lowercase()

        fun hayBrand(g: Presets.ModelGroup): String = (g.name + " " + g.en + " " + g.id).lowercase()

        val brandAdapter = object : BaseAdapter() {
            override fun getCount(): Int = shownBrands.size
            override fun getItem(position: Int): Any = shownBrands[position]
            override fun getItemId(position: Int): Long = shownBrands[position].toLong()
            override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
                val idx = shownBrands[position]
                val g = groups[idx]
                val selected = idx == selBrand
                val tv = TextView(this@MainActivity).apply {
                    text = T("${g.name}  ${g.en}  ·  ${g.models.size} 款", "${g.en}  ·  ${g.models.size} models")
                    textSize = 14f
                    setTextColor(if (selected) ACCENT_LIGHT else WHITE)
                    if (selected) setTypeface(typeface, Typeface.BOLD)
                    setPadding(dp(12), dp(9), dp(12), dp(9))
                    background = if (selected) rounded(Color.parseColor("#22304A"), 8) else null
                }
                return tv
            }
        }
        brandList.adapter = brandAdapter

        val modelAdapter = object : BaseAdapter() {
            override fun getCount(): Int = shownModels.size
            override fun getItem(position: Int): Any = shownModels[position]
            override fun getItemId(position: Int): Long = position.toLong()
            override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
                val m = shownModels[position]
                val col = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(12), dp(8), dp(12), dp(8))
                }
                col.addView(TextView(this@MainActivity).apply {
                    text = if (m.name == m.model) m.model else T("${m.name}（${m.model}）", "${m.name} (${m.model})")
                    textSize = 15f
                    setTextColor(WHITE)
                })
                val sub = buildString {
                    append(m.brand).append(" · ").append(m.device)
                    if (m.release.isNotEmpty()) append(if (m.isApple) " · iOS " else " · Android ").append(m.release)
                }
                col.addView(TextView(this@MainActivity).apply {
                    text = sub
                    textSize = 11f
                    setTextColor(MUTED)
                })
                return col
            }
        }
        modelList.adapter = modelAdapter

        fun rebuild() {
            val q = query.trim().lowercase()
            val parts = if (q.isEmpty()) emptyList() else q.split(Regex("\\s+")).filter { it.isNotEmpty() }
            shownBrands.clear()
            if (parts.isEmpty()) {
                for (i in groups.indices) shownBrands.add(i)
            } else {
                for (i in groups.indices) {
                    val g = groups[i]
                    val hitBrand = parts.all { hayBrand(g).contains(it) }
                    val hitModel = g.models.any { m -> val h = hayModel(m); parts.all { h.contains(it) } }
                    if (hitBrand || hitModel) shownBrands.add(i)
                }
            }
            if (shownBrands.isEmpty()) {
                selBrand = -1
            } else if (!shownBrands.contains(selBrand)) {
                selBrand = shownBrands[0]
            }
            shownModels.clear()
            if (selBrand >= 0) {
                for (m in groups[selBrand].models) {
                    if (parts.isEmpty()) {
                        shownModels.add(m)
                    } else {
                        val h = hayModel(m)
                        // 品牌名命中时显示该品牌全部型号；否则只显示命中关键字的型号
                        if (parts.all { h.contains(it) } || parts.all { hayBrand(groups[selBrand]).contains(it) }) shownModels.add(m)
                    }
                }
            }
            brandAdapter.notifyDataSetChanged()
            modelAdapter.notifyDataSetChanged()
        }

        val dlg = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(T("选择机型（${groups.size} 个品牌 · $total 款）", "Pick model (${groups.size} brands · $total models)"))
            .setView(box)
            .setNegativeButton(T("取消", "Cancel"), null)
            .create()

        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString().orEmpty()
                rebuild()
            }
        })
        brandList.setOnItemClickListener { _, _, position, _ ->
            selBrand = shownBrands[position]
            rebuild()
        }
        modelList.setOnItemClickListener { _, _, position, _ ->
            val m = shownModels[position]
            applyModel(m)
            dlg.dismiss()
            toast(T("已填充 ${m.name}（${m.model}），点「保存并应用」生效", "Filled ${m.name} (${m.model}); tap «Save & apply» to apply"))
        }

        rebuild()
        dlg.show()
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

        // 国家保持当前选择；未选择时随机一个国家
        val country = currentCountry() ?: Presets.countries.random()
        fillMobile(country)
        // SIM 2 (physical or eSIM): new identity in its own country, or SIM 1's when it has none
        val c2 = Presets.byIso(rows["sim2_country"]?.edit?.text?.toString()?.trim()?.lowercase().orEmpty()) ?: country
        fillSim(2, c2, c2.operators.getOrNull(if (c2 === country) 1 else 0) ?: c2.operators.firstOrNull())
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
    private fun showCarrierDialog(slot: Int) {
        val list = Presets.countries.sortedBy { it.name.lowercase() }
        val items = list.map { c ->
            "${c.name}  ·  ${c.operators.size} " + T("个运营商", if (c.operators.size == 1) "carrier" else "carriers") to
                "${c.label} ${L10n.countryEn(c.iso)} ${c.iso} ${c.operators.joinToString(" ") { it.second }}"
        }
        showSearchSingleChoice(T("SIM $slot：选择国家/地区", "SIM $slot: choose country"), items) { idx ->
            val c = list[idx]
            val ops = c.operators
            val applyOp = { op: Pair<String, String> ->
                if (slot == 1) fillMobile(c, op) else fillSim(2, c, op)
                refreshHeader()
                toast(T("SIM $slot 已设为 ${c.name} · ${op.second}，点「保存并应用」生效", "SIM $slot set to ${c.name} · ${op.second}; tap «Save & apply»"))
            }
            if (ops.size == 1) {
                applyOp(ops[0])
            } else {
                AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setTitle(T("${c.name}：选择运营商", "${c.name}: choose carrier"))
                    .setItems(ops.map { "${it.second}  (${it.first})" }.toTypedArray()) { _, w -> applyOp(ops[w]) }
                    .setNegativeButton(T("取消", "Cancel"), null)
                    .show()
            }
        }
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
            .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
            .distinctBy { it.first }
            .filter { it.first != packageName }
            .sortedBy { it.second.lowercase() }

        if (apps.isEmpty()) {
            toast(T("没有找到可选择的已安装应用", "No installed apps found"))
            return
        }

        // 记录每个应用的勾选状态（按包名），搜索过滤不会丢状态
        val checked = HashMap<String, Boolean>()
        apps.forEach { checked[it.first] = targets.contains(it.first) }

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(10), dp(20), 0)
        }
        val search = makeInput(T("输入应用名或包名模糊搜索", "Search by app name or package"))
        val countTv = TextView(this).apply {
            textSize = 12f
            setTextColor(MUTED)
            setPadding(dp(2), dp(8), 0, 0)
        }
        fun updateCount() {
            countTv.text = T("已勾选 ${checked.values.count { it }} 个应用", "${checked.values.count { it }} apps ticked")
        }
        updateCount()

        val listView = ListView(this).apply { divider = null }
        box.addView(search)
        box.addView(countTv)
        box.addView(listView, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(380)
        ).apply { topMargin = dp(4) })

        val filtered = ArrayList<Pair<String, String>>(apps)
        val adapter = object : BaseAdapter() {
            override fun getCount(): Int = filtered.size
            override fun getItem(position: Int): Any = filtered[position]
            override fun getItemId(position: Int): Long = position.toLong()
            override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
                val (pkg, label) = filtered[position]
                val row = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(4), dp(10), dp(4), dp(10))
                }
                val cb = CheckBox(this@MainActivity).apply {
                    isChecked = checked[pkg] == true
                    buttonTintList = ColorStateList.valueOf(ACCENT)
                    isClickable = false
                    isFocusable = false
                }
                val col = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.VERTICAL }
                col.addView(TextView(this@MainActivity).apply {
                    text = label
                    textSize = 15f
                    setTextColor(WHITE)
                })
                col.addView(TextView(this@MainActivity).apply {
                    text = pkg
                    textSize = 11f
                    setTextColor(MUTED)
                })
                if (appBlobs().containsKey(pkg)) {
                    col.addView(TextView(this@MainActivity).apply {
                        text = T("已单独配置", "Own profile")
                        textSize = 11f
                        setTextColor(ACCENT_LIGHT)
                    })
                }
                row.addView(cb, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { rightMargin = dp(8) })
                row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                return row
            }
        }
        listView.adapter = adapter

        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val q = s?.toString()?.trim()?.lowercase().orEmpty()
                filtered.clear()
                if (q.isEmpty()) {
                    filtered.addAll(apps)
                } else {
                    val parts = q.split(Regex("\\s+")).filter { it.isNotEmpty() }
                    for (app in apps) {
                        val hay = (app.second + " " + app.first).lowercase()
                        if (parts.all { hay.contains(it) }) filtered.add(app)
                    }
                }
                adapter.notifyDataSetChanged()
            }
        })

        listView.setOnItemClickListener { _, _, position, _ ->
            val pkg = filtered[position].first
            checked[pkg] = !(checked[pkg] ?: false)
            adapter.notifyDataSetChanged()
            updateCount()
        }

        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(T("选择生效应用（${apps.size} 个可安装应用）", "Choose target apps (${apps.size} installed)"))
            .setView(box)
            .setPositiveButton(T("确定", "OK")) { _, _ ->
                targets.clear()
                apps.forEach { app -> if (checked[app.first] == true) targets.add(app.first) }
                refreshTargetBtn()
                toast(T("已选择 ${targets.size} 个应用，记得点「保存并应用」", "${targets.size} apps picked; remember to tap «Save & apply»"))
            }
            .setNeutralButton(T("清空选择", "Clear selection")) { _, _ ->
                targets.clear()
                checked.keys.forEach { checked[it] = false }
                refreshTargetBtn()
            }
            .setNegativeButton(T("取消", "Cancel"), null)
            .show()
    }
}