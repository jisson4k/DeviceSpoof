package com.devicespoof.module

import android.net.wifi.WifiInfo
import android.os.Build
import android.provider.Settings
import android.telephony.TelephonyManager
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import java.util.Locale
import java.util.TimeZone

/**
 * 真正的 Hook 实现：把配置里的字段替换到目标应用的各个系统 API 返回值上。
 * 每一处 hook 都单独 try/catch，某个字段失败不影响其它字段。
 */
object HookEngine {

    private const val TAG = "DeviceSpoof"

    private fun log(msg: String) {
        try {
            XposedBridge.log("$TAG: $msg")
        } catch (_: Throwable) {
        }
    }

    fun apply(lpparam: XC_LoadPackage.LoadPackageParam, f: Map<String, String>) {
        hookBuildFields(f)
        try {
            hookSystemProperties(lpparam.classLoader, f)
        } catch (t: Throwable) {
            log("SystemProperties: $t")
        }
        hookSerial(f)
        hookAndroidId(f)
        hookTelephony(f)
        hookWifi(f)
        hookBluetooth(lpparam.classLoader, f)
        hookTimeZone(f)
        hookLocale(f)
    }

    /** 直接替换 android.os.Build 的静态字段 */
    private fun hookBuildFields(f: Map<String, String>) {
        val map = mapOf(
            "brand" to "BRAND",
            "manufacturer" to "MANUFACTURER",
            "model" to "MODEL",
            "device" to "DEVICE",
            "product" to "PRODUCT",
            "board" to "BOARD",
            "hardware" to "HARDWARE",
            "display" to "DISPLAY",
            "build_id" to "ID",
            "bootloader" to "BOOTLOADER",
            "fingerprint" to "FINGERPRINT",
            "serial" to "SERIAL"
        )
        for ((key, fieldName) in map) {
            val v = f[key] ?: continue
            try {
                XposedHelpers.setStaticObjectField(Build::class.java, fieldName, v)
            } catch (t: Throwable) {
                log("set Build.$fieldName failed: $t")
            }
        }
    }

