package com.devicespoof.module

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/** One spoofable field. Labels come in both languages; [label] follows the current UI language. */
data class FieldDef(
    val key: String,
    val zh: String,
    val en: String,
    val group: String,
    val hintZh: String = "",
    val hintEn: String = hintZh
) {
    val label: String get() = T(zh, en)
    val hint: String get() = T(hintZh, hintEn)
}

/** Field table, groups and the SharedPreferences / blob conventions. */
object SpoofSchema {
    // This edition's own package (BuildConfig.APPLICATION_ID = the real applicationId, suffix included),
    // so Mirage KM and stock Mirage never share a config provider or a scope entry.
    val MODULE_PKG: String = BuildConfig.APPLICATION_ID
    const val PREFS = "devicespoof"
    val AUTHORITY: String = "$MODULE_PKG.config"
    const val BLOB_KEY = "json_blob"
    const val TARGETS_KEY = "targets"

    /** System-wide mode switch (local pref) and its flag inside the default blob. */
    const val SYSTEM_KEY = "system_wide"
    const val BLOB_SYSTEM = "system"

    /**
     * Per-app profiles: JSON object { package -> blob } under app_blobs, both locally and in
     * LSPosed remote prefs. A target process prefers its own blob, else the default one.
     */
    const val APP_BLOBS_KEY = "app_blobs"
    /** Settings locks + data guard, overlaid on every profile by the hooks: {"timezone","locale","_tw_apps"}. */
    const val LOCKS_KEY = "locks"

    // Group ids (stable, never shown directly)
    const val G_BUILD = "build"
    const val G_ID = "id"
    const val G_NET = "net"
    const val G_SIM = "sim"
    const val G_SIM2 = "sim2"
    const val G_CELL = "cell"
    const val G_CELL2 = "cell2"
    const val G_SYS = "sys"
    const val G_HW = "hw"

    val groups = listOf(G_BUILD, G_HW, G_ID, G_NET, G_SIM, G_SIM2, G_CELL, G_CELL2, G_SYS)

    fun groupTitle(g: String): String = when (g) {
        G_BUILD -> T("机型", "Device model")
        G_ID -> T("设备标识", "Identifiers")
        G_NET -> T("网络", "Network")
        G_SIM -> T("SIM 1", "SIM 1")
        G_SIM2 -> T("SIM 2（含 eSIM）", "SIM 2 (eSIM ok)")
        G_CELL -> T("基站 · SIM 1", "Towers · SIM 1")
        G_CELL2 -> T("基站 · SIM 2", "Towers · SIM 2")
        G_SYS -> T("位置 / 地区", "Location & region")
        G_HW -> T("硬件 / 网页指纹", "Hardware & web fingerprint")
        else -> g
    }

