package io.offline.devicemask

import android.net.Uri
import android.content.Context
import android.os.Bundle
import android.telephony.TelephonyManager
import android.net.wifi.WifiInfo
import android.provider.Settings
import android.content.ContentResolver
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface
import io.github.libxposed.api.XposedInterface
import org.json.JSONObject
import java.lang.reflect.Method

/** Modern libxposed entry. LSPosed scope is the sole activation/target selection mechanism. */
class MainHook : XposedModule() {
    private var targetPackage: String = ""
    @Volatile private var cachedConfig: JSONObject? = null
    @Volatile private var installedHookCount: Int = 0
    @Volatile private var didReportLoaded: Boolean = false

    override fun onModuleLoaded(param: XposedModuleInterface.ModuleLoadedParam) {
        super.onModuleLoaded(param)
    }

    override fun onPackageReady(param: XposedModuleInterface.PackageReadyParam) {
        super.onPackageReady(param)
        targetPackage = param.packageName
        if (targetPackage == "io.offline.devicemask" || targetPackage.isBlank()) return
        var installed = 0
        val errors = mutableListOf<String>()
        installed += installTelephonyHooks(errors)
        installed += installWifiHooks(errors)
        installed += installAndroidIdHooks(errors)
        installedHookCount = installed
        // Application may not exist yet during onPackageReady; the first intercepted call reports status.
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
            JSONObject(value).also {
                cachedConfig = it
                if (!didReportLoaded) {
                    didReportLoaded = true
                    val configured = it.optBoolean("configured", false)
                    reportHook(if (configured) "配置已加载" else "未配置", "Hook 数量：$installedHookCount；${if (configured) "配置：${it.optString("profileName", "独立配置")}" else "等待在控制器中配置"}")
                }
            }
        } catch (t: Throwable) {
            reportHook("配置读取失败", t.javaClass.simpleName + ": " + (t.message ?: ""))
            null
        }
    }

    private fun active(key: String): String? {
        val c = config() ?: return null
        if (!c.optBoolean("enabled", false)) return null
        return c.optString(key, "").takeIf { it.isNotBlank() }
    }

    private fun installTelephonyHooks(errors: MutableList<String>): Int {
        var count = 0
        try {
            val cls = TelephonyManager::class.java
            val replacements = mapOf(
                "getNetworkOperatorName" to "carrierName",
                "getSimOperatorName" to "carrierName",
                "getNetworkCountryIso" to "countryIso",
                "getSimCountryIso" to "countryIso",
                "getNetworkOperator" to "operatorCode",
                "getSimOperator" to "operatorCode"
            )
            cls.declaredMethods.filter { it.name in replacements && it.returnType == String::class.java }.forEach { method ->
                if (hookString(method, replacements.getValue(method.name))) count++
            }
        } catch (t: Throwable) { errors += "Telephony: ${t.javaClass.simpleName}" }
        return count
    }

    private fun installWifiHooks(errors: MutableList<String>): Int {
        var count = 0
        try {
            WifiInfo::class.java.declaredMethods
                .filter { it.name == "getSSID" && it.returnType == String::class.java }
                .forEach { if (hookString(it, "wifiSsid", quoteSsid = true)) count++ }
        } catch (t: Throwable) { errors += "Wi-Fi: ${t.javaClass.simpleName}" }
        return count
    }


    private fun installAndroidIdHooks(errors: MutableList<String>): Int {
        var count = 0
        try {
            val methods = Settings.Secure::class.java.methods.filter { method ->
                method.name == "getString" && method.returnType == String::class.java &&
                    method.parameterTypes.size == 2 &&
                    method.parameterTypes[0] == ContentResolver::class.java &&
                    method.parameterTypes[1] == String::class.java
            }
            methods.forEach { method ->
                try {
                    hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val settingName = chain.getArg(1) as? String
                            val replacement = if (settingName == Settings.Secure.ANDROID_ID) active("androidId") else null
                            replacement ?: chain.proceed()
                        }
                    count++
                } catch (_: Throwable) { }
            }
        } catch (t: Throwable) { errors += "Android ID: ${t.javaClass.simpleName}" }
        return count
    }

    private fun hookString(method: Method, key: String, quoteSsid: Boolean = false): Boolean {
        return try {
            hook(method)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val replacement = if (key == "operatorCode") {
                        val c = config()
                        if (c?.optBoolean("enabled", false) == true) {
                            val mcc = c.optString("mcc", "")
                            val mnc = c.optString("mnc", "")
                            (mcc + mnc).takeIf { mcc.length == 3 && mnc.length in 2..3 && it.all(Char::isDigit) }
                        } else null
                    } else active(key)
                    replacement ?: return@intercept chain.proceed()
                    if (quoteSsid && !replacement.startsWith("\"") && replacement != "<unknown ssid>") "\"$replacement\"" else replacement
                }
            true
        } catch (_: Throwable) { false }
    }

    private fun reportHook(status: String, details: String) {
        try {
            val at = Class.forName("android.app.ActivityThread")
            val app = at.getDeclaredMethod("currentApplication").invoke(null) as? Context ?: return
            val extras = Bundle().apply {
                putString("status", status)
                putString("details", details)
            }
            app.contentResolver.call(Uri.parse("content://io.offline.devicemask.config"), "reportHook", targetPackage, extras)
        } catch (_: Throwable) { }
    }
}
