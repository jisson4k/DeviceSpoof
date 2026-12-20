package io.offline.devicemask

import android.app.Activity
import android.content.pm.PackageManager
import android.os.Bundle
import android.graphics.Typeface
import android.view.ViewGroup
import android.widget.*
import org.json.JSONObject
import kotlin.random.Random

class MainActivity : Activity() {
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private lateinit var profileSpinner: Spinner
    private lateinit var appSpinner: Spinner
    private lateinit var profileName: EditText
    private lateinit var carrier: EditText
    private lateinit var country: EditText
    private lateinit var mcc: EditText
    private lateinit var mnc: EditText
    private lateinit var ssid: EditText
    private lateinit var androidId: EditText
    private lateinit var diagnostics: TextView
    private lateinit var appStatus: TextView
    private val profileIds = mutableListOf<String>()
    private val apps = mutableListOf<AppEntry>()
    private var loading = false

    private data class AppEntry(val label: String, val packageName: String, val status: String) {
        override fun toString() = "$label  ·  $status"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(26), dp(20), dp(24)); setBackgroundColor(0xFFF5F6F8.toInt())
        }
        setContentView(ScrollView(this).apply { addView(root) })
        root.addView(TextView(this).apply { text = "Offline Device Mask"; textSize = 25f; setTextColor(0xFF172033.toInt()); typeface = Typeface.DEFAULT_BOLD })
        root.addView(note("离线设备信息测试模块 · 单 APK · LSPosed / Android 9.0+"))

        section(root, "LSPosed 应用管理")
        root.addView(note("此列表用于管理已触发本模块 Hook 的应用，不要求与 LSPosed Scope 实时同步。取消 LSPosed 勾选不会删除该应用已保存的独立配置。"))
        section(root, "应用列表使用说明")
        root.addView(note("""如果列表里找不到目标 App，请按下面步骤操作：
1. 打开 LSPosed，确认已启用 Offline Device Mask 模块，并在作用域中勾选目标 App。
2. 启动目标 App 一次，等待进入主界面。
3. 如果仍未出现，进入会读取 SIM、运营商或 Wi-Fi 信息的页面，再返回本管理器点击“刷新应用列表”。

提示：应用只有在实际触发本模块已支持的 Hook 接口后才会登记到列表；因此刚勾选但尚未启动/触发相关接口时，列表暂时为空是正常现象。"""))
        appSpinner = Spinner(this); root.addView(appSpinner, LinearLayout.LayoutParams(-1, dp(50)))
        appStatus = note("尚无应用加载记录。请先确认 LSPosed 作用域设置，然后启动目标 App 一次，再刷新列表。")
        root.addView(appStatus)
        root.addView(actionButton("刷新应用列表") { refreshApps() })

        section(root, "所选应用的独立配置")
        root.addView(note("灰色：未配置；绿色：已配置并启用；黄色：已配置但暂停。保存后需要强制停止并重新启动目标应用。每个应用保存独立配置，不会因修改模板而自动改变。"))
        profileName = field(root, "配置名称", "例如：测试设备 A")
        carrier = field(root, "运营商显示名称", "例如：Telekom")
        country = field(root, "运营商国家代码（ISO 两位）", "例如：de、us、gb")
        mcc = field(root, "MCC（三位数字）", "例如：262")
        mnc = field(root, "MNC（两位或三位数字）", "例如：01")
        ssid = field(root, "Wi-Fi SSID 显示值", "例如：Offline-Test-WiFi")
        androidId = field(root, "Android ID（16 位十六进制）", "例如：a1b2c3d4e5f60718")
        root.addView(note("仅替代目标 App 通过 Settings.Secure 读取 ANDROID_ID 的结果；不修改系统真实 Android ID。留空表示不伪装。建议每个测试环境使用独立值。"))
        root.addView(actionButton("保存所选应用配置并启用") { saveSelectedApp(true) })
        root.addView(actionButton("暂停所选应用伪装") { setSelectedAppEnabled(false) })
        root.addView(actionButton("恢复所选应用伪装") { setSelectedAppEnabled(true) })
        root.addView(actionButton("载入所选应用配置") { loadSelectedAppConfig() })

        section(root, "设备模板（作为配置预设）")
        profileSpinner = Spinner(this); root.addView(profileSpinner, LinearLayout.LayoutParams(-1, dp(48)))
        root.addView(actionButton("载入模板到编辑框") { loadSelectedProfile() })
        root.addView(actionButton("保存当前编辑内容为新模板") { saveAsNew() })
        root.addView(actionButton("更新当前模板") { updateCurrent() })
        root.addView(actionButton("删除当前模板") { deleteCurrent() })
        root.addView(actionButton("设为默认模板") {
            selectedProfileId()?.let { ConfigStore.setDefaultTemplate(this, it); refreshProfiles(it); toast("已设为默认模板") }
        })

        section(root, "随机生成器")
        root.addView(note("随机结果仅填入编辑框，预览后再保存。支持随机运营商组合、国家代码和 Wi-Fi 名称；MCC/MNC 使用成对数据，不拆开乱配。"))
        root.addView(actionButton("随机运营商 + 国家代码") { randomCarrier() })
        root.addView(actionButton("随机 Wi-Fi SSID") { ssid.setText("Lab-WiFi-${Random.nextInt(1000, 9999)}") })
        root.addView(actionButton("随机生成 Android ID") { randomAndroidId() })
        root.addView(actionButton("随机生成当前所有可随机字段") { randomCarrier(); ssid.setText("Lab-WiFi-${Random.nextInt(1000, 9999)}"); randomAndroidId(); toast("随机结果已生成，请检查后保存") })

        section(root, "Hook 诊断")
        diagnostics = note("尚无诊断记录。")
        root.addView(diagnostics)
        root.addView(actionButton("刷新诊断") { refreshDiagnostics() })
        root.addView(note("当前 Hook 范围：运营商名称、国家代码、MCC/MNC 运营商代码、Wi-Fi SSID、Android ID。不会修改真实 SIM 或硬件身份。其他设备字段后续逐步增加。\n免费 · 离线 · 无账号 · 无激活 · 无广告 · 无网络请求\n版本 0.5.3"))

        refreshProfiles(); refreshApps(); refreshDiagnostics()
        appSpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, position: Int, id: Long) { if (!loading) updateAppStatus() }
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
        }
    }

    private fun section(parent: LinearLayout, text: String) {
        parent.addView(TextView(this).apply { this.text = text; textSize = 17f; typeface = Typeface.DEFAULT_BOLD; setTextColor(0xFF172033.toInt()); setPadding(0, dp(22), 0, dp(8)) })
    }
    private fun note(text: String) = TextView(this).apply { this.text = text; textSize = 12f; setTextColor(0xFF657086.toInt()); setPadding(0, dp(7), 0, dp(9)) }
    private fun field(parent: LinearLayout, label: String, hintText: String): EditText {
        parent.addView(TextView(this).apply { text = label; textSize = 14f; typeface = Typeface.DEFAULT_BOLD; setTextColor(0xFF263248.toInt()); setPadding(0, dp(10), 0, dp(5)) })
        return EditText(this).apply { hint = hintText; textSize = 14f; setSingleLine(true); setPadding(dp(12), dp(9), dp(12), dp(9)); setBackgroundColor(-1); parent.addView(this, LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT)) }
    }
    private fun actionButton(label: String, action: () -> Unit) = Button(this).apply { text = label; setOnClickListener { action() }; layoutParams = LinearLayout.LayoutParams(-1, dp(46)).apply { topMargin = dp(5) } }

    private fun refreshProfiles(selectId: String? = null) {
        val list = ConfigStore.templates(this); profileIds.clear(); val labels = mutableListOf<String>()
        for (i in 0 until list.length()) list.optJSONObject(i)?.let { item ->
            val id = item.optString("id"); profileIds += id
            labels += item.optString("name", "设备模板") + if (id == ConfigStore.defaultTemplateId(this)) "（默认）" else ""
        }
        profileSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, labels)
        val index = profileIds.indexOf(selectId ?: ConfigStore.defaultTemplateId(this)).coerceAtLeast(0)
        if (labels.isNotEmpty()) profileSpinner.setSelection(index)
    }
    private fun selectedProfileId() = profileIds.getOrNull(profileSpinner.selectedItemPosition)
    private fun selectedProfile(): JSONObject? {
        val id = selectedProfileId() ?: return null
        val list = ConfigStore.templates(this)
        for (i in 0 until list.length()) list.optJSONObject(i)?.takeIf { it.optString("id") == id }?.let { return it }
        return null
    }
    private fun putFields(item: JSONObject) {
        profileName.setText(item.optString("name", item.optString("profileName", "")))
        carrier.setText(item.optString("carrierName")); country.setText(item.optString("countryIso"))
        mcc.setText(item.optString("mcc")); mnc.setText(item.optString("mnc")); ssid.setText(item.optString("wifiSsid")); androidId.setText(item.optString("androidId"))
    }
    private fun currentValues() = JSONObject().apply {
        put("profileName", profileName.text.toString().ifBlank { "独立配置" })
        put("carrierName", carrier.text.toString().trim()); put("countryIso", country.text.toString().trim().lowercase().take(2))
        put("mcc", mcc.text.toString().filter(Char::isDigit).take(3)); put("mnc", mnc.text.toString().filter(Char::isDigit).take(3))
        put("wifiSsid", ssid.text.toString().trim()); put("androidId", androidId.text.toString().trim().lowercase())
    }
    private fun saveAsNew() {
        val v = currentValues(); if (!validAndroidId(v.optString("androidId"))) { toast("Android ID 必须是 16 位十六进制字符，或留空"); return }; val id = ConfigStore.saveTemplate(this, null, v.optString("profileName"), v.optString("carrierName"), v.optString("countryIso"), v.optString("wifiSsid"), v.optString("mcc"), v.optString("mnc"), v.optString("androidId"))
        refreshProfiles(id); toast("模板已保存。它只是预设，不会自动应用到目标应用。")
    }
    private fun updateCurrent() {
        val id = selectedProfileId() ?: return; val v = currentValues(); if (!validAndroidId(v.optString("androidId"))) { toast("Android ID 必须是 16 位十六进制字符，或留空"); return }
        ConfigStore.saveTemplate(this, id, v.optString("profileName"), v.optString("carrierName"), v.optString("countryIso"), v.optString("wifiSsid"), v.optString("mcc"), v.optString("mnc"), v.optString("androidId"))
        refreshProfiles(id); toast("模板已更新；已有应用配置不会被覆盖")
    }
    private fun deleteCurrent() { val id = selectedProfileId() ?: return; if (id == "default") { toast("默认模板不能删除"); return }; ConfigStore.deleteTemplate(this, id); refreshProfiles(); toast("模板已删除") }
    private fun loadSelectedProfile() { selectedProfile()?.let { putFields(it) } }

    private fun selectedApp() = apps.getOrNull(appSpinner.selectedItemPosition)
    private fun saveSelectedApp(enable: Boolean) {
        val app = selectedApp() ?: run { toast("还没有已登记的目标应用"); return }
        val v = currentValues(); val mccValue = v.optString("mcc"); val mncValue = v.optString("mnc"); val androidIdValue = v.optString("androidId")
        if ((mccValue.isNotBlank() || mncValue.isNotBlank()) && (mccValue.length != 3 || mncValue.length !in 2..3)) { toast("MCC 必须为三位，MNC 必须为两位或三位"); return }
        if (!validAndroidId(androidIdValue)) { toast("Android ID 必须是 16 位十六进制字符，或留空"); return }
        ConfigStore.saveAppConfig(this, app.packageName, v, enable); refreshApps(); selectPackage(app.packageName)
        toast("已保存 ${app.label} 的独立配置。请强制停止并重新启动目标应用。")
    }
    private fun setSelectedAppEnabled(value: Boolean) {
        val app = selectedApp() ?: return
        if (ConfigStore.appConfig(this, app.packageName) == null) { toast("该应用尚未配置"); return }
        ConfigStore.setAppEnabled(this, app.packageName, value); refreshApps(); selectPackage(app.packageName)
        toast(if (value) "已恢复伪装，请重启目标应用" else "已暂停伪装，配置保留；请重启目标应用")
    }
    private fun loadSelectedAppConfig() {
        val app = selectedApp() ?: return; val config = ConfigStore.appConfig(this, app.packageName)
        if (config == null) { toast("该应用尚未配置，请从模板载入或手动填写"); return }
        putFields(config); toast("已载入该应用自己的配置")
    }
    private fun selectPackage(pkg: String) { val index = apps.indexOfFirst { it.packageName == pkg }; if (index >= 0) appSpinner.setSelection(index); updateAppStatus() }
    private fun updateAppStatus() {
        val app = selectedApp() ?: return; val config = ConfigStore.appConfig(this, app.packageName)
        appStatus.text = when {
            config == null -> "● 未配置（灰色）\n${app.packageName}"
            config.optBoolean("enabled", false) -> "● 已配置并启用（绿色）\n${app.packageName} · ${config.optString("profileName")}"
            else -> "● 已配置但已暂停（黄色）\n${app.packageName} · ${config.optString("profileName")}"
        }
        appStatus.setTextColor(when { config == null -> 0xFF777777.toInt(); config.optBoolean("enabled", false) -> 0xFF16834A.toInt(); else -> 0xFFB7791F.toInt() })
    }

    @Suppress("DEPRECATION")
    private fun refreshApps() {
        val previous = selectedApp()?.packageName
        apps.clear(); val reports = ConfigStore.hookReports(this); val keys = reports.keys()
        while (keys.hasNext()) {
            val pkg = keys.next(); if (pkg == packageName) continue
            val info = try { packageManager.getApplicationInfo(pkg, 0) } catch (_: Throwable) { null }
            val label = if (info != null) packageManager.getApplicationLabel(info).toString() else pkg
            val config = ConfigStore.appConfig(this, pkg)
            val status = when { config == null -> "未配置"; config.optBoolean("enabled", false) -> "已配置"; else -> "已暂停" }
            apps += AppEntry(label, pkg, status)
        }
        apps.sortBy { it.label.lowercase() }
        appSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, apps)
        if (apps.isNotEmpty()) appSpinner.setSelection(apps.indexOfFirst { it.packageName == previous }.coerceAtLeast(0))
        updateAppStatus()
    }
    private fun validAndroidId(value: String) = value.isBlank() || value.matches(Regex("[0-9a-f]{16}"))

    private fun randomAndroidId() {
        val chars = "0123456789abcdef"
        androidId.setText((1..16).map { chars.random() }.joinToString(""))
    }
    private fun randomCarrier() {
        data class Carrier(val name: String, val country: String, val mcc: String, val mnc: String)
        val values = listOf(
            Carrier("Telekom.de", "de", "262", "01"), Carrier("Vodafone.de", "de", "262", "02"), Carrier("O2-de", "de", "262", "07"),
            Carrier("AT&T", "us", "310", "410"), Carrier("T-Mobile", "us", "310", "260"), Carrier("Verizon", "us", "311", "480"),
            Carrier("EE", "gb", "234", "30"), Carrier("Vodafone UK", "gb", "234", "15"), Carrier("Orange", "fr", "208", "01"),
            Carrier("NTT DOCOMO", "jp", "440", "10"), Carrier("Rogers", "ca", "302", "720"), Carrier("Telstra", "au", "505", "01")
        )
        val selected = values.random(); carrier.setText(selected.name); country.setText(selected.country); mcc.setText(selected.mcc); mnc.setText(selected.mnc)
        if (profileName.text.isNullOrBlank()) profileName.setText("随机运营商配置")
    }
    private fun refreshDiagnostics() {
        val reports = ConfigStore.hookReports(this); if (reports.length() == 0) { diagnostics.text = "尚无 Hook 诊断记录。"; return }
        val lines = mutableListOf<String>(); val keys = reports.keys()
        while (keys.hasNext()) { val pkg = keys.next(); val item = reports.optJSONObject(pkg) ?: continue; lines += "$pkg\n状态：${item.optString("status")}\n${item.optString("details")}" }
        diagnostics.text = lines.joinToString("\n\n").take(4000)
    }
    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()
}
