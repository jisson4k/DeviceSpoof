package io.offline.devicemask

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Local-only configuration. Each target package owns an independent snapshot. */
internal object ConfigStore {
    private const val PREFS = "offline_mask_settings"
    private const val KEY_TEMPLATES = "templates"
    private const val KEY_DEFAULT_TEMPLATE = "default_template"
    private const val KEY_APP_CONFIGS = "app_configs"
    private const val KEY_HOOK_REPORTS = "hook_reports"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun readObject(raw: String?, fallback: String = "{}") = try { JSONObject(raw ?: fallback) } catch (_: Throwable) { JSONObject() }

    private fun defaultTemplate(): JSONObject = JSONObject().apply {
        put("id", "default"); put("name", "默认模板")
        put("carrierName", ""); put("countryIso", ""); put("mcc", ""); put("mnc", ""); put("wifiSsid", ""); put("androidId", "")
    }

    fun templates(context: Context): JSONArray {
        val raw = prefs(context).getString(KEY_TEMPLATES, null)
        if (raw.isNullOrBlank()) return JSONArray().put(defaultTemplate())
        return try { JSONArray(raw).takeIf { it.length() > 0 } ?: JSONArray().put(defaultTemplate()) }
        catch (_: Throwable) { JSONArray().put(defaultTemplate()) }
    }

    fun defaultTemplateId(context: Context) = prefs(context).getString(KEY_DEFAULT_TEMPLATE, "default") ?: "default"

    fun saveTemplate(context: Context, id: String?, name: String, carrier: String, country: String, ssid: String,
                     mcc: String = "", mnc: String = "", androidId: String = ""): String {
        val list = templates(context); val templateId = id ?: UUID.randomUUID().toString()
        val item = JSONObject().apply {
            put("id", templateId); put("name", name.trim().ifBlank { "设备模板" })
            put("carrierName", carrier.trim()); put("countryIso", country.trim().lowercase().take(2))
            put("mcc", mcc.filter(Char::isDigit).take(3)); put("mnc", mnc.filter(Char::isDigit).take(3))
            put("wifiSsid", ssid.trim()); put("androidId", androidId.trim().lowercase().filter { it in '0'..'9' || it in 'a'..'f' }.take(16))
        }
        var replaced = false; val out = JSONArray()
        for (i in 0 until list.length()) {
            val old = list.optJSONObject(i) ?: continue
            if (old.optString("id") == templateId) { out.put(item); replaced = true } else out.put(old)
        }
        if (!replaced) out.put(item)
        prefs(context).edit().putString(KEY_TEMPLATES, out.toString()).apply()
        return templateId
    }

    fun deleteTemplate(context: Context, id: String) {
        if (id == "default") return
        val out = JSONArray(); templates(context).let { list ->
            for (i in 0 until list.length()) list.optJSONObject(i)?.takeIf { it.optString("id") != id }?.let { out.put(it) }
        }
        if (out.length() == 0) out.put(defaultTemplate())
        val p = prefs(context); val edit = p.edit().putString(KEY_TEMPLATES, out.toString())
        if (p.getString(KEY_DEFAULT_TEMPLATE, "default") == id) edit.putString(KEY_DEFAULT_TEMPLATE, "default")
        edit.apply()
    }

    fun setDefaultTemplate(context: Context, id: String) { prefs(context).edit().putString(KEY_DEFAULT_TEMPLATE, id).apply() }

    /** Copy template values into an app-owned config; later template edits do not affect it. */
    fun saveAppConfig(context: Context, packageName: String, values: JSONObject, enabled: Boolean = true) {
        val all = readObject(prefs(context).getString(KEY_APP_CONFIGS, "{}"))
        val snapshot = JSONObject(values.toString()).apply {
            put("configured", true); put("enabled", enabled); put("updatedAt", System.currentTimeMillis())
        }
        all.put(packageName, snapshot)
        prefs(context).edit().putString(KEY_APP_CONFIGS, all.toString()).apply()
    }

    fun setAppEnabled(context: Context, packageName: String, enabled: Boolean) {
        val all = readObject(prefs(context).getString(KEY_APP_CONFIGS, "{}"))
        val item = all.optJSONObject(packageName) ?: return
        item.put("enabled", enabled); item.put("updatedAt", System.currentTimeMillis())
        all.put(packageName, item); prefs(context).edit().putString(KEY_APP_CONFIGS, all.toString()).apply()
    }

    fun appConfig(context: Context, packageName: String): JSONObject? =
        readObject(prefs(context).getString(KEY_APP_CONFIGS, "{}")).optJSONObject(packageName)?.let { JSONObject(it.toString()) }

    fun configForPackage(context: Context, packageName: String): JSONObject {
        val config = appConfig(context, packageName)
        return JSONObject().apply {
            put("configured", config?.optBoolean("configured", false) ?: false)
            put("enabled", config?.optBoolean("enabled", false) ?: false)
            put("profileName", config?.optString("profileName", "") ?: "")
            listOf("carrierName", "countryIso", "mcc", "mnc", "wifiSsid", "androidId").forEach { key -> put(key, config?.optString(key, "") ?: "") }
        }
    }

    fun reportHook(context: Context, packageName: String, status: String, details: String) {
        val p = prefs(context); val reports = readObject(p.getString(KEY_HOOK_REPORTS, "{}"))
        val previous = reports.optJSONObject(packageName)
        reports.put(packageName, JSONObject().apply {
            put("status", status); put("details", details); put("updatedAt", System.currentTimeMillis())
            put("firstSeenAt", previous?.optLong("firstSeenAt")?.takeIf { it > 0 } ?: System.currentTimeMillis())
        })
        p.edit().putString(KEY_HOOK_REPORTS, reports.toString()).apply()
    }

    fun hookReports(context: Context) = readObject(prefs(context).getString(KEY_HOOK_REPORTS, "{}"))
}
