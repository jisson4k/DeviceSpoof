package com.devicespoof.module

import android.bluetooth.BluetoothAdapter
import android.content.ContentResolver
import android.location.Location
import android.location.LocationManager
import android.net.wifi.WifiInfo
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.telephony.ServiceState
import android.telephony.SubscriptionInfo
import android.telephony.TelephonyManager
import android.util.Log
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import java.lang.reflect.Executable
import java.net.NetworkInterface
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Executor
import java.util.function.Consumer

/**
 * 真正的 Hook 实现（基于 libxposed API 101）：
 * 把配置里的字段替换到目标应用的各个系统 API 返回值上。
 * 每一处 hook 都单独 try/catch，某个字段失败不影响其它字段。
 */
class HookEngine(
    private val api: XposedModule,
    private val fields: Map<String, String>,
    private val classLoader: ClassLoader
) {

    private fun log(msg: String) {
        try {
            api.log(Log.INFO, "DeviceSpoof", msg)
        } catch (_: Throwable) {
        }
    }

    private fun warn(msg: String, t: Throwable) {
        try {
            api.log(Log.WARN, "DeviceSpoof", "$msg: $t")
        } catch (_: Throwable) {
        }
    }

    fun install() {
        hookBuildFields()
        hookSystemProperties()
        hookSerial()
        hookAndroidId()
        hookTelephony()
        hookCarrierExtras()
        hookWifi()
        hookNetworkInterfaces()
        hookBluetooth()
        hookLocation()
        hookTimeZone()
        hookLocale()
    }

    // ------------------------------------------------------------------ Hook 工具

    private fun hookOne(exec: Executable, hooker: XposedInterface.Hooker) {
        try {
            api.hook(exec).intercept(hooker)
        } catch (t: Throwable) {
            warn("hook ${exec.declaringClass?.name}.${exec.name} failed", t)
        }
    }

    /** 在类及其父类中按方法名 Hook 所有同名方法 */
    private fun hookAllByName(cls: Class<*>, name: String, hooker: XposedInterface.Hooker) {
        var c: Class<*>? = cls
        while (c != null && c != Any::class.java) {
            for (m in c.declaredMethods) {
                if (m.name == name && !m.isSynthetic) {
                    hookOne(m, hooker)
                }
            }
            c = c.superclass
        }
    }

    private fun fixedHooker(value: String): XposedInterface.Hooker = object : XposedInterface.Hooker {
        override fun intercept(chain: XposedInterface.Chain): Any = value
    }

    // ------------------------------------------------------------------ Build

    /** 直接替换 android.os.Build 的静态字段 */
    private fun hookBuildFields() {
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
            val v = fields[key] ?: continue
            try {
                setStaticField(Build::class.java, fieldName, v)
            } catch (t: Throwable) {
                warn("set Build.$fieldName failed", t)
            }
        }
    }

    /** 修改静态字段：先尝试普通反射，失败再尝试通过字段所在类的 ClassLoader 重新查找 */
    private fun setStaticField(cls: Class<*>, fieldName: String, value: String) {
        val f = cls.getDeclaredField(fieldName)
        f.isAccessible = true
        f.set(null, value)
    }

    // ------------------------------------------------------------------ SystemProperties

    /** 很多应用/原生库通过 SystemProperties（getprop）读取设备信息，这里一并伪装 */
    private fun hookSystemProperties() {
        val props = HashMap<String, String>()
        fields["brand"]?.let {
            props["ro.product.brand"] = it
            props["ro.product.vendor.brand"] = it
            props["ro.product.system.brand"] = it
            props["ro.product.system_ext.brand"] = it
            props["ro.product.product.brand"] = it
            props["ro.product.odm.brand"] = it
        }
        fields["manufacturer"]?.let {
            props["ro.product.manufacturer"] = it
            props["ro.product.vendor.manufacturer"] = it
            props["ro.product.system.manufacturer"] = it
            props["ro.product.system_ext.manufacturer"] = it
            props["ro.product.product.manufacturer"] = it
            props["ro.product.odm.manufacturer"] = it
        }
        fields["model"]?.let {
            props["ro.product.model"] = it
            props["ro.product.vendor.model"] = it
            props["ro.product.system.model"] = it
            props["ro.product.system_ext.model"] = it
            props["ro.product.product.model"] = it
            props["ro.product.odm.model"] = it
        }
        fields["device"]?.let {
            props["ro.product.device"] = it
            props["ro.product.vendor.device"] = it
            props["ro.product.system.device"] = it
            props["ro.product.system_ext.device"] = it
            props["ro.product.product.device"] = it
            props["ro.product.odm.device"] = it
        }
        fields["product"]?.let {
            props["ro.product.name"] = it
            props["ro.product.vendor.name"] = it
            props["ro.product.system.name"] = it
            props["ro.product.system_ext.name"] = it
            props["ro.product.product.name"] = it
            props["ro.product.odm.name"] = it
        }
        fields["board"]?.let {
            props["ro.product.board"] = it
            props["ro.product.vendor.board"] = it
            props["ro.product.system.board"] = it
        }
        fields["hardware"]?.let {
            props["ro.hardware"] = it
            props["ro.boot.hardware"] = it
            props["ro.product.vendor.hardware"] = it
            props["ro.product.system.hardware"] = it
        }
        fields["display"]?.let { props["ro.build.display.id"] = it }
        fields["build_id"]?.let { props["ro.build.id"] = it }
        fields["bootloader"]?.let {
            props["ro.bootloader"] = it
            props["ro.boot.bootloader"] = it
        }
        fields["fingerprint"]?.let {
            props["ro.build.fingerprint"] = it
            props["ro.product.vendor.fingerprint"] = it
        }
        fields["serial"]?.let {
            props["ro.serialno"] = it
            props["ro.boot.serialno"] = it
        }
        fields["timezone"]?.let { props["persist.sys.timezone"] = it }
        if (props.isEmpty()) return

        val cls = try {
            Class.forName("android.os.SystemProperties", false, classLoader)
        } catch (t: Throwable) {
            Class.forName("android.os.SystemProperties")
        }
        val hooker = object : XposedInterface.Hooker {
            override fun intercept(chain: XposedInterface.Chain): Any? {
                val key = chain.getArg(0) as? String
                val v = if (key != null) props[key] else null
                return if (v != null) v else chain.proceed()
            }
        }
        for (m in cls.declaredMethods) {
            if (m.name == "get" && !m.isSynthetic) hookOne(m, hooker)
        }
    }

    // ------------------------------------------------------------------ Build.getSerial()

    private fun hookSerial() {
        val serial = fields["serial"] ?: return
        try {
            hookOne(Build::class.java.getDeclaredMethod("getSerial"), fixedHooker(serial))
        } catch (t: Throwable) {
            warn("Build.getSerial", t)
        }
    }

    // ------------------------------------------------------------------ Android ID

    private fun hookAndroidId() {
        val id = fields["android_id"] ?: return
        val hooker = object : XposedInterface.Hooker {
            override fun intercept(chain: XposedInterface.Chain): Any? {
                val name = chain.getArg(1) as? String
                return if (name == Settings.Secure.ANDROID_ID) id else chain.proceed()
            }
        }
        try {
            hookOne(
                Settings.Secure::class.java.getDeclaredMethod(
                    "getString", ContentResolver::class.java, String::class.java
                ),
                hooker
            )
        } catch (t: Throwable) {
            warn("Settings.Secure.getString", t)
        }
        try {
            // 隐藏方法 getStringForUser(ContentResolver, String, int)
            hookAllByName(Settings.Secure::class.java, "getStringForUser", hooker)
        } catch (t: Throwable) {
            warn("Settings.Secure.getStringForUser", t)
        }
    }

    // ------------------------------------------------------------------ TelephonyManager

    private fun hookTelephony() {
        val imei = fields["imei"]
        val imei2 = fields["imei2"]
        val meid = fields["meid"]

        val slotHooker = object : XposedInterface.Hooker {
            override fun intercept(chain: XposedInterface.Chain): Any? {
                val slot = chain.args.firstOrNull() as? Int
                val v = if (slot != null && slot >= 1 && imei2 != null) imei2 else imei
                return v ?: chain.proceed()
            }
        }
        if (imei != null || imei2 != null) {
            hookAllByName(TelephonyManager::class.java, "getDeviceId", slotHooker)
            hookAllByName(TelephonyManager::class.java, "getImei", slotHooker)
        }
        if (meid != null) {
            hookAllByName(TelephonyManager::class.java, "getMeid", fixedHooker(meid))
        }

        val simple = mapOf(
            "getSubscriberId" to fields["subscriber_id"],
            "getSimSerialNumber" to fields["sim_serial"],
            "getSimOperator" to fields["sim_operator"],
            "getSimOperatorName" to fields["sim_operator_name"],
            "getNetworkOperator" to fields["sim_operator"],
            "getNetworkOperatorName" to fields["sim_operator_name"],
            "getSimCountryIso" to fields["sim_country"],
            "getNetworkCountryIso" to fields["sim_country"],
            "getLine1Number" to fields["phone_number"],
            "getMsisdn" to fields["phone_number"]
        )
        for ((method, value) in simple) {
            if (value == null) continue
            hookAllByName(TelephonyManager::class.java, method, fixedHooker(value))
        }

        // 运营商 ID 名称（Android 10+ 常用）
        fields["sim_operator_name"]?.let { name ->
            hookAllByName(TelephonyManager::class.java, "getSimCarrierIdName", fixedHooker(name))
            hookAllByName(TelephonyManager::class.java, "getSimSpecificCarrierIdName", fixedHooker(name))
        }
    }

    // ------------------------------------------------------------------ 运营商（订阅信息 / 服务状态）

    /**
     * 很多应用（尤其 Android 10+）不只调 TelephonyManager 的 getter，而是通过：
     *  - SubscriptionManager.getActiveSubscriptionInfoList() -> SubscriptionInfo.getCarrierName()/getDisplayName()/getMcc()/getMnc()/getIsoCountryCode()
     *  - TelephonyManager.getServiceState() -> ServiceState.getOperatorAlphaLong()/getOperatorNumeric()
     *  - TelephonyManager.getSimCarrierIdName()
     * 读取运营商。这里一并拦截，避免只改 getSimOperator 却仍读到真实运营商。
     */
    private fun hookCarrierExtras() {
        val name = fields["sim_operator_name"]
        val code = fields["sim_operator"]
        val country = fields["sim_country"]

        try {
            if (name != null) {
                hookAllByName(SubscriptionInfo::class.java, "getCarrierName", fixedHooker(name))
                hookAllByName(SubscriptionInfo::class.java, "getDisplayName", fixedHooker(name))
            }
            if (country != null) {
                hookAllByName(SubscriptionInfo::class.java, "getIsoCountryCode", fixedHooker(country.lowercase()))
                // Device Info 等 APP 实际读取的是隐藏/旧接口 getCountryIso() 来决定国旗
                hookAllByName(SubscriptionInfo::class.java, "getCountryIso", fixedHooker(country.lowercase()))
            }
            if (code != null) {
                val mcc = code.take(3).toIntOrNull()
                val mnc = code.drop(3).toIntOrNull()
                if (mcc != null) {
                    val intHooker = object : XposedInterface.Hooker {
                        override fun intercept(chain: XposedInterface.Chain): Any = mcc
                    }
                    hookAllByName(SubscriptionInfo::class.java, "getMcc", intHooker)
                    hookAllByName(SubscriptionInfo::class.java, "getMccString", fixedHooker(code.take(3)))
                }
                if (mnc != null) {
                    val intHooker = object : XposedInterface.Hooker {
                        override fun intercept(chain: XposedInterface.Chain): Any = mnc
                    }
                    hookAllByName(SubscriptionInfo::class.java, "getMnc", intHooker)
                    hookAllByName(SubscriptionInfo::class.java, "getMncString", fixedHooker(code.drop(3)))
                }
            }
        } catch (t: Throwable) {
            warn("hook SubscriptionInfo failed", t)
        }

        try {
            if (name != null) {
                hookAllByName(ServiceState::class.java, "getOperatorAlphaLong", fixedHooker(name))
                hookAllByName(ServiceState::class.java, "getOperatorAlphaShort", fixedHooker(name))
            }
            if (code != null) {
                hookAllByName(ServiceState::class.java, "getOperatorNumeric", fixedHooker(code))
                val alphaHooker = object : XposedInterface.Hooker {
                    override fun intercept(chain: XposedInterface.Chain): Any? {
                        val orig = chain.proceed()
                        val arg = chain.args.firstOrNull() as? String
                        return when {
                            arg != null && name != null -> name
                            else -> orig
                        }
                    }
                }
                hookAllByName(ServiceState::class.java, "getOperatorAlpha", alphaHooker)
            }
        } catch (t: Throwable) {
            warn("hook ServiceState failed", t)
        }
    }

    // ------------------------------------------------------------------ WifiInfo

    private fun hookWifi() {
        fields["wifi_mac"]?.let { hookAllByName(WifiInfo::class.java, "getMacAddress", fixedHooker(it)) }
        fields["wifi_bssid"]?.let { hookAllByName(WifiInfo::class.java, "getBSSID", fixedHooker(it)) }
        fields["wifi_ssid"]?.let { ssid ->
            hookAllByName(WifiInfo::class.java, "getSSID", fixedHooker("\"$ssid\""))
        }
    }

    // ------------------------------------------------------------------ NetworkInterface（Wi-Fi MAC 的真实泄漏面）

    /**
     * 新版 Android 上 WifiInfo.getMacAddress() 往往返回 02:00:00:00:00:00，
     * 很多设备信息 APP 会改读 java.net.NetworkInterface.getHardwareAddress()（网卡真实 MAC）。
     * 对 wlan/eth 类接口返回配置的 Wi-Fi MAC；其它接口放行。
     */
    private fun hookNetworkInterfaces() {
        val macStr = fields["wifi_mac"] ?: return
        val macBytes = parseMac(macStr) ?: return
        try {
            val m = NetworkInterface::class.java.getDeclaredMethod("getHardwareAddress")
            hookOne(m, object : XposedInterface.Hooker {
                override fun intercept(chain: XposedInterface.Chain): Any? {
                    return try {
                        val self = chain.thisObject as? NetworkInterface
                        val name = self?.name?.lowercase().orEmpty()
                        if (name.startsWith("wlan") || name.startsWith("eth") || name.startsWith("swlan") ||
                            name.startsWith("ap") || name.startsWith("p2p")
                        ) macBytes.copyOf() else chain.proceed()
                    } catch (_: Throwable) {
                        chain.proceed()
                    }
                }
            })
        } catch (t: Throwable) {
            warn("hook NetworkInterface.getHardwareAddress failed", t)
        }
    }

    private fun parseMac(s: String): ByteArray? {
        val parts = s.trim().split(':', '-')
        if (parts.size != 6) return null
        val out = ByteArray(6)
        for (i in 0 until 6) {
            val v = parts[i].toIntOrNull(16) ?: return null
            if (v !in 0..255) return null
            out[i] = v.toByte()
        }
        return out
    }

    // ------------------------------------------------------------------ BluetoothAdapter

    private fun hookBluetooth() {
        val mac = fields["bt_mac"] ?: return
        try {
            hookAllByName(BluetoothAdapter::class.java, "getAddress", fixedHooker(mac))
        } catch (t: Throwable) {
            warn("BluetoothAdapter.getAddress", t)
        }
    }

    // ------------------------------------------------------------------ GPS 位置

    /**
     * GPS 伪装：只对勾选并填写了合法经纬度的目标应用生效。
     * - LocationManager.getLastKnownLocation(provider...) / getLastLocation(...) 返回构造好的 Location
     * - Location.getLatitude() / getLongitude() 返回目标坐标（兜底应用自己持有 Location 对象的场景）
     * 说明：仅影响 android.location 框架 API；Google Play 服务 FusedLocationProviderClient 的定位来自 GMS 进程，不在作用域内，无法拦截。
     */
    private fun hookLocation() {
        val lat = fields["gps_lat"]?.trim()?.toDoubleOrNull() ?: return
        val lon = fields["gps_lon"]?.trim()?.toDoubleOrNull() ?: return
        if (lat < -90.0 || lat > 90.0 || lon < -180.0 || lon > 180.0) return

        try {
            val latHooker = object : XposedInterface.Hooker {
                override fun intercept(chain: XposedInterface.Chain): Any = lat
            }
            val lonHooker = object : XposedInterface.Hooker {
                override fun intercept(chain: XposedInterface.Chain): Any = lon
            }
            hookOne(Location::class.java.getDeclaredMethod("getLatitude"), latHooker)
            hookOne(Location::class.java.getDeclaredMethod("getLongitude"), lonHooker)
        } catch (t: Throwable) {
            warn("hook Location.getLatitude/getLongitude failed", t)
        }

        try {
            val hooker = object : XposedInterface.Hooker {
                override fun intercept(chain: XposedInterface.Chain): Any {
                    val provider = chain.getArg(0) as? String ?: LocationManager.GPS_PROVIDER
                    return buildLocation(provider, lat, lon)
                }
            }
            var hooked = 0
            for (m in LocationManager::class.java.declaredMethods) {
                if ((m.name == "getLastKnownLocation" || m.name == "getLastLocation") && !m.isSynthetic) {
                    hookOne(m, hooker)
                    hooked++
                }
            }
            if (hooked == 0) warn("hook LocationManager.getLastKnownLocation found no method", Throwable("no method"))
        } catch (t: Throwable) {
            warn("hook LocationManager.getLastKnownLocation failed", t)
        }

        // getCurrentLocation（Android 11+ 推荐接口，异步回调 Consumer<Location>）
        try {
            val currentHooker = object : XposedInterface.Hooker {
                override fun intercept(chain: XposedInterface.Chain): Any? {
                    val args = chain.args
                    val provider = args.firstOrNull { it is String } as? String ?: LocationManager.GPS_PROVIDER
                    val executor = args.firstOrNull { it is Executor } as? Executor
                    val consumer = args.firstOrNull { it is Consumer<*> } as? Consumer<Location>
                    val loc = buildLocation(provider, lat, lon)
                    if (executor != null && consumer != null) {
                        try {
                            executor.execute { try { consumer.accept(loc) } catch (_: Throwable) {} }
                        } catch (_: Throwable) {
                        }
                    }
                    return null
                }
            }
            var n = 0
            for (m in LocationManager::class.java.declaredMethods) {
                if (m.name == "getCurrentLocation" && !m.isSynthetic) {
                    hookOne(m, currentHooker)
                    n++
                }
            }
            if (n == 0) warn("hook LocationManager.getCurrentLocation found no method", Throwable("no method"))
        } catch (t: Throwable) {
            warn("hook LocationManager.getCurrentLocation failed", t)
        }
    }

    /** 构造一个带目标坐标的 Location（provider 沿用调用方传入的 gps/network/passive/fused） */
    private fun buildLocation(provider: String, lat: Double, lon: Double): Location {
        val loc = try {
            Location(provider)
        } catch (t: Throwable) {
            Location(LocationManager.GPS_PROVIDER)
        }
        loc.latitude = lat
        loc.longitude = lon
        try {
            loc.accuracy = 15f
            loc.time = System.currentTimeMillis()
            loc.elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
        } catch (_: Throwable) {
        }
        return loc
    }

    // ------------------------------------------------------------------ TimeZone / Locale

    private fun hookTimeZone() {
        val tzId = fields["timezone"] ?: return
        try {
            val tz = TimeZone.getTimeZone(tzId)
            val hooker = object : XposedInterface.Hooker {
                override fun intercept(chain: XposedInterface.Chain): Any = tz
            }
            hookAllByName(TimeZone::class.java, "getDefault", hooker)
        } catch (t: Throwable) {
            warn("TimeZone.getDefault", t)
        }
    }

    private fun hookLocale() {
        val tag = fields["locale"] ?: return
        try {
            val locale = Locale.forLanguageTag(tag)
            val hooker = object : XposedInterface.Hooker {
                override fun intercept(chain: XposedInterface.Chain): Any = locale
            }
            hookAllByName(Locale::class.java, "getDefault", hooker)
        } catch (t: Throwable) {
            warn("Locale.getDefault", t)
        }
    }
}