    val fields: List<FieldDef> = listOf(
        // ---- Build ----
        FieldDef("brand", "品牌 BRAND", "Brand", G_BUILD, "Xiaomi"),
        FieldDef("manufacturer", "制造商 MANUFACTURER", "Manufacturer", G_BUILD, "Xiaomi"),
        FieldDef("model", "型号 MODEL", "Model", G_BUILD, "23127PN0CC"),
        FieldDef("device", "设备代号 DEVICE", "Device (codename)", G_BUILD, "houji"),
        FieldDef("product", "产品名 PRODUCT", "Product", G_BUILD, "houji"),
        FieldDef("board", "主板 BOARD", "Board", G_BUILD, "kalama"),
        FieldDef("hardware", "硬件 HARDWARE", "Hardware", G_BUILD, "qcom"),
        FieldDef("display", "显示版本 DISPLAY", "Display (build string)", G_BUILD, "UKQ1.230804.001"),
        FieldDef("build_id", "构建编号 ID", "Build ID", G_BUILD, "UKQ1.230804.001"),
        FieldDef("bootloader", "引导程序 BOOTLOADER", "Bootloader", G_BUILD, "unknown"),
        FieldDef("fingerprint", "系统指纹 FINGERPRINT", "Fingerprint", G_BUILD,
            "品牌/产品/设备:版本/ID/增量:类型/标签", "brand/product/device:release/id/incremental:type/tags"),
        FieldDef("serial", "序列号 SERIAL", "Serial number", G_BUILD, "随机字母数字", "random letters & digits"),
        FieldDef("device_name", "设备名称（设置里显示）", "Device name (shown in Settings)", G_BUILD, "iPhone 17 Pro"),
        FieldDef("user_agent", "浏览器 User-Agent", "Browser User-Agent", G_BUILD,
            "留空 = 自动", "empty = automatic"),

        // ---- Hardware & web fingerprint ----
        FieldDef("soc_manufacturer", "芯片厂商", "Chip maker", G_HW, "QTI"),
        FieldDef("soc_model", "芯片型号", "Chip model", G_HW, "SM8750"),
        FieldDef("gpu", "GPU（WebGL）", "GPU (WebGL)", G_HW, "Adreno (TM) 830"),
        FieldDef("screen", "屏幕像素", "Screen (px)", G_HW, "1080x2340"),
        FieldDef("density", "像素密度", "Pixel ratio", G_HW, "2.625"),
        FieldDef("ram_gb", "内存 GB", "RAM (GB)", G_HW, "12"),
        FieldDef("cpu_cores", "CPU 核心数", "CPU cores", G_HW, "8"),

        // ---- Identifiers ----
        FieldDef("android_id", "Android ID", "Android ID", G_ID, "16 位十六进制", "16 hex chars"),
        FieldDef("imei", "IMEI（卡槽 1）", "IMEI (slot 1)", G_ID, "15 位数字", "15 digits"),
        FieldDef("imei2", "IMEI（卡槽 2）", "IMEI (slot 2)", G_ID, "15 位数字", "15 digits"),
        FieldDef("meid", "MEID", "MEID", G_ID, "14 位十六进制", "14 hex chars"),

        // ---- Network ----
        FieldDef("wifi_mac", "Wi-Fi MAC", "Wi-Fi MAC", G_NET, "02:xx:xx:xx:xx:xx"),
        FieldDef("wifi_bssid", "Wi-Fi BSSID（路由器）", "Wi-Fi BSSID (router)", G_NET, "02:xx:xx:xx:xx:xx"),
        FieldDef("wifi_ssid", "Wi-Fi 名称 SSID", "Wi-Fi name (SSID)", G_NET, "不含引号", "without quotes"),
        FieldDef("bt_mac", "蓝牙 MAC", "Bluetooth MAC", G_NET, "02:xx:xx:xx:xx:xx"),

        // ---- SIM 1 ----
        FieldDef("sim_operator", "运营商代码 MCC+MNC", "Operator code (MCC+MNC)", G_SIM, "46000"),
        FieldDef("sim_operator_name", "运营商名称", "Operator name", G_SIM, "China Mobile"),
        FieldDef("sim_country", "国家代码", "Country code", G_SIM, "cn（小写两位）", "cn (2 lowercase letters)"),
        FieldDef("subscriber_id", "IMSI（用户 ID）", "IMSI (subscriber ID)", G_SIM, "15 位数字", "15 digits"),
        FieldDef("sim_serial", "ICCID（SIM 序列号）", "ICCID (SIM serial)", G_SIM, "19–20 位数字", "19–20 digits"),
        FieldDef("phone_number", "本机号码", "Phone number", G_SIM, "+8613800000000"),

        // ---- SIM 2 ----
        FieldDef("sim2_operator", "运营商代码 MCC+MNC", "Operator code (MCC+MNC)", G_SIM2, "46001"),
        FieldDef("sim2_operator_name", "运营商名称", "Operator name", G_SIM2, "China Unicom"),
        FieldDef("sim2_country", "国家代码", "Country code", G_SIM2, "cn"),
        FieldDef("subscriber_id2", "IMSI（用户 ID）", "IMSI (subscriber ID)", G_SIM2, "15 位数字", "15 digits"),
        FieldDef("sim_serial2", "ICCID（SIM 序列号）", "ICCID (SIM serial)", G_SIM2, "19–20 位数字", "19–20 digits"),
        FieldDef("phone_number2", "本机号码", "Phone number", G_SIM2, "+8613100000000"),
        FieldDef("eid", "EID（eSIM 芯片）", "EID (eSIM chip)", G_SIM2, "32 位数字", "32 digits"),

        // ---- Cell towers ----
        FieldDef("cell_tac", "跟踪区码 TAC / LAC", "Area code (TAC / LAC)", G_CELL, "1–65535"),
        FieldDef("cell_ci", "小区 ID（CI）", "Cell ID (CI)", G_CELL, "LTE 28 位 / 5G 36 位", "LTE 28-bit / 5G 36-bit"),
        FieldDef("cell_pci", "物理小区 PCI", "Physical cell ID (PCI)", G_CELL, "0–503"),
        FieldDef("cell_earfcn", "频点 EARFCN", "Channel (EARFCN)", G_CELL, "1300"),
        FieldDef("cell2_tac", "跟踪区码 TAC / LAC", "Area code (TAC / LAC)", G_CELL2, "1–65535"),
        FieldDef("cell2_ci", "小区 ID（CI）", "Cell ID (CI)", G_CELL2, "LTE 28 位 / 5G 36 位", "LTE 28-bit / 5G 36-bit"),
        FieldDef("cell2_pci", "物理小区 PCI", "Physical cell ID (PCI)", G_CELL2, "0–503"),
        FieldDef("cell2_earfcn", "频点 EARFCN", "Channel (EARFCN)", G_CELL2, "1300"),

        // ---- System / GPS ----
        FieldDef("gps_lat", "GPS 纬度 Latitude", "GPS latitude", G_SYS, "39.9042（-90 ~ 90）", "36.7538 (-90 to 90)"),
        FieldDef("gps_lon", "GPS 经度 Longitude", "GPS longitude", G_SYS, "116.4074（-180 ~ 180）", "3.0588 (-180 to 180)"),
        FieldDef("timezone", "时区", "Time zone", G_SYS, "Asia/Shanghai", "Africa/Algiers"),
        FieldDef("locale", "语言地区", "Language / region", G_SYS, "zh-CN", "ar-DZ")
    )

    fun prefs(ctx: Context): SharedPreferences =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun onKey(key: String) = "on_$key"
    fun valKey(key: String) = "v_$key"

    /** Pack enabled, non-empty fields and target apps into the JSON the hooked apps read. */
    fun makeBlob(fields: Map<String, String>, targets: Set<String>, systemWide: Boolean = false): String {
        val f = JSONObject()
        for ((k, v) in fields) {
            if (v.isNotEmpty()) f.put(k, v)
        }
        val arr = JSONArray()
        for (t in targets) arr.put(t)
        val root = JSONObject()
        root.put("fields", f)
        root.put("targets", arr)
        root.put(BLOB_SYSTEM, systemWide)
        return root.toString()
    }
}
