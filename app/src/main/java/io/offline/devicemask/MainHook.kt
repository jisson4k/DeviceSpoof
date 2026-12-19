package io.offline.devicemask

import android.net.Uri
import android.content.Context
import android.telephony.TelephonyManager
import android.net.wifi.WifiInfo
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface
import io.github.libxposed.api.XposedInterface
import org.json.JSONObject
import java.lang.reflect.Method

/** Modern libxposed API 102 entry. Hooks only presentation-oriented, non-unique fields. */
class MainHook : XposedModule() {
    private var targetPackage: String = ""
    @Volatile private var cachedConfig: JSONObject? = null

    override fun onModuleLoaded(param: XposedModuleInterface.ModuleLoadedParam) {
        super.onModuleLoaded(param)
    }

    override fun onPackageReady(param: XposedModuleInterface.PackageReadyParam) {
        super.onPackageReady(param)
        targetPackage = param.packageName
        if (targetPackage == "io.offline.devicemask" || targetPackage.isBlank()) return
        installTelephonyHooks()
        installWifiHooks()
    }

    private fun config(): JSONObject? {
        cachedConfig?.let { return it }
        return try {
            val at = Class.forName("android.app.ActivityThread")
            val app = at.getDeclaredMethod("currentApplication").invoke(null) as? Context ?: return null
            val uri = Uri.parse("content://io.offline.devicemask.config/config")
            val value = app.contentResolver.query(uri, arrayOf("config_json"), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            } ?: return null
            JSONObject(value).also { cachedConfig = it }
        } catch (_: Throwable) { null }
    }

    private fun active(key: String): String? {
        val c = config() ?: return null
        if (!c.optBoolean("enabled", false)) return null
        return c.optString(key, "").takeIf { it.isNotBlank() }
    }

    private fun installTelephonyHooks() {
        try {
            val cls = TelephonyManager::class.java
            val replacements = mapOf(
                "getNetworkOperatorName" to "carrierName",
                "getSimOperatorName" to "carrierName",
                "getNetworkCountryIso" to "countryIso",
                "getSimCountryIso" to "countryIso"
            )
            cls.declaredMethods.filter { it.name in replacements && it.returnType == String::class.java }.forEach { method ->
                hookString(method, replacements.getValue(method.name))
            }
        } catch (_: Throwable) { }
    }

    private fun installWifiHooks() {
        try {
            WifiInfo::class.java.declaredMethods
                .filter { it.name == "getSSID" && it.returnType == String::class.java }
                .forEach { hookString(it, "wifiSsid", quoteSsid = true) }
        } catch (_: Throwable) { }
    }

    private fun hookString(method: Method, key: String, quoteSsid: Boolean = false) {
        try {
            hook(method)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val replacement = active(key) ?: return@intercept chain.proceed()
                    if (quoteSsid && !replacement.startsWith("\"") && replacement != "<unknown ssid>") "\"$replacement\"" else replacement
                }
        } catch (_: Throwable) { }
    }
}