    /** 很多应用/原生库通过 SystemProperties（getprop）读取设备信息，这里一并伪装 */
    private fun hookSystemProperties(cl: ClassLoader, f: Map<String, String>) {
        val props = HashMap<String, String>()
        f["brand"]?.let {
            props["ro.product.brand"] = it
            props["ro.product.vendor.brand"] = it
            props["ro.product.system.brand"] = it
        }
        f["manufacturer"]?.let {
            props["ro.product.manufacturer"] = it
            props["ro.product.vendor.manufacturer"] = it
        }
        f["model"]?.let {
            props["ro.product.model"] = it
            props["ro.product.vendor.model"] = it
            props["ro.product.system.model"] = it
        }
        f["device"]?.let {
            props["ro.product.device"] = it
            props["ro.product.vendor.device"] = it
        }
        f["product"]?.let {
            props["ro.product.name"] = it
            props["ro.product.vendor.name"] = it
        }
        f["board"]?.let { props["ro.product.board"] = it }
        f["hardware"]?.let {
            props["ro.hardware"] = it
            props["ro.boot.hardware"] = it
        }
        f["display"]?.let { props["ro.build.display.id"] = it }
        f["build_id"]?.let { props["ro.build.id"] = it }
        f["bootloader"]?.let {
            props["ro.bootloader"] = it
            props["ro.boot.bootloader"] = it
        }
        f["fingerprint"]?.let { props["ro.build.fingerprint"] = it }
        f["serial"]?.let {
            props["ro.serialno"] = it
            props["ro.boot.serialno"] = it
        }
        f["timezone"]?.let { props["persist.sys.timezone"] = it }
        if (props.isEmpty()) return

        val cls = XposedHelpers.findClassIfExists("android.os.SystemProperties", cl) ?: return
        val hook = object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                val key = param.args.getOrNull(0) as? String ?: return
                val v = props[key] ?: return
                param.result = v
            }
        }
        try {
            XposedBridge.hookAllMethods(cls, "get", hook)
        } catch (t: Throwable) {
            log("SystemProperties hook failed: $t")
        }
    }

    /** Build.getSerial() */
    private fun hookSerial(f: Map<String, String>) {
        val serial = f["serial"] ?: return
        try {
            XposedHelpers.findAndHookMethod(
                Build::class.java, "getSerial",
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        param.result = serial
                    }
                }
            )
        } catch (t: Throwable) {
            log("Build.getSerial: $t")
        }
    }

    /** Settings.Secure.ANDROID_ID */
    private fun hookAndroidId(f: Map<String, String>) {
        val id = f["android_id"] ?: return
        val hook = object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                val name = param.args.getOrNull(1) as? String ?: return
                if (name == Settings.Secure.ANDROID_ID) {
                    param.result = id
                }
            }
        }
        try {
            XposedHelpers.findAndHookMethod(
                Settings.Secure::class.java, "getString",
                android.content.ContentResolver::class.java, String::class.java, hook
            )
        } catch (t: Throwable) {
            log("Settings.Secure.getString: $t")
        }
        try {
            // 隐藏方法 getStringForUser(ContentResolver, String, int)
            val secureCls = XposedHelpers.findClass(
                "android.provider.Settings\$Secure", Settings.Secure::class.java.classLoader
            )
            XposedBridge.hookAllMethods(secureCls, "getStringForUser", hook)
        } catch (t: Throwable) {
            log("Settings.Secure.getStringForUser: $t")
        }
    }

    /** TelephonyManager：IMEI / IMSI / SIM 卡与运营商信息 */
    private fun hookTelephony(f: Map<String, String>) {
        val imei = f["imei"]
        val imei2 = f["imei2"]
        val meid = f["meid"]

        val slotHook = object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                val slot = param.args.getOrNull(0) as? Int
                val v = if (slot != null && slot >= 1 && imei2 != null) imei2 else imei
                if (v != null) param.result = v
            }
        }
        if (imei != null || imei2 != null) {
            for (name in listOf("getDeviceId", "getImei")) {
                try {
                    XposedBridge.hookAllMethods(TelephonyManager::class.java, name, slotHook)
                } catch (t: Throwable) {
                    log("TelephonyManager.$name: $t")
                }
            }
        }
        if (meid != null) {
            try {
                XposedBridge.hookAllMethods(
                    TelephonyManager::class.java, "getMeid",
                    object : XC_MethodHook() {
                        override fun beforeHookedMethod(param: MethodHookParam) {
                            param.result = meid
                        }
                    }
                )
            } catch (t: Throwable) {
                log("TelephonyManager.getMeid: $t")
            }
        }

        val simple = mapOf(
            "getSubscriberId" to f["subscriber_id"],
            "getSimSerialNumber" to f["sim_serial"],
            "getSimOperator" to f["sim_operator"],
            "getSimOperatorName" to f["sim_operator_name"],
            "getNetworkOperator" to f["sim_operator"],
            "getNetworkOperatorName" to f["sim_operator_name"],
            "getSimCountryIso" to f["sim_country"],
            "getNetworkCountryIso" to f["sim_country"],
            "getLine1Number" to f["phone_number"],
            "getMsisdn" to f["phone_number"]
        )
        for ((method, value) in simple) {
            if (value == null) continue
            try {
                XposedBridge.hookAllMethods(
                    TelephonyManager::class.java, method,
                    object : XC_MethodHook() {
                        override fun beforeHookedMethod(param: MethodHookParam) {
                            param.result = value
                        }
                    }
                )
            } catch (t: Throwable) {
                log("TelephonyManager.$method: $t")
            }
        }
    }

    private fun fixedStringHook(value: String): XC_MethodHook = object : XC_MethodHook() {
        override fun beforeHookedMethod(param: MethodHookParam) {
            param.result = value
        }
    }

    /** WifiInfo：MAC / BSSID / SSID */
    private fun hookWifi(f: Map<String, String>) {
        f["wifi_mac"]?.let {
            try {
                XposedBridge.hookAllMethods(WifiInfo::class.java, "getMacAddress", fixedStringHook(it))
            } catch (t: Throwable) {
                log("WifiInfo.getMacAddress: $t")
            }
        }
        f["wifi_bssid"]?.let {
            try {
                XposedBridge.hookAllMethods(WifiInfo::class.java, "getBSSID", fixedStringHook(it))
            } catch (t: Throwable) {
                log("WifiInfo.getBSSID: $t")
            }
        }
        f["wifi_ssid"]?.let { ssid ->
            try {
                XposedBridge.hookAllMethods(
                    WifiInfo::class.java, "getSSID", fixedStringHook("\"$ssid\"")
                )
            } catch (t: Throwable) {
                log("WifiInfo.getSSID: $t")
            }
        }
    }

    /** BluetoothAdapter.getAddress() */
    private fun hookBluetooth(cl: ClassLoader, f: Map<String, String>) {
        val mac = f["bt_mac"] ?: return
        try {
            val cls = XposedHelpers.findClassIfExists("android.bluetooth.BluetoothAdapter", cl) ?: return
            XposedBridge.hookAllMethods(cls, "getAddress", fixedStringHook(mac))
        } catch (t: Throwable) {
            log("BluetoothAdapter.getAddress: $t")
        }
    }

    /** TimeZone.getDefault() */
    private fun hookTimeZone(f: Map<String, String>) {
        val tzId = f["timezone"] ?: return
        try {
            val tz = TimeZone.getTimeZone(tzId)
            XposedBridge.hookAllMethods(
                TimeZone::class.java, "getDefault",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        param.result = tz
                    }
                }
            )
        } catch (t: Throwable) {
            log("TimeZone.getDefault: $t")
        }
    }

    /** Locale.getDefault() */
    private fun hookLocale(f: Map<String, String>) {
        val tag = f["locale"] ?: return
        try {
            val locale = Locale.forLanguageTag(tag)
            XposedBridge.hookAllMethods(
                Locale::class.java, "getDefault",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        param.result = locale
                    }
                }
            )
        } catch (t: Throwable) {
            log("Locale.getDefault: $t")
        }
    }
}