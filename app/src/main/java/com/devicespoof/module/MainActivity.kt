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
        targets.addAll(prefs.getStringSet(SpoofSchema.TARGETS_KEY, emptySet()) ?: emptySet())
        setContentView(buildUi())
        loadSaved()
        refreshHeader()
        refreshTargetBtn()
        refreshConfigBtn()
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

    private fun makeCard(title: String? = null): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = rounded(CARD, 14, BORDER)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) }
        }
        if (title != null) {
            card.addView(TextView(this).apply {
                text = title
                textSize = 15f
                setTextColor(ACCENT_LIGHT)
                setTypeface(typeface, Typeface.BOLD)
                setPadding(0, 0, 0, dp(6))
            })
        }
        return card
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    // ------------------------------------------------------------------ 界面

    private fun buildUi(): ScrollView {
        val root = ScrollView(this).apply { setBackgroundColor(BG) }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(20), dp(16), dp(28))
        }
        root.addView(box)

        // 标题
        box.addView(TextView(this).apply {
            text = "设备伪装"
            textSize = 26f
            setTextColor(WHITE)
            setTypeface(typeface, Typeface.BOLD)
        })
        box.addView(TextView(this).apply {
            text = "Xposed / LSPosed 模块 · 按应用伪装机型、设备标识与运营商"
            textSize = 12f
            setTextColor(MUTED)
            setPadding(0, dp(4), 0, dp(16))
        })

        // ---- 当前机型 & 快捷操作 ----
        val quick = makeCard("当前机型 / 快捷操作")
        modelInfo = TextView(this).apply {
            textSize = 14f
            setTextColor(WHITE)
            setPadding(0, 0, 0, dp(10))
        }
        quick.addView(modelInfo)

        val row1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val btnPick = makeButton("选择机型") { showModelDialog() }
        row1.addView(btnPick, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(8) })
        val btnRandomAll = makeButton("随机全部") {
            randomAll()
            saveAll("已随机全部并保存，重启目标应用后生效")
        }
        row1.addView(btnRandomAll, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        quick.addView(row1)

        val row2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, 0)
        }
        val btnRandomCountry = makeButton("随机国家/地区") { randomCountry() }
        row2.addView(btnRandomCountry, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(8) })
        val btnClearAll = makeButton("全部关闭") {
            for (r in rows.values) r.check.isChecked = false
            toast("已取消全部开关，点底部按钮保存")
        }
        row2.addView(btnClearAll, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        quick.addView(row2)

        // 配置对象：默认配置 / 某个 APP 的单独配置
        configBtn = makeButton("当前编辑：默认配置") { showConfigDialog() }.apply {
            setPadding(dp(12), dp(12), dp(12), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        }
        quick.addView(configBtn)
        resetOverrideBtn = makeButton("恢复为跟随默认（删除该 APP 的单独配置）") {
            confirmResetOverride()
        }.apply {
            textSize = 13f
            visibility = View.GONE
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) }
        }
        quick.addView(resetOverrideBtn)
        box.addView(quick)

        // ---- 各分组的字段卡片 ----
        for (group in SpoofSchema.groups) {
            val card = makeCard(group)
            for (def in SpoofSchema.fields) {
                if (def.group == group) addFieldRow(card, def)
            }
            box.addView(card)
        }

        // ---- 生效应用 ----
        val scopeCard = makeCard("生效应用")
        scopeCard.addView(TextView(this).apply {
            text = "只对勾选的应用生效；一个都不选时，作用于 LSPosed 作用域内的全部应用。修改后需强行停止目标应用再重新打开。"
            textSize = 12f
            setTextColor(MUTED)
            setPadding(0, 0, 0, dp(8))
        })
        targetBtn = makeButton("选择生效应用") { showTargetsDialog() }
        scopeCard.addView(targetBtn)
        box.addView(scopeCard)

        // ---- 保存 ----
        val btnSave = makeButton("保存并应用", primary = true) { saveAll("已保存，强行停止目标应用后重新打开即可生效") }
        btnSave.textSize = 16f
        btnSave.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(4) }
        btnSave.setPadding(dp(12), dp(14), dp(12), dp(14))
        box.addView(btnSave)

        box.addView(TextView(this).apply {
            text = "使用步骤：\n1. 在 LSPosed 管理器中启用本模块，并勾选需要伪装的应用（作用域）。\n2. 回到这里点「选择机型」：上方选品牌、下方选型号（顶部可模糊搜索品牌/机型/型号代码），点型号即自动填充；不选则点「随机全部」。\n3. 「语言地区」可点右侧「选择」从下拉列表里模糊搜索，选中后会自动匹配当地默认时区。\n4. 选国家/地区（含「随机国家/地区」）时，「GPS 纬度 / 经度」会自动填成该国首都坐标；想指定别的位置，点 GPS 纬度右侧「地图选点」：可搜索内置离线地名库，也可在地图上点击/拖动标记，或直接手动输入经纬度。\n5. 在「生效应用」里输入应用名或包名模糊搜索并勾选（不选 = 作用域内全部）。\n6. （可选）按应用单独配置：点「当前编辑：默认配置」→「为某个已生效应用单独配置」，会从默认配置复制一份，改完保存即可只对这个 APP 生效；其它已勾选 APP 继续用默认配置。单独配置过的 APP 可随时点「恢复为跟随默认」删除。\n7. 点「保存并应用」，然后强行停止目标应用并重新打开。\n\n说明：本模块只改变被 Hook 应用「看到」的设备信息，不会修改系统本身；IMEI / IMSI / SIM 等字段仅在目标应用有权限读取时才有意义。机型资料来自公开的真实设备指纹，机型库没给的字段（主板/硬件/显示版本/引导程序）会留空不写入。GPS 伪装只影响 android.location 的 LocationManager.getLastKnownLocation 与 Location.getLatitude/getLongitude；使用 Google Play 服务 FusedLocationProviderClient 的定位来自 GMS 进程，无法 Hook。"
            textSize = 12f
            setTextColor(MUTED)
            setPadding(0, dp(14), 0, 0)
            setLineSpacing(dp(4).toFloat(), 1.1f)
        })

        return root
    }

    private fun addFieldRow(parent: LinearLayout, def: FieldDef) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(6), 0, 0)
        }
        val cb = CheckBox(this).apply {
            buttonTintList = ColorStateList.valueOf(ACCENT)
        }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val label = TextView(this).apply {
            text = def.label
            textSize = 13f
            setTextColor(WHITE)
        }
        val et = makeInput(def.hint)

        if (def.key == "locale" || def.key == "gps_lat") {
            // 语言地区 / GPS 纬度：输入框 + 右侧按钮（「选择」语言地区下拉模糊搜索；「地图选点」离线地名搜索 + 地图选点）
            val editRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(4) }
            }
            et.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            editRow.addView(et)
            val pickBtn = if (def.key == "locale") {
                makeButton("选择") { showLocaleDialog() }.apply { textSize = 13f }
            } else {
                makeButton("地图选点") { showGpsDialog() }.apply { textSize = 13f }
            }
            editRow.addView(pickBtn, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { leftMargin = dp(8) })
            col.addView(label)
            col.addView(editRow)
            if (def.key == "locale") {
                // 手动输入语言地区后，失焦时自动匹配当地默认时区
                et.setOnFocusChangeListener { _, hasFocus ->
                    if (!hasFocus) syncTimeZoneFromLocale(et.text.toString().trim())
                }
            }
        } else {
            et.layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(4) }
            col.addView(label)
            col.addView(et)
        }

        row.addView(cb, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { rightMargin = dp(6) })
        row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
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
                toast("GPS 坐标无效：纬度需在 -90 ~ 90、经度需在 -180 ~ 180（可点「地图选点」重新选择）")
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
        val defaultBlob = SpoofSchema.makeBlob(defaultFieldMap, targets)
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
        if (tip != null) {
            toast(
                if (remoteOk) tip
                else "$tip（未连接到 LSPosed，重新打开本应用后会自动补同步）"
            )
        }
        return true
    }

    private fun refreshHeader() {
        val model = rows["model"]?.edit?.text?.toString()?.trim().orEmpty()
        val brand = rows["brand"]?.edit?.text?.toString()?.trim().orEmpty()
        val checked = rows.values.count { it.check.isChecked }
        val base = if (model.isEmpty()) "当前机型：未设置" else "当前机型：$brand $model（已开启 $checked 项）"
        val scope = editingApp?.let { "｜单独配置：$it" } ?: "｜默认配置"
        modelInfo.text = base + scope
    }

    private fun refreshTargetBtn() {
        targetBtn.text = if (targets.isEmpty()) "选择生效应用（当前：全部作用域应用）" else "选择生效应用（已选 ${targets.size} 个，含单独配置 ${appBlobs().size} 个）"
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
            configBtn.text = "当前编辑：默认配置（所有未单独配置的生效应用共用）"
            resetOverrideBtn.visibility = View.GONE
        } else {
            val label = appLabelMap()[pkg]
            configBtn.text = "当前编辑：${if (label != null) "$label ($pkg)" else pkg} · 单独配置"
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
        toast(if (pkg == null) "已切换到默认配置" else "已切换到 $pkg 的单独配置")
    }

    private fun showConfigDialog() {
        val apps = appLabelMap()
        val overrides = appBlobs().keys.sorted()
        val items = ArrayList<String>()
        val actions = ArrayList<String?>()
        items.add((if (editingApp == null) "● " else "○ ") + "默认配置（所有未单独配置的生效应用共用）")
        actions.add(null)
        for (p in overrides) {
            val label = apps[p]
            items.add((if (editingApp == p) "● " else "○ ") + "单独配置：${if (label != null) "$label ($p)" else p}")
            actions.add(p)
        }
        val canAdd = targets.isNotEmpty()
        if (canAdd) {
            items.add("＋ 为某个已生效应用单独配置…（从默认配置复制一份再修改）")
            actions.add("__add__")
        }
        val builder = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("选择要编辑的配置对象")
            .setItems(items.toTypedArray()) { _, which ->
                val act = actions[which]
                when (act) {
                    null -> switchTo(null)
                    "__add__" -> showAppPickForOverride()
                    else -> switchTo(act)
                }
            }
            .setNegativeButton("关闭", null)
        if (!canAdd) builder.setMessage("要按应用单独配置，请先在「生效应用」里勾选具体应用并保存。")
        builder.show()
    }

    private fun showAppPickForOverride() {
        if (targets.isEmpty()) {
            toast("请先在「生效应用」里勾选具体 APP 并保存，再为它单独配置")
            return
        }
        val apps = appLabelMap()
        val overrides = appBlobs()
        val list = targets.toList()
        val labels = list.map { p ->
            val label = apps[p]
            val name = if (label != null) "$label ($p)" else p
            if (overrides.containsKey(p)) "$name（已有单独配置，点击进入编辑）" else name
        }.toTypedArray()
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("为哪个 APP 单独配置？")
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
                toast("已进入 ${if (apps[pkg] != null) apps[pkg]!! + " " else ""}($pkg) 的单独配置，修改后点「保存并应用」")
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun confirmResetOverride() {
        val pkg = editingApp ?: return
        val label = appLabelMap()[pkg]
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("恢复为跟随默认？")
            .setMessage("将删除 ${if (label != null) "$label ($pkg)" else pkg} 的单独配置，之后它重新使用「默认配置」。")
            .setPositiveButton("恢复跟随默认") { _, _ ->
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
                toast(if (ok) "已删除单独配置，$pkg 重新跟随默认配置" else "已删除单独配置（未连接到 LSPosed，重新打开本应用后自动补同步）")
            }
            .setNegativeButton("取消", null)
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
            toast("已选择 ${c.locale}（${c.label}），时区自动设为 ${c.timezone}")
        }
    }

    private fun showLocaleDialog() {
        val items = Presets.countries
            .map { "${it.locale}  ·  ${it.label}" to "${it.locale} ${it.label} ${it.iso}" }
            .sortedBy { it.first.lowercase() }
        showSearchSingleChoice("选择语言地区（自动匹配当地时区）", items) { idx ->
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
        val search = makeInput("搜索地名：北京 / 东京 / Tokyo / 巴黎（离线库 ${places.size} 个地点）")
        searchRow.addView(search, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val clearBtn = makeButton("清空") { search.setText("") }.apply { textSize = 13f }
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
        val latIn = makeInput("纬度 -90~90").apply { inputType = numType; setText(fmtCoord(curLat)) }
        val lonIn = makeInput("经度 -180~180").apply { inputType = numType; setText(fmtCoord(curLon)) }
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
            text = "点击地图或拖动标记选点，经纬度会同步到上方输入框，也可直接手动修改；底图瓦片需联网加载，无网时仍可选点。"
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
            .setTitle("GPS 地图选点")
            .setView(box)
            .setPositiveButton("使用此坐标", null)
            .setNegativeButton("取消", null)
            .create()
        dlg.setOnShowListener {
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val la = latIn.text.toString().trim().toDoubleOrNull()
                val lo = lonIn.text.toString().trim().toDoubleOrNull()
                if (la == null || la < -90.0 || la > 90.0) {
                    toast("纬度需为 -90 ~ 90 的数字")
                    return@setOnClickListener
                }
                if (lo == null || lo < -180.0 || lo > 180.0) {
                    toast("经度需为 -180 ~ 180 的数字")
                    return@setOnClickListener
                }
                setField("gps_lat", fmtCoord(la))
                setField("gps_lon", fmtCoord(lo))
                dlg.dismiss()
                toast("已填入 GPS 坐标（${fmtCoord(la)}, ${fmtCoord(lo)}），点「保存并应用」生效")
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
        val search = makeInput("输入关键字模糊搜索")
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
            .setNegativeButton("取消", null)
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
            toast("机型库读取失败，请重新安装应用")
            return
        }

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(10), dp(20), 0)
        }
        val search = makeInput("模糊搜索：品牌 / 机型名 / 型号代码 / 设备代号")
        box.addView(search)

        fun sectionLabel(t: String) = TextView(this).apply {
            text = t
            textSize = 12f
            setTextColor(MUTED)
            setPadding(dp(2), dp(8), 0, dp(4))
        }

        box.addView(sectionLabel("品牌"))
        val brandList = ListView(this).apply {
            divider = null
            background = rounded(INPUT_BG, 8, BORDER)
        }
        box.addView(brandList, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(136)))

        box.addView(sectionLabel("型号（点击直接应用）"))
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
                    text = "${g.name}  ${g.en}  ·  ${g.models.size} 款"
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
                    text = if (m.name == m.model) m.model else "${m.name}（${m.model}）"
                    textSize = 15f
                    setTextColor(WHITE)
                })
                val sub = buildString {
                    append(m.brand).append(" · ").append(m.device)
                    if (m.release.isNotEmpty()) append(" · Android ").append(m.release)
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
            .setTitle("选择机型（${groups.size} 个品牌 · $total 款）")
            .setView(box)
            .setNegativeButton("取消", null)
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
            toast("已填充 ${m.name}（${m.model}），点「保存并应用」生效")
        }

        rebuild()
        dlg.show()
    }

    /** 随机全部：随机机型 + 随机设备标识 + 当前国家下重新随机号码 */
    private fun randomAll() {
        val all = Presets.allModels(this)
        if (all.isEmpty()) {
            toast("机型库为空，无法随机机型")
            return
        }
        val preset = all.random()
        applyModel(preset)

        setField("android_id", Rand.androidId())
        setField("imei", Rand.imei())
        setField("imei2", Rand.imei())
        setField("meid", Rand.meid())
        setField("serial", Rand.serial())
        setField("wifi_mac", Rand.mac())
        setField("wifi_bssid", Rand.mac())
        setField("wifi_ssid", Rand.ssid())
        setField("bt_mac", Rand.mac())

        // 国家保持当前选择；未选择时随机一个国家
        val country = currentCountry() ?: Presets.countries.random()
        fillMobile(country)
        refreshHeader()
    }

    /** 随机国家/地区：运营商、时区、语言、号码一起切换，保持自洽 */
    private fun randomCountry() {
        val c = Presets.countries.random()
        fillMobile(c)
        val gpsTip = if (c.capital.isNotEmpty()) "，GPS 默认为${c.capital}（${fmtCoord(c.lat)}, ${fmtCoord(c.lon)}）" else ""
        saveAll("已切换到 ${c.label}（${c.operatorName}），时区 ${c.timezone}$gpsTip，已保存")
    }

    private fun fillMobile(c: CountryProfile) {
        setField("sim_operator", c.simOperator)
        setField("sim_operator_name", c.operatorName)
        setField("sim_country", c.iso)
        setField("subscriber_id", Rand.imsi(c.mcc))
        setField("sim_serial", Rand.iccid())
        setField("phone_number", Rand.phone(c))
        setField("timezone", c.timezone)
        setField("locale", c.locale)
        lastAutoTz = c.timezone
        // 选择国家/地区后，GPS 默认取首都坐标（仍可用「地图选点」改成任意坐标）
        if (c.lat != 0.0 || c.lon != 0.0) {
            setField("gps_lat", fmtCoord(c.lat))
            setField("gps_lon", fmtCoord(c.lon))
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
            toast("没有找到可选择的已安装应用")
            return
        }

        // 记录每个应用的勾选状态（按包名），搜索过滤不会丢状态
        val checked = HashMap<String, Boolean>()
        apps.forEach { checked[it.first] = targets.contains(it.first) }

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(10), dp(20), 0)
        }
        val search = makeInput("输入应用名或包名模糊搜索")
        val countTv = TextView(this).apply {
            textSize = 12f
            setTextColor(MUTED)
            setPadding(dp(2), dp(8), 0, 0)
        }
        fun updateCount() {
            countTv.text = "已勾选 ${checked.values.count { it }} 个应用"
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
                        text = "已单独配置"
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
            .setTitle("选择生效应用（${apps.size} 个可安装应用）")
            .setView(box)
            .setPositiveButton("确定") { _, _ ->
                targets.clear()
                apps.forEach { app -> if (checked[app.first] == true) targets.add(app.first) }
                refreshTargetBtn()
                toast("已选择 ${targets.size} 个应用，记得点「保存并应用」")
            }
            .setNeutralButton("清空选择") { _, _ ->
                targets.clear()
                checked.keys.forEach { checked[it] = false }
                refreshTargetBtn()
            }
            .setNegativeButton("取消", null)
            .show()
    }
}