package com.devicespoof.module

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/** 一个可伪装字段的定义 */
data class FieldDef(
    val key: String,
    val label: String,
    val group: String,
    val hint: String = ""
)

/** 字段表、分组、SharedPreferences 读写约定 */
object SpoofSchema {
    const val MODULE_PKG = "io.github.yarbtu.devicespoof"
    const val PREFS = "devicespoof"
    const val AUTHORITY = "io.github.yarbtu.devicespoof.config"
    const val BLOB_KEY = "json_blob"
    const val TARGETS_KEY = "targets"

    /**
     * 按应用单独配置（v1.4.0 起）：
     * 本地 SharedPreferences 与 LSPosed 远程偏好里都用键 app_blobs 保存一个 JSON 对象 { 包名 -> 该应用的配置 blob }。
     * 目标进程优先取自己包名对应的 blob（单独配置），没有则用默认 blob（json_blob，受 targets 白名单约束）。
     */
    const val APP_BLOBS_KEY = "app_blobs"

    const val G_BUILD = "设备型号信息（Build）"
    const val G_ID = "设备标识"
    const val G_NET = "网络信息"
    const val G_SIM = "SIM 卡 / 运营商"
    const val G_SYS = "系统环境 / GPS 定位"

    val groups = listOf(G_BUILD, G_ID, G_NET, G_SIM, G_SYS)

    val fields: List<FieldDef> = listOf(
        // ---- Build ----
        FieldDef("brand", "品牌 BRAND", G_BUILD, "Xiaomi"),
        FieldDef("manufacturer", "制造商 MANUFACTURER", G_BUILD, "Xiaomi"),
        FieldDef("model", "型号 MODEL", G_BUILD, "23127PN0CC"),
        FieldDef("device", "设备代号 DEVICE", G_BUILD, "houji"),
        FieldDef("product", "产品名 PRODUCT", G_BUILD, "houji"),
        FieldDef("board", "主板 BOARD", G_BUILD, "kalama"),
        FieldDef("hardware", "硬件 HARDWARE", G_BUILD, "qcom"),
        FieldDef("display", "显示版本 DISPLAY", G_BUILD, "UKQ1.230804.001"),
        FieldDef("build_id", "构建编号 ID", G_BUILD, "UKQ1.230804.001"),
        FieldDef("bootloader", "引导程序 BOOTLOADER", G_BUILD, "unknown"),
        FieldDef("fingerprint", "系统指纹 FINGERPRINT", G_BUILD, "品牌/产品/设备:版本/ID/增量:类型/标签"),
        FieldDef("serial", "序列号 SERIAL", G_BUILD, "随机字母数字"),

        // ---- 设备标识 ----
        FieldDef("android_id", "Android ID", G_ID, "16 位十六进制"),
        FieldDef("imei", "IMEI（卡槽 1）", G_ID, "15 位数字"),
        FieldDef("imei2", "IMEI（卡槽 2）", G_ID, "15 位数字"),
        FieldDef("meid", "MEID", G_ID, "14 位十六进制"),

        // ---- 网络 ----
        FieldDef("wifi_mac", "Wi-Fi MAC", G_NET, "02:xx:xx:xx:xx:xx"),
        FieldDef("wifi_bssid", "Wi-Fi BSSID（路由器）", G_NET, "02:xx:xx:xx:xx:xx"),
        FieldDef("wifi_ssid", "Wi-Fi 名称 SSID", G_NET, "不含引号"),
        FieldDef("bt_mac", "蓝牙 MAC", G_NET, "02:xx:xx:xx:xx:xx"),

        // ---- SIM ----
        FieldDef("sim_operator", "运营商代码 SIM Operator", G_SIM, "46000（MCC+MNC）"),
        FieldDef("sim_operator_name", "运营商名称", G_SIM, "China Mobile"),
        FieldDef("sim_country", "国家代码", G_SIM, "cn（小写两位）"),
        FieldDef("subscriber_id", "IMSI（用户 ID）", G_SIM, "15 位数字"),
        FieldDef("sim_serial", "ICCID（SIM 序列号）", G_SIM, "20 位数字"),
        FieldDef("phone_number", "本机号码", G_SIM, "138xxxxxxxx"),

        // ---- 系统 / GPS ----
        FieldDef("gps_lat", "GPS 纬度 Latitude", G_SYS, "39.9042（-90 ~ 90）"),
        FieldDef("gps_lon", "GPS 经度 Longitude", G_SYS, "116.4074（-180 ~ 180）"),
        FieldDef("timezone", "时区", G_SYS, "Asia/Shanghai"),
        FieldDef("locale", "语言地区", G_SYS, "zh-CN")
    )

    fun prefs(ctx: Context): SharedPreferences =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun onKey(key: String) = "on_$key"
    fun valKey(key: String) = "v_$key"

    /** 把「已勾选且非空」的字段和生效应用打包成 JSON，供被 Hook 的应用读取 */
    fun makeBlob(fields: Map<String, String>, targets: Set<String>): String {
        val f = JSONObject()
        for ((k, v) in fields) {
            if (v.isNotEmpty()) f.put(k, v)
        }
        val arr = JSONArray()
        for (t in targets) arr.put(t)
        val root = JSONObject()
        root.put("fields", f)
        root.put("targets", arr)
        return root.toString()
    }
}
