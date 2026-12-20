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
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var prefs: SharedPreferences
    private val rows = LinkedHashMap<String, Row>()
    private val targets = LinkedHashSet<String>()
    private lateinit var modelInfo: TextView
    private lateinit var targetBtn: Button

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
            setTextColor(if (primary) Color.WHITE else WHITE)
            background = rounded(if (primary) ACCENT else BTN_BG, 10)
            stateListAnimator = null
            setOnClickListener { onClick() }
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
            text = "使用步骤：\n1. 在 LSPosed 管理器中启用本模块，并勾选需要伪装的应用（作用域）。\n2. 回到这里选择机型或点「随机全部」，再在「生效应用」里勾选应用（可不选 = 作用域内全部）。\n3. 点「保存并应用」，然后强行停止目标应用并重新打开。\n\n说明：本模块只改变被 Hook 应用「看到」的设备信息，不会修改系统本身；IMEI / IMSI / SIM 等字段仅在目标应用有权限读取时才有意义。"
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
        val et = EditText(this).apply {
            hint = def.hint
            textSize = 14f
            setTextColor(WHITE)
            setHintTextColor(MUTED)
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT
            background = rounded(INPUT_BG, 8, BORDER)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(4) }
        }
        col.addView(label)
        col.addView(et)

        row.addView(cb, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { rightMargin = dp(6) })
        row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        parent.addView(row)

        rows[def.key] = Row(cb, et)
    }

    // ------------------------------------------------------------------ 数据读写

    private fun loadSaved() {
        for (def in SpoofSchema.fields) {
            val row = rows[def.key] ?: continue
            row.check.isChecked = prefs.getBoolean(SpoofSchema.onKey(def.key), false)
            row.edit.setText(prefs.getString(SpoofSchema.valKey(def.key), "") ?: "")
        }
    }

    private fun setField(key: String, value: String, enable: Boolean = true) {
        val row = rows[key] ?: return
        row.edit.setText(value)
        if (enable) row.check.isChecked = true
    }

    private fun saveAll(tip: String? = null) {
        val fieldMap = LinkedHashMap<String, String>()
        val editor = prefs.edit()
        for ((key, row) in rows) {
            val on = row.check.isChecked
            val value = row.edit.text.toString().trim()
            editor.putBoolean(SpoofSchema.onKey(key), on)
            editor.putString(SpoofSchema.valKey(key), value)
            if (on && value.isNotEmpty()) fieldMap[key] = value
        }
        editor.putStringSet(SpoofSchema.TARGETS_KEY, HashSet(targets))
        editor.putString(SpoofSchema.BLOB_KEY, SpoofSchema.makeBlob(fieldMap, targets))
        editor.apply()
        if (tip != null) toast(tip)
    }

    private fun refreshHeader() {
        val model = rows["model"]?.edit?.text?.toString()?.trim().orEmpty()
        val brand = rows["brand"]?.edit?.text?.toString()?.trim().orEmpty()
        val checked = rows.values.count { it.check.isChecked }
        val title = if (model.isEmpty()) "当前机型：未设置" else "当前机型：$brand $model（已开启 $checked 项）"
        modelInfo.text = title
    }

    private fun refreshTargetBtn() {
        targetBtn.text = if (targets.isEmpty()) "选择生效应用（当前：全部作用域应用）" else "选择生效应用（已选 ${targets.size} 个）"
    }

    // ------------------------------------------------------------------ 动作

    private fun applyModel(preset: ModelPreset) {
        for ((k, v) in preset.toMap()) setField(k, v, true)
        refreshHeader()
    }

    private fun showModelDialog() {
        val items = Presets.models.map { "${it.name}  ·  ${it.brand} ${it.model}" }.toTypedArray()
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("选择机型")
            .setItems(items) { _, which ->
                applyModel(Presets.models[which])
                toast("已填充 ${Presets.models[which].name}，点「保存并应用」生效")
            }
            .setNegativeButton("取消", null)
            .show()
    }

    /** 随机全部：随机机型 + 随机设备标识 + 当前国家下重新随机号码 */
    private fun randomAll() {
        val preset = Presets.models.random()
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
        saveAll("已切换到 ${c.label}（${c.operatorName}）并保存")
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
    }

    /** 根据当前填入的时区/国家码匹配国家档案 */
    private fun currentCountry(): CountryProfile? {
        val tz = rows["timezone"]?.edit?.text?.toString()?.trim().orEmpty()
        val iso = rows["sim_country"]?.edit?.text?.toString()?.trim()?.lowercase().orEmpty()
        return Presets.countries.firstOrNull { it.timezone == tz }
            ?: Presets.countries.firstOrNull { it.iso == iso }
    }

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

        val names = apps.map { "${it.second}  (${it.first})" }.toTypedArray()
        val checked = BooleanArray(apps.size) { targets.contains(apps[it].first) }

        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("选择生效应用")
            .setMultiChoiceItems(names, checked) { _, which, isChecked -> checked[which] = isChecked }
            .setPositiveButton("确定") { _, _ ->
                targets.clear()
                apps.forEachIndexed { i, app -> if (checked[i]) targets.add(app.first) }
                refreshTargetBtn()
                toast("已选择 ${targets.size} 个应用，记得点「保存并应用」")
            }
            .setNeutralButton("清空选择") { _, _ ->
                targets.clear()
                refreshTargetBtn()
            }
            .setNegativeButton("取消", null)
            .show()
    }
}