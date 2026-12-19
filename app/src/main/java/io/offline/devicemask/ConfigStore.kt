package io.offline.devicemask

import android.content.Context
import org.json.JSONObject

internal object ConfigStore {
    private const val PREFS = "offline_mask_settings"
    private const val KEY_TARGETS = "targets"
    private const val KEY_CARRIER = "carrier_name"
    private const val KEY_COUNTRY = "country_iso"
    private const val KEY_WIFI_SSID = "wifi_ssid"
    private const val KEY_ENABLED = "enabled"

    fun save(context: Context, targets: String, carrier: String, country: String, ssid: String, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_TARGETS, targets.split(',', '\n', ';').map { it.trim() }
                .filter { it.matches(Regex("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+")) }
                .distinct().joinToString(","))
            .putString(KEY_CARRIER, carrier.trim())
            .putString(KEY_COUNTRY, country.trim().uppercase().take(2))
            .putString(KEY_WIFI_SSID, ssid.trim())
            .putBoolean(KEY_ENABLED, enabled)
            .apply()
    }

    fun targets(context: Context): Set<String> = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .getString(KEY_TARGETS, "").orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()

    fun json(context: Context): JSONObject {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return JSONObject().apply {
            put("enabled", p.getBoolean(KEY_ENABLED, false))
            put("carrierName", p.getString(KEY_CARRIER, "").orEmpty())
            put("countryIso", p.getString(KEY_COUNTRY, "").orEmpty())
            put("wifiSsid", p.getString(KEY_WIFI_SSID, "").orEmpty())
        }
    }
}
