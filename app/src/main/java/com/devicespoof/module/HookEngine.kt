package com.devicespoof.module

import android.bluetooth.BluetoothAdapter
import android.content.ContentResolver
import android.location.Location
import android.location.LocationManager
import android.net.wifi.WifiInfo
import android.os.Build
import android.os.SystemClock
import android.system.Os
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
    /** Current fields. System processes pass a live source that follows every Save (no reboot). */
    private val source: () -> Map<String, String>,
    private val classLoader: ClassLoader,
    /** System-wide mode: the phone process already serves carrier / tower data per SIM. */
    private val systemWide: Boolean = false
) {
    constructor(api: XposedModule, fields: Map<String, String>, classLoader: ClassLoader, systemWide: Boolean = false) :
        this(api, { fields }, classLoader, systemWide)

    private val fields: Map<String, String> get() = source()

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

    // ------------------------------------------------------------------ per-SIM values

    private val slot2Keys = mapOf(
        "sim_operator" to "sim2_operator",
        "sim_operator_name" to "sim2_operator_name",
        "sim_country" to "sim2_country",
        "subscriber_id" to "subscriber_id2",
        "sim_serial" to "sim_serial2",
        "phone_number" to "phone_number2"
    )

    /** Value of a SIM field for a slot (0-based); slot 2 falls back to SIM 1 so a real SIM never leaks. */
    private fun sim(slot: Int, key: String): String? {
        if (slot >= 1) {
            val k2 = slot2Keys[key]
            val v2 = if (k2 != null) fields[k2] else null
            if (!v2.isNullOrEmpty()) return v2
        }
        return fields[key]
    }

    private fun hasAnySim(key: String): Boolean = fields[key] != null || slot2Keys[key]?.let { fields[it] } != null

    /** subId -> slot index (0-based), 0 when unknown. */
    private fun slotOfSub(subId: Int): Int = try {
        val m = Class.forName("android.telephony.SubscriptionManager").getMethod("getSlotIndex", Int::class.javaPrimitiveType)
        (m.invoke(null, subId) as? Int)?.takeIf { it >= 0 } ?: 0
    } catch (_: Throwable) {
        0
    }

    /** Slot of a TelephonyManager instance (created with createForSubscriptionId or default). */
    private fun slotOfTm(tm: Any?): Int {
        if (tm == null) return 0
        return try {
            val m = tm.javaClass.getMethod("getSlotIndex")
            (m.invoke(tm) as? Int)?.takeIf { it >= 0 } ?: 0
        } catch (_: Throwable) {
            try {
                val f = findField(tm.javaClass, "mSubId")
                slotOfSub(f?.getInt(tm) ?: -1)
            } catch (_: Throwable) {
                0
            }
        }
    }

    /**
     * Field lookup cache (6.0.0, item C): the same class + name is resolved once per process. A miss is
     * remembered too, so a repeated lookup on a hot path never walks the class chain again.
     */
    private val fieldCache = java.util.concurrent.ConcurrentHashMap<String, java.lang.reflect.Field>()
    private val fieldMiss = java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap<String, Boolean>())

    private fun findField(cls: Class<*>, name: String): java.lang.reflect.Field? {
        val key = cls.name + '#' + name
        fieldCache[key]?.let { return it }
        if (key in fieldMiss) return null
        var c: Class<*>? = cls
        while (c != null && c != Any::class.java) {
            try {
                val f = c.getDeclaredField(name).apply { isAccessible = true }
                fieldCache[key] = f
                return f
            } catch (_: NoSuchFieldException) {
            }
            c = c.superclass
        }
        fieldMiss.add(key)
        return null
    }

    private fun setFieldIfPresent(obj: Any, name: String, value: Any?): Any? {
        val f = findField(obj.javaClass, name) ?: return NO_FIELD
        return try {
            val old = f.get(obj)
            when {
                f.type == Int::class.javaPrimitiveType -> f.setInt(obj, (value as? Number)?.toInt() ?: (value as? String)?.toIntOrNull() ?: return NO_FIELD)
                f.type == Long::class.javaPrimitiveType -> f.setLong(obj, (value as? Number)?.toLong() ?: (value as? String)?.toLongOrNull() ?: return NO_FIELD)
                f.type == String::class.java -> f.set(obj, value?.toString())
                CharSequence::class.java.isAssignableFrom(f.type) -> f.set(obj, value?.toString())
                else -> return NO_FIELD
            }
            old
        } catch (_: Throwable) {
            NO_FIELD
        }
    }

    private fun restoreField(obj: Any, name: String, old: Any?) {
        if (old === NO_FIELD) return
        val f = findField(obj.javaClass, name) ?: return
        try {
            f.set(obj, old)
        } catch (_: Throwable) {
        }
    }

    companion object {
        private val NO_FIELD = Any()
    }

    // ------------------------------------------------------------------ live status (what got installed)

    /** Group the hooks being installed now belong to (see [Status.GROUPS]). */
    private var group = "build"
    /** group -> [installed, failed] */
    val stats = LinkedHashMap<String, IntArray>()
    val errors = ArrayList<String>()

    private fun mark(ok: Boolean, what: String? = null) {
        val s = stats.getOrPut(group) { IntArray(2) }
        if (ok) s[0]++ else { s[1]++; if (what != null && errors.size < 12) errors.add("$group: $what") }
    }

    private inline fun inGroup(g: String, block: () -> Unit) {
        group = g
        try { block() } catch (t: Throwable) { mark(false, t.toString()) }
    }

    /**
     * Which field keys make a group worth installing (6.0.0, item C). A group with no value set is
     * skipped completely: no class lookups, no hook calls, no failed-hook noise in the status board.
     */
    private val groupKeys = mapOf(
        "build" to listOf(
            "brand", "manufacturer", "model", "device", "product", "board", "hardware",
            "display", "build_id", "bootloader", "fingerprint", "serial", "device_name", "user_agent"
        ),
        "hw" to listOf("soc_manufacturer", "soc_model", "gpu", "screen", "density", "ram_gb", "cpu_cores"),
        "ids" to listOf("android_id", "imei", "imei2", "meid", "eid", "serial"),
        "sim" to listOf(
            "sim_operator", "sim_operator_name", "sim_country", "subscriber_id", "sim_serial",
            "phone_number", "sim2_operator", "sim2_operator_name", "sim2_country",
            "subscriber_id2", "sim_serial2", "phone_number2", "eid"
        ),
        "towers" to listOf(
            "cell_tac", "cell_ci", "cell_pci", "cell_earfcn", "cell2_tac", "cell2_ci", "cell2_pci", "cell2_earfcn"
        ),
        "net" to listOf("wifi_mac", "wifi_bssid", "wifi_ssid", "bt_mac"),
        "location" to listOf("gps_lat", "gps_lon", "timezone", "locale")
    )

    /** True when at least one field of the group is set (cheap: one map read per key, no allocation). */
    private fun wanted(group: String): Boolean {
        val keys = groupKeys[group] ?: return true
        val f = fields
        for (k in keys) if (f[k] != null) return true
        return false
    }

    /** Hooks for an ordinary app process (and, in system-wide mode, Settings / System UI / dialer). */
    fun install() {
        if (wanted("build")) inGroup("build") {
            hookBuildFields()
            hookSystemProperties()
            hookSerial()
            hookDeviceName()
            hookUserAgent()
        }
        if (wanted("ids")) inGroup("ids") {
            hookAndroidId()
            hookEid()
        }
        if (wanted("sim")) inGroup("sim") {
            hookTelephony()
            hookCarrierExtras()
            hookCarrierBroadcast()
        }
        // In system-wide mode every tower already leaves the phone process rewritten per SIM
        if (!systemWide && wanted("towers")) inGroup("towers") { hookCells() }
        if (wanted("net")) inGroup("net") {
            hookWifi()
            hookNetworkInterfaces()
            hookBluetooth()
        }
        if (wanted("location")) inGroup("location") {
            hookLocation()
            hookTimeZone()
            hookLocale()
        }
        if (wanted("hw")) inGroup("hw") { hookHardware() }
        if (fields["_profile"] != null) inGroup("ids") { hookKeystore() }
        fields["_profile"]?.takeIf { it != "p0" }?.let { inGroup("ids") { hookProfileIsolation() } }
        if (fields["android_id"] != null) inGroup("ids") { hookAdAndDrmIds() }
    }

    /**
     * Advertising ID (read through the app's own Play services client) and the Widevine device ID
     * (MediaDrm "deviceUniqueId") follow the fake Android ID, so each profile has its own.
     */
    private fun hookAdAndDrmIds() {
        if (fields["android_id"] == null) return
        // Both IDs are derived from the fake Android ID on every call, so a saved profile change is
        // served at once (a captured value would keep the previous identity for the whole process).
        fun gaidNow(): String? = fields["android_id"]?.let { java.util.UUID.nameUUIDFromBytes(("gaid:" + it).toByteArray()).toString() }
        val gaidHooker = object : XposedInterface.Hooker {
            override fun intercept(chain: XposedInterface.Chain): Any? = gaidNow() ?: chain.proceed()
        }
        for (cn in listOf("com.google.android.gms.ads.identifier.AdvertisingIdClient\$Info", "com.google.android.ads.identifier.AdvertisingIdClient\$Info")) {
            try {
                val c = Class.forName(cn, false, classLoader)
                hookAllByName(c, "getId", gaidHooker)
            } catch (_: Throwable) {
            }
        }
        try {
            hookOne(android.media.MediaDrm::class.java.getDeclaredMethod("getPropertyByteArray", String::class.java), object : XposedInterface.Hooker {
                override fun intercept(chain: XposedInterface.Chain): Any? {
                    if (chain.getArg(0) as? String != "deviceUniqueId") return chain.proceed()
                    val aid = fields["android_id"] ?: return chain.proceed()
                    return java.security.MessageDigest.getInstance("SHA-256").digest(("drm:" + aid).toByteArray())
                }
            })
        } catch (t: Throwable) {
            warn("MediaDrm hook", t)
        }
    }

    // ------------------------------------------------------------------ sandbox: isolation for non-Main profiles

    /** Own clipboard (nothing in or out), no phone accounts, and public folders moved into the app's own
     *  Android/media dir, which the profile switch already swaps per profile. */
    private var localClip: android.content.ClipData? = null

    private fun hookProfileIsolation() {
        val cm = android.content.ClipboardManager::class.java
        hookAllByName(cm, "setPrimaryClip", object : XposedInterface.Hooker {
            override fun intercept(chain: XposedInterface.Chain): Any? { localClip = chain.getArg(0) as? android.content.ClipData; return null }
        })
        hookAllByName(cm, "getPrimaryClip", object : XposedInterface.Hooker { override fun intercept(chain: XposedInterface.Chain): Any? = localClip })
        hookAllByName(cm, "getPrimaryClipDescription", object : XposedInterface.Hooker { override fun intercept(chain: XposedInterface.Chain): Any? = localClip?.description })
        hookAllByName(cm, "hasPrimaryClip", object : XposedInterface.Hooker { override fun intercept(chain: XposedInterface.Chain): Any = localClip != null })
        hookAllByName(cm, "clearPrimaryClip", object : XposedInterface.Hooker { override fun intercept(chain: XposedInterface.Chain): Any? { localClip = null; return null } })
        val am = android.accounts.AccountManager::class.java
        val none = object : XposedInterface.Hooker { override fun intercept(chain: XposedInterface.Chain): Any = emptyArray<android.accounts.Account>() }
        for (n in listOf("getAccounts", "getAccountsByType", "getAccountsByTypeForPackage", "getAccountsAsUser")) hookAllByName(am, n, none)
        val pkgName = monitorPkg ?: return
        hookOne(android.os.Environment::class.java.getDeclaredMethod("getExternalStoragePublicDirectory", String::class.java), object : XposedInterface.Hooker {
            override fun intercept(chain: XposedInterface.Chain): Any? {
                val type = (chain.getArg(0) as? String)?.takeIf { it.isNotEmpty() } ?: return chain.proceed()
                return java.io.File("/storage/emulated/0/Android/media/$pkgName/$type").also { try { it.mkdirs() } catch (_: Throwable) {} }
            }
        })
    }

    // ------------------------------------------------------------------ sandbox: keystore per profile

    /**
     * Each sandbox profile of an app sees only its own Android Keystore keys: every alias the app
     * uses gets a per-profile prefix, and aliases() lists only that profile's keys. The first
     * profile ("p0", the app's original data) keeps the real aliases and never sees the others'.
     */
    private fun hookKeystore() {
        val prof = fields["_profile"]?.takeIf { it.isNotEmpty() } ?: return
        val mine = if (prof == "p0") "" else "mirage_${prof}_"
        fun android(ks: Any?): Boolean = try { (ks as? java.security.KeyStore)?.type == "AndroidKeyStore" } catch (_: Throwable) { false }
        fun wrap(a: String): String = if (mine.isEmpty() || a.startsWith(mine)) a else mine + a
        fun visible(a: String): Boolean = if (mine.isEmpty()) !a.startsWith("mirage_p") else a.startsWith(mine)
        fun unwrap(a: String): String = if (mine.isNotEmpty() && a.startsWith(mine)) a.substring(mine.length) else a
        val aliasFirst = setOf("getKey", "getCertificateChain", "getCertificate", "getCreationDate", "setKeyEntry",
            "setCertificateEntry", "deleteEntry", "containsAlias", "isKeyEntry", "isCertificateEntry", "getEntry", "setEntry", "entryInstanceOf")
        val ksc = java.security.KeyStore::class.java
        for (m in ksc.declaredMethods) {
            if (m.name !in aliasFirst || m.parameterTypes.isEmpty() || m.parameterTypes[0] != String::class.java) continue
            hookOne(m, object : XposedInterface.Hooker {
                override fun intercept(chain: XposedInterface.Chain): Any? {
                    if (!android(chain.thisObject) || mine.isEmpty()) return chain.proceed()
                    val a = chain.args.toTypedArray()
                    val alias = a[0] as? String ?: return chain.proceed()
                    a[0] = wrap(alias)
                    return chain.proceed(a)
                }
            })
        }
        try {
            hookOne(ksc.getDeclaredMethod("aliases"), object : XposedInterface.Hooker {
                override fun intercept(chain: XposedInterface.Chain): Any? {
                    val r = chain.proceed()
                    if (!android(chain.thisObject)) return r
                    val e = r as? java.util.Enumeration<*> ?: return r
                    val out = ArrayList<String>()
                    while (e.hasMoreElements()) { val s = e.nextElement() as? String ?: continue; if (visible(s)) out.add(unwrap(s)) }
                    return java.util.Collections.enumeration(out)
                }
            })
            hookOne(ksc.getDeclaredMethod("size"), object : XposedInterface.Hooker {
                override fun intercept(chain: XposedInterface.Chain): Any? {
                    if (!android(chain.thisObject)) return chain.proceed()
                    val ks = chain.thisObject as java.security.KeyStore
                    return try { java.util.Collections.list(ks.aliases()).size } catch (_: Throwable) { chain.proceed() }
                }
            })
            hookOne(ksc.getDeclaredMethod("getCertificateAlias", java.security.cert.Certificate::class.java), object : XposedInterface.Hooker {
                override fun intercept(chain: XposedInterface.Chain): Any? {
                    val r = chain.proceed()
                    if (!android(chain.thisObject)) return r
                    val s = r as? String ?: return r
                    return if (visible(s)) unwrap(s) else null
                }
            })
        } catch (t: Throwable) {
            warn("keystore aliases hook", t)
        }
        // Keys generated straight from a spec carry the alias in KeyGenParameterSpec
        if (mine.isNotEmpty()) try {
            val b = Class.forName("android.security.keystore.KeyGenParameterSpec\$Builder")
            for (c in b.declaredConstructors) {
                if (c.parameterTypes.isEmpty() || c.parameterTypes[0] != String::class.java) continue
                hookOne(c, object : XposedInterface.Hooker {
                    override fun intercept(chain: XposedInterface.Chain): Any? {
                        val a = chain.args.toTypedArray()
                        val alias = a[0] as? String ?: return chain.proceed()
                        a[0] = wrap(alias)
                        return chain.proceed(a)
                    }
                })
            }
        } catch (t: Throwable) {
            warn("KeyGenParameterSpec hook", t)
        }
    }

    // ------------------------------------------------------------------ Hook 工具

    /** Set by the app process (not system processes): every fake an app is served goes to the live monitor. */
    var monitorPkg: String? = null
    @Volatile private var fakeCache: Map<String, String>? = null
    @Volatile private var fakeFrom: Map<String, String>? = null

    /** fake value -> field key for the monitor, rebuilt when the config changes (never a stale map). */
    private fun fakeValues(): Map<String, String> {
        val f = fields
        val cached = fakeCache
        if (cached != null && fakeFrom === f) return cached
        val m = HashMap<String, String>()
        for ((k, v) in f) if (!k.startsWith("_") && v.length >= 2) m[v] = k
        fakeFrom = f
        fakeCache = m
        return m
    }

    /** Real values seen before faking (real -> field): an app served one of these is a leak in the monitor. */
    private val realValues = java.util.concurrent.ConcurrentHashMap<String, String>()

    /** 6.1.0: the live monitor is off unless the app's Live monitor screen is open (locks flag `_mon`). */
    private fun monitorWanted(): Boolean {
        if (monitorPkg == null) return false
        val on = try { fields["_mon"] == "1" } catch (_: Throwable) { false }
        if (!on && Monitor.running) Monitor.stop()
        return on
    }

    private fun watched(exec: Executable, inner: XposedInterface.Hooker): XposedInterface.Hooker {
        val pkg = (monitorPkg ?: return inner) + "#" + (fields["_profile"] ?: "")
        val where = "${exec.declaringClass?.simpleName}.${exec.name}"
        return object : XposedInterface.Hooker {
            override fun intercept(chain: XposedInterface.Chain): Any? {
                val r = inner.intercept(chain)
                if (!monitorWanted()) return r
                try {
                    val s = when (r) { is String -> r; is Number -> r.toString(); is CharSequence -> r.toString(); else -> null }
                    val key = if (s != null) fakeValues()[s] else null
                    if (key != null) Monitor.record(pkg, where, key, s!!)
                    else if (s != null) realValues[s]?.let { Monitor.record(pkg, where, "!$it", s) }
                } catch (_: Throwable) {
                }
                return r
            }
        }
    }

    /** Stable hook id ({group}|class#method/params). Hot reload replaces a handle by its id. */
    private fun idOf(exec: Executable): String =
        "$group|" + (exec.declaringClass?.name ?: "?") + '#' + exec.name + '/' + exec.parameterCount

    private fun hookOne(exec: Executable, hooker: XposedInterface.Hooker) {
        try {
            api.hook(exec).setId(idOf(exec)).intercept(watched(exec, hooker))
            mark(true)
        } catch (t: Throwable) {
            mark(false, "${exec.declaringClass?.simpleName}.${exec.name}")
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
            // Build.SERIAL is "unknown" for every app since Android 8: faking it is a tell, and "unknown" is no leak
            if (fieldName == "SERIAL" && (Build::class.java.getDeclaredField(fieldName).get(null) as? String) == Build.UNKNOWN) continue
            try {
                (Build::class.java.getDeclaredField(fieldName).get(null) as? String)?.let { if (it != v && it.length >= 2 && it != Build.UNKNOWN) realValues[it] = key }
                // The boot props module already fakes Build at zygote: only a still-real value counts as a failure
                if (Build::class.java.getDeclaredField(fieldName).get(null) as? String != v) setStaticField(Build::class.java, fieldName, v)
                mark(true)
            } catch (t: Throwable) {
                // BOARD is covered by the boot props module; HARDWARE must stay real (HALs read ro.hardware).
                // Some system processes (SystemUI, Settings) refuse even the Unsafe write for these two:
                // don't count them as a Model failure there.
                if (fieldName == "BOARD" || fieldName == "HARDWARE") mark(true)
                else mark(false, "Build.$fieldName")
                warn("set Build.$fieldName failed", t)
            }
        }
    }

    /** 修改静态字段：先尝试普通反射，失败再尝试通过字段所在类的 ClassLoader 重新查找 */
    private fun setStaticField(cls: Class<*>, fieldName: String, value: String) {
        val f = cls.getDeclaredField(fieldName)
        f.isAccessible = true
        try { f.set(null, value); return } catch (_: IllegalAccessException) {}
        // ART refuses writes to static final fields: clear FINAL in the Field's own access flags, then retry
        val af = java.lang.reflect.Field::class.java.getDeclaredField("accessFlags")
        af.isAccessible = true
        af.setInt(f, af.getInt(f) and java.lang.reflect.Modifier.FINAL.inv())
        try { f.set(null, value); return } catch (_: Throwable) {}
        // Some system processes still refuse reflective writes (Build.BOARD/HARDWARE in SystemUI etc).
        // Write straight into the static field slot with Unsafe, which ignores the FINAL flag.
        val u = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null)
        val uc = u.javaClass
        val base = uc.getMethod("staticFieldBase", java.lang.reflect.Field::class.java).invoke(u, f)
        val off = uc.getMethod("staticFieldOffset", java.lang.reflect.Field::class.java).invoke(u, f) as Long
        uc.getMethod("putObject", Any::class.java, Long::class.javaPrimitiveType, Any::class.java).invoke(u, base, off, value)
    }

    // ------------------------------------------------------------------ SystemProperties

    @Volatile private var propsCache: Map<String, String>? = null
    @Volatile private var propsFrom: Map<String, String>? = null

    /**
     * Props of the current field map. Rebuilt when the live config changes (a Save gives a new map),
     * so a value edited in the app reaches getprop without restarting the process.
     */
    private fun propsMap(): Map<String, String> {
        val f = fields
        val cached = propsCache
        if (cached != null && propsFrom === f) return cached
        val m = buildSystemProps()
        propsFrom = f
        propsCache = m
        return m
    }

    /** 很多应用/原生库通过 SystemProperties（getprop）读取设备信息，这里一并伪装 */
    private fun buildSystemProps(): HashMap<String, String> {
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
        // Hide root / unlocked bootloader from apps that read these props directly
        props["ro.build.tags"] = "release-keys"
        props["ro.build.type"] = "user"
        props["ro.debuggable"] = "0"
        props["ro.secure"] = "1"
        props["ro.boot.verifiedbootstate"] = "green"
        props["ro.boot.flash.locked"] = "1"
        props["ro.boot.veritymode"] = "enforcing"
        props["ro.boot.vbmeta.device_state"] = "locked"
        fields["fingerprint"]?.let { props["ro.bootimage.build.fingerprint"] = it }

        return props
    }

    /** SystemProperties.get(...) reads the live prop map (see [propsMap]). */
    private fun hookSystemProperties() {
        val cls = try {
            Class.forName("android.os.SystemProperties", false, classLoader)
        } catch (t: Throwable) {
            Class.forName("android.os.SystemProperties")
        }
        val hooker = object : XposedInterface.Hooker {
            override fun intercept(chain: XposedInterface.Chain): Any? {
                val key = chain.getArg(0) as? String
                val v = if (key != null) propsMap()[key] else null
                return if (v != null) v else chain.proceed()
            }
        }
        for (m in cls.declaredMethods) {
            if (m.name == "get" && !m.isSynthetic) hookOne(m, hooker)
        }
    }

    // ------------------------------------------------------------------ Build.getSerial()

    private fun hookSerial() {
        if (fields["serial"] == null) return
        try {
            hookOne(Build::class.java.getDeclaredMethod("getSerial"), object : XposedInterface.Hooker {
                override fun intercept(chain: XposedInterface.Chain): Any? = fields["serial"] ?: chain.proceed()
            })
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
                val slot = (chain.args.firstOrNull() as? Int) ?: slotOfTm(chain.thisObject)
                val v = if (slot >= 1 && imei2 != null) imei2 else imei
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
            "getSubscriberId" to "subscriber_id",
            "getSimSerialNumber" to "sim_serial",
            "getSimOperator" to "sim_operator",
            "getSimOperatorName" to "sim_operator_name",
            "getNetworkOperator" to "sim_operator",
            "getNetworkOperatorName" to "sim_operator_name",
            "getSimCountryIso" to "sim_country",
            "getNetworkCountryIso" to "sim_country",
            "getLine1Number" to "phone_number",
            "getMsisdn" to "phone_number",
            "getSimCarrierIdName" to "sim_operator_name",
            "getSimSpecificCarrierIdName" to "sim_operator_name"
        )
        for ((method, key) in simple) {
            if (!hasAnySim(key)) continue
            hookAllByName(TelephonyManager::class.java, method, object : XposedInterface.Hooker {
                override fun intercept(chain: XposedInterface.Chain): Any? {
                    // Hidden overloads take a subId (or slot for *CountryIso(int)) as the first int argument
                    val argInt = chain.args.firstOrNull() as? Int
                    val slot = when {
                        argInt == null -> slotOfTm(chain.thisObject)
                        method.endsWith("CountryIso") -> argInt.coerceAtLeast(0)
                        else -> slotOfSub(argInt)
                    }
                    var v = sim(slot, key) ?: return chain.proceed()
                    if (key == "sim_country") v = v.lowercase()
                    return v
                }
            })
        }
    }

    // ------------------------------------------------------------------ eSIM EID

    /** App side: EuiccManager.getEid and UiccCardInfo.getEid (only where a real EID exists). */
    private fun hookEid() {
        val eid = fields["eid"] ?: return
        val keepEmpty = object : XposedInterface.Hooker {
            override fun intercept(chain: XposedInterface.Chain): Any? {
                val res = chain.proceed()
                return if ((res as? String).isNullOrEmpty()) res else eid
            }
        }
        for (cls in listOf("android.telephony.euicc.EuiccManager", "android.telephony.UiccCardInfo")) {
            try {
                hookAllByName(Class.forName(cls), "getEid", keepEmpty)
            } catch (_: Throwable) {
            }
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

        fun subSlot(chain: XposedInterface.Chain): Int = try {
            (chain.thisObject as? SubscriptionInfo)?.simSlotIndex?.takeIf { it >= 0 } ?: 0
        } catch (_: Throwable) {
            0
        }
        fun slotHooker(key: String, transform: (String) -> Any = { it }) = object : XposedInterface.Hooker {
            override fun intercept(chain: XposedInterface.Chain): Any? {
                val v = sim(subSlot(chain), key) ?: return chain.proceed()
                return try { transform(v) } catch (_: Throwable) { chain.proceed() }
            }
        }
        try {
            if (hasAnySim("sim_serial")) hookAllByName(SubscriptionInfo::class.java, "getIccId", slotHooker("sim_serial"))
            if (hasAnySim("phone_number")) hookAllByName(SubscriptionInfo::class.java, "getNumber", slotHooker("phone_number"))
        } catch (t: Throwable) {
            warn("hook SubscriptionInfo iccid/number failed", t)
        }
        try {
            if (hasAnySim("sim_operator_name")) {
                hookAllByName(SubscriptionInfo::class.java, "getCarrierName", slotHooker("sim_operator_name"))
                hookAllByName(SubscriptionInfo::class.java, "getDisplayName", slotHooker("sim_operator_name"))
            }
            if (hasAnySim("sim_country")) {
                hookAllByName(SubscriptionInfo::class.java, "getIsoCountryCode", slotHooker("sim_country") { it.lowercase() })
                hookAllByName(SubscriptionInfo::class.java, "getCountryIso", slotHooker("sim_country") { it.lowercase() })
            }
            if (hasAnySim("sim_operator")) {
                // a non-numeric operator code must never throw: slotHooker would fall back to proceed()
                // and the app would read the real MCC/MNC
                hookAllByName(SubscriptionInfo::class.java, "getMcc", slotHooker("sim_operator") { it.take(3).toIntOrNull() ?: 0 })
                hookAllByName(SubscriptionInfo::class.java, "getMccString", slotHooker("sim_operator") { it.take(3) })
                hookAllByName(SubscriptionInfo::class.java, "getMnc", slotHooker("sim_operator") { it.drop(3).toIntOrNull() ?: 0 })
                hookAllByName(SubscriptionInfo::class.java, "getMncString", slotHooker("sim_operator") { it.drop(3) })
            }
        } catch (t: Throwable) {
            warn("hook SubscriptionInfo failed", t)
        }
        // System-wide: ServiceState already arrives per SIM from the phone process; a fixed SIM 1
        // value here would paint SIM 2 (eSIM) with SIM 1's carrier in the status bar.
        if (!systemWide) try {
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
        if (fields["wifi_mac"] != null) hookAllByName(WifiInfo::class.java, "getMacAddress", object : XposedInterface.Hooker {
            override fun intercept(chain: XposedInterface.Chain): Any? = fields["wifi_mac"] ?: chain.proceed()
        })
        if (fields["wifi_bssid"] != null) hookAllByName(WifiInfo::class.java, "getBSSID", object : XposedInterface.Hooker {
            override fun intercept(chain: XposedInterface.Chain): Any? = fields["wifi_bssid"] ?: chain.proceed()
        })
        if (fields["wifi_ssid"] != null) hookAllByName(WifiInfo::class.java, "getSSID", object : XposedInterface.Hooker {
            override fun intercept(chain: XposedInterface.Chain): Any? {
                val ssid = fields["wifi_ssid"] ?: return chain.proceed()
                return "\"$ssid\""
            }
        })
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
        if (fields["bt_mac"] == null) return
        try {
            hookAllByName(BluetoothAdapter::class.java, "getAddress", object : XposedInterface.Hooker {
                override fun intercept(chain: XposedInterface.Chain): Any? = fields["bt_mac"] ?: chain.proceed()
            })
        } catch (t: Throwable) {
            warn("BluetoothAdapter.getAddress", t)
        }
    }

    // ------------------------------------------------------------------ GPS 位置

    /** Current fake coordinates, or null when they are off / not valid. Read on every call (live Save). */
    private fun gpsNow(): Pair<Double, Double>? {
        val lat = fields["gps_lat"]?.trim()?.toDoubleOrNull() ?: return null
        val lon = fields["gps_lon"]?.trim()?.toDoubleOrNull() ?: return null
        if (lat < -90.0 || lat > 90.0 || lon < -180.0 || lon > 180.0) return null
        return lat to lon
    }

    /**
     * GPS 伪装：只对勾选并填写了合法经纬度的目标应用生效。
     * - LocationManager.getLastKnownLocation(provider...) / getLastLocation(...) 返回构造好的 Location
     * - Location.getLatitude() / getLongitude() 返回目标坐标（兜底应用自己持有 Location 对象的场景）
     * 说明：仅影响 android.location 框架 API；Google Play 服务 FusedLocationProviderClient 的定位来自 GMS 进程，不在作用域内，无法拦截。
     */
    private fun hookLocation() {
        if (gpsNow() == null) return

        try {
            val latHooker = object : XposedInterface.Hooker {
                override fun intercept(chain: XposedInterface.Chain): Any? = gpsNow()?.first ?: chain.proceed()
            }
            val lonHooker = object : XposedInterface.Hooker {
                override fun intercept(chain: XposedInterface.Chain): Any? = gpsNow()?.second ?: chain.proceed()
            }
            hookOne(Location::class.java.getDeclaredMethod("getLatitude"), latHooker)
            hookOne(Location::class.java.getDeclaredMethod("getLongitude"), lonHooker)
        } catch (t: Throwable) {
            warn("hook Location.getLatitude/getLongitude failed", t)
        }

        try {
            val hooker = object : XposedInterface.Hooker {
                override fun intercept(chain: XposedInterface.Chain): Any? {
                    val provider = chain.getArg(0) as? String ?: LocationManager.GPS_PROVIDER
                    val g = gpsNow() ?: return chain.proceed()
                    return buildLocation(provider, g.first, g.second)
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
                    val g = gpsNow() ?: return chain.proceed()
                    val loc = buildLocation(provider, g.first, g.second)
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

    /** TimeZone.getDefault() answers the current zone (the object is cached per zone id). */
    private fun hookTimeZone() {
        if (fields["timezone"] == null) return
        try {
            val hooker = object : XposedInterface.Hooker {
                override fun intercept(chain: XposedInterface.Chain): Any? {
                    val id = fields["timezone"] ?: return chain.proceed()
                    return tzCache(id)
                }
            }
            hookAllByName(TimeZone::class.java, "getDefault", hooker)
        } catch (t: Throwable) {
            warn("TimeZone.getDefault", t)
        }
    }

    @Volatile private var tzId: String? = null
    @Volatile private var tzCached: TimeZone? = null

    private fun tzCache(id: String): TimeZone {
        val c = tzCached
        if (c != null && tzId == id) return c
        val t = TimeZone.getTimeZone(id)
        tzId = id
        tzCached = t
        return t
    }

    /** Locale.getDefault() answers the current language tag (the object is cached per tag). */
    private fun hookLocale() {
        if (fields["locale"] == null) return
        try {
            val hooker = object : XposedInterface.Hooker {
                override fun intercept(chain: XposedInterface.Chain): Any? {
                    val tag = fields["locale"] ?: return chain.proceed()
                    return localeCache(tag)
                }
            }
            hookAllByName(Locale::class.java, "getDefault", hooker)
        } catch (t: Throwable) {
            warn("Locale.getDefault", t)
        }
    }

    @Volatile private var localeTag: String? = null
    @Volatile private var localeCached: Locale? = null

    private fun localeCache(tag: String): Locale {
        val c = localeCached
        if (c != null && localeTag == tag) return c
        val l = Locale.forLanguageTag(tag)
        localeTag = tag
        localeCached = l
        return l
    }

    // ------------------------------------------------------------------ cell towers

    private val mutatedCells = java.util.Collections.synchronizedMap(java.util.WeakHashMap<Any, Boolean>())

    private fun cellKey(slot: Int, k: String): String = if (slot >= 1) "cell2_$k" else "cell_$k"

    /** Tower values for a SIM slot (0-based). SIM 2 with nothing of its own follows SIM 1. */
    private fun cellBase(slot: Int): IntArray? {
        val tac = fields[cellKey(slot, "tac")]?.toIntOrNull()
        val ci = fields[cellKey(slot, "ci")]?.toLongOrNull()
        val pci = fields[cellKey(slot, "pci")]?.toIntOrNull()
        val op = if (slot >= 1) fields["sim2_operator"] else fields["sim_operator"]
        if (tac == null && ci == null && pci == null && op == null) {
            // SIM 2 with nothing of its own follows SIM 1, like every other SIM field (no real carrier leaks)
            return if (slot >= 1) cellBase(0) else null
        }
        return intArrayOf(tac ?: -1, (ci ?: -1L).toInt(), pci ?: -1, fields[cellKey(slot, "earfcn")]?.toIntOrNull() ?: -1)
    }

    private fun anyCells(): Boolean = cellBase(0) != null || cellBase(1) != null

    /** Fake MCC+MNC of each slot, used to recognise towers that are already rewritten. */
    private fun fakePlmn(slot: Int): String? = if (slot >= 1) (fields["sim2_operator"] ?: fields["sim_operator"]) else fields["sim_operator"]

    /**
     * Rewrite a CellIdentity in place so it belongs to SIM [slot]'s fake carrier. [index] spreads neighbours
     * over nearby cell ids / PCIs. Returns a restore action, or null when nothing changed.
     */
    private fun mutateIdentity(id: Any?, index: Int, keepForRestore: Boolean, slot: Int = 0): (() -> Unit)? {
        if (id == null) return null
        val base = cellBase(slot) ?: return null
        val code = fakePlmn(slot)
        val name = sim(slot, "sim_operator_name")
        val olds = ArrayList<Pair<String, Any?>>()
        fun put(f: String, v: Any?) {
            if (v == null) return
            val old = setFieldIfPresent(id, f, v)
            if (old !== NO_FIELD) olds.add(f to old)
        }
        val cls = id.javaClass.simpleName
        val hasMcc = try { findField(id.javaClass, "mMccStr")?.get(id) != null } catch (_: Throwable) { false }
        if (code != null && code.length >= 5 && (hasMcc || index == 0)) {
            put("mMccStr", code.take(3))
            put("mMncStr", code.drop(3))
        }
        if (name != null) {
            val hasAlpha = try { findField(id.javaClass, "mAlphaLong")?.get(id) != null } catch (_: Throwable) { false }
            if (hasAlpha || index == 0) {
                put("mAlphaLong", name)
                put("mAlphaShort", name)
            }
        }
        val tac = base[0]
        val ci = base[1]
        val pci = base[2]
        val chan = base[3]
        when {
            cls.contains("Lte") -> {
                if (tac >= 0) put("mTac", tac)
                if (ci >= 0) put("mCi", (ci + index * 3) and 0x0FFFFFFF)
                if (pci >= 0) put("mPci", (pci + index * 37) % 504)
                if (chan >= 0 && index == 0) put("mEarfcn", chan)
            }
            cls.contains("Nr") -> {
                if (tac >= 0) put("mTac", tac)
                if (ci >= 0) put("mNci", (ci.toLong() shl 8) + index * 3L)
                if (pci >= 0) put("mPci", (pci + index * 37) % 1008)
            }
            cls.contains("Wcdma") || cls.contains("Gsm") || cls.contains("Tdscdma") -> {
                if (tac >= 0) put("mLac", tac)
                if (ci >= 0) put("mCid", (ci + index * 3) and 0xFFFF)
            }
        }
        if (olds.isEmpty()) return null
        try {
            id.javaClass.getMethod("updateGlobalCellId").invoke(id)
        } catch (_: Throwable) {
            try {
                var c: Class<*>? = id.javaClass
                while (c != null) {
                    val m = c.declaredMethods.firstOrNull { it.name == "updateGlobalCellId" }
                    if (m != null) { m.isAccessible = true; m.invoke(id); break }
                    c = c.superclass
                }
            } catch (_: Throwable) {
            }
        }
        if (!keepForRestore) return {}
        return {
            for ((f, v) in olds) restoreField(id, f, v)
        }
    }

    private fun identityOf(cellInfo: Any?): Any? = try {
        cellInfo?.javaClass?.getMethod("getCellIdentity")?.invoke(cellInfo)
    } catch (_: Throwable) {
        null
    }

    private fun plmnOf(id: Any?): String? = try {
        if (id == null) null else {
            val mcc = findField(id.javaClass, "mMccStr")?.get(id) as? String
            val mnc = findField(id.javaClass, "mMncStr")?.get(id) as? String
            if (mcc.isNullOrEmpty() || mnc.isNullOrEmpty()) null else mcc + mnc
        }
    } catch (_: Throwable) {
        null
    }

    /** App side: rewrite the towers an app gets from getAllCellInfo / getCellLocation. */
    private fun hookCells() {
        if (!anyCells()) return
        val listHooker = object : XposedInterface.Hooker {
            override fun intercept(chain: XposedInterface.Chain): Any? {
                val res = chain.proceed()
                try {
                    val list = res as? List<*> ?: return res
                    val slot = slotOfTm(chain.thisObject)
                    list.forEachIndexed { i, info ->
                        val id = identityOf(info) ?: return@forEachIndexed
                        val p = plmnOf(id)
                        // already a fake tower (e.g. served by the phone process): leave it
                        if (p != null && (p == fakePlmn(0) || p == fakePlmn(1))) return@forEachIndexed
                        if (mutatedCells.put(id, true) == null) mutateIdentity(id, i, false, slot)
                    }
                } catch (_: Throwable) {
                }
                return res
            }
        }
        hookAllByName(TelephonyManager::class.java, "getAllCellInfo", listHooker)
        // Callback API (requestCellInfoUpdate): rewrite the list handed to the app's callback
        try {
            val cbCls = Class.forName("android.telephony.TelephonyManager\$CellInfoCallback")
            hookAllByName(cbCls, "onCellInfo", object : XposedInterface.Hooker {
                override fun intercept(chain: XposedInterface.Chain): Any? {
                    try {
                        (chain.args.firstOrNull() as? List<*>)?.forEachIndexed { i, info ->
                            val id = identityOf(info) ?: return@forEachIndexed
                            val p = plmnOf(id)
                            if (p != null && (p == fakePlmn(0) || p == fakePlmn(1))) return@forEachIndexed
                            if (mutatedCells.put(id, true) == null) mutateIdentity(id, i, false, 0)
                        }
                    } catch (_: Throwable) {
                    }
                    return chain.proceed()
                }
            })
        } catch (_: Throwable) {
        }
    }

    // ------------------------------------------------------------------ device name

    private fun hookDeviceName() {
        val name = fields["device_name"] ?: return
        val keys = setOf("device_name", "bluetooth_name")
        val hooker = object : XposedInterface.Hooker {
            override fun intercept(chain: XposedInterface.Chain): Any? {
                val k = chain.args.getOrNull(1) as? String
                return if (k != null && k in keys) name else chain.proceed()
            }
        }
        try {
            hookAllByName(Settings.Global::class.java, "getString", hooker)
            hookAllByName(Settings.Global::class.java, "getStringForUser", hooker)
            hookAllByName(Settings.Secure::class.java, "getStringForUser", object : XposedInterface.Hooker {
                override fun intercept(chain: XposedInterface.Chain): Any? {
                    val k = chain.args.getOrNull(1) as? String
                    return when (k) {
                        "bluetooth_name" -> name
                        Settings.Secure.ANDROID_ID -> fields["android_id"] ?: chain.proceed()
                        else -> chain.proceed()
                    }
                }
            })
            hookAllByName(BluetoothAdapter::class.java, "getName", fixedHooker(name))
        } catch (t: Throwable) {
            warn("hook device name failed", t)
        }
    }

    // ------------------------------------------------------------------ browser User-Agent

    private fun hookUserAgent() {
        if (fields["user_agent"] == null && fields["model"] == null) return
        // read on every call: a Saved UA / model applies without restarting the app
        fun ua(real: String?): String {
            val explicit = fields["user_agent"]
            if (explicit != null) return explicit
            val model = fields["model"]
            val release = fields["fingerprint"]?.let { Gen.releaseOf(it) }
            return Gen.patchUserAgent(real ?: "", release, model)
        }
        try {
            val ws = Class.forName("android.webkit.WebSettings")
            hookAllByName(ws, "getDefaultUserAgent", object : XposedInterface.Hooker {
                override fun intercept(chain: XposedInterface.Chain): Any? = ua(chain.proceed() as? String)
            })
        } catch (t: Throwable) {
            warn("hook WebSettings.getDefaultUserAgent failed", t)
        }
        try {
            val wv = Class.forName("android.webkit.WebView")
            hookOne(wv.getDeclaredMethod("getSettings"), object : XposedInterface.Hooker {
                override fun intercept(chain: XposedInterface.Chain): Any? {
                    val st = chain.proceed()
                    try {
                        val cur = st?.javaClass?.getMethod("getUserAgentString")?.invoke(st) as? String
                        val explicit = fields["user_agent"]
                        // explicit UA always wins; otherwise only a UA that is still the device default
                        // is rewritten (never a string the app set itself, and never twice)
                        val wanted = explicit != null || cur?.let { it.contains("; wv)") || it.contains("Build/") } == true
                        if (cur != null && wanted) {
                            val fake = ua(cur)
                            if (fake != cur) st.javaClass.getMethod("setUserAgentString", String::class.java).invoke(st, fake)
                        }
                    } catch (_: Throwable) {
                    }
                    return st
                }
            })
        } catch (t: Throwable) {
            warn("hook WebView.getSettings failed", t)
        }
        try {
            hookOne(System::class.java.getDeclaredMethod("getProperty", String::class.java), object : XposedInterface.Hooker {
                override fun intercept(chain: XposedInterface.Chain): Any? {
                    val res = chain.proceed()
                    if (chain.args.firstOrNull() != "http.agent") return res
                    val real = res as? String ?: return res
                    return ua(real.replace("(Linux; U; ", "(Linux; "))
                }
            })
        } catch (t: Throwable) {
            warn("hook http.agent failed", t)
        }
    }

    // ------------------------------------------------------------------ exact hardware (SoC, RAM, cores) + web fingerprint

    /** Build.SOC_MANUFACTURER / SOC_MODEL, RAM (ActivityManager.MemoryInfo), cores, and the WebView JS shim. */
    private fun hookHardware() {
        try {
            fields["soc_manufacturer"]?.let { setStaticField(Build::class.java, "SOC_MANUFACTURER", it) }
            fields["soc_model"]?.let { setStaticField(Build::class.java, "SOC_MODEL", it) }
        } catch (_: Throwable) {
        }
        fields["cpu_cores"]?.toIntOrNull()?.let { n ->
            try {
                hookOne(Runtime::class.java.getDeclaredMethod("availableProcessors"), object : XposedInterface.Hooker {
                    override fun intercept(chain: XposedInterface.Chain): Any = n
                })
            } catch (t: Throwable) { warn("hook availableProcessors", t) }
            try {
                hookOne(Os::class.java.getDeclaredMethod("sysconf", Int::class.javaPrimitiveType), object : XposedInterface.Hooker {
                    override fun intercept(chain: XposedInterface.Chain): Any? {
                        // _SC_NPROCESSORS_ONLN = 97, _SC_NPROCESSORS_CONF = 96
                        val name = chain.args.firstOrNull() as? Int
                        return if (name == 96 || name == 97) n.toLong() else chain.proceed()
                    }
                })
            } catch (_: Throwable) {}
        }
        fields["ram_gb"]?.toLongOrNull()?.let { gb ->
            val bytes = gb * 1024L * 1024L * 1024L
            try {
                hookAllByName(android.app.ActivityManager::class.java, "getMemoryInfo", object : XposedInterface.Hooker {
                    override fun intercept(chain: XposedInterface.Chain): Any? {
                        val res = chain.proceed()
                        try {
                            (chain.args.firstOrNull() as? android.app.ActivityManager.MemoryInfo)?.let { mi ->
                                val ratio = if (mi.totalMem > 0) mi.availMem.toDouble() / mi.totalMem else 0.4
                                mi.totalMem = bytes
                                mi.availMem = (bytes * ratio).toLong()
                            }
                        } catch (_: Throwable) {
                        }
                        return res
                    }
                })
            } catch (t: Throwable) { warn("hook getMemoryInfo", t) }
        }
        installWebFingerprint()
    }

    /**
     * Injects a document-start script into every WebView so the page's JS reads the fake device:
     * navigator.platform / userAgentData, deviceMemory, hardwareConcurrency, screen size + DPR,
     * touch points, and the WebGL vendor/renderer. In iPhone mode it reports a genuine Safari/Apple
     * surface (no userAgentData, Apple GPU). Covers fingerprinting even where only the UA is read.
     */
    private fun installWebFingerprint() {
        val js = buildFingerprintJs() ?: return
        val hookedClients = java.util.Collections.synchronizedSet(HashSet<Class<*>>())
        val pageHook = object : XposedInterface.Hooker {
            override fun intercept(chain: XposedInterface.Chain): Any? {
                val res = chain.proceed()
                try {
                    val wv = chain.args.firstOrNull() as? android.webkit.WebView
                    wv?.evaluateJavascript(js, null)
                } catch (_: Throwable) {
                }
                return res
            }
        }
        fun hookClientClass(cls: Class<*>) {
            if (!hookedClients.add(cls)) return
            for (m in cls.declaredMethods) {
                if ((m.name == "onPageStarted" || m.name == "onPageCommitVisible" || m.name == "onPageFinished") && !m.isSynthetic) hookOne(m, pageHook)
            }
        }
        try {
            hookClientClass(android.webkit.WebViewClient::class.java)
            // Apps override onPageStarted without calling super: hook each client class as it is set
            hookOne(android.webkit.WebView::class.java.getDeclaredMethod("setWebViewClient", android.webkit.WebViewClient::class.java), object : XposedInterface.Hooker {
                override fun intercept(chain: XposedInterface.Chain): Any? {
                    try {
                        var c: Class<*>? = chain.args.firstOrNull()?.javaClass
                        while (c != null && c != android.webkit.WebViewClient::class.java && c != Any::class.java) {
                            hookClientClass(c); c = c.superclass
                        }
                    } catch (_: Throwable) {
                    }
                    return chain.proceed()
                }
            })
        } catch (t: Throwable) {
            warn("hook WebView for fingerprint failed", t)
        }
    }

    private fun buildFingerprintJs(): String? {
        val isApple = fields["manufacturer"].equals("Apple", true) || fields["brand"].equals("Apple", true)
        val gpu = fields["gpu"]
        val screen = fields["screen"]?.split('x')?.mapNotNull { it.trim().toIntOrNull() }?.takeIf { it.size == 2 }
        val dpr = fields["density"]?.toDoubleOrNull()
        val mem = fields["ram_gb"]?.toIntOrNull()?.coerceAtMost(8)
        val cores = fields["cpu_cores"]?.toIntOrNull()
        if (gpu == null && screen == null && dpr == null && mem == null && cores == null && !isApple) return null
        val sb = StringBuilder("(function(){if(window.__mrg)return;window.__mrg=1;try{var D=function(o,p,v){try{Object.defineProperty(o,p,{get:function(){return v},configurable:true})}catch(e){}};")
        val vendor = if (isApple) "Apple Inc." else "Google Inc."
        if (gpu != null) {
            sb.append("var ov=\"$vendor\",orr=${jsStr(gpu)};function P(C){if(!C||!C.prototype)return;var g=C.prototype.getParameter;C.prototype.getParameter=function(p){if(p===37445)return ov;if(p===37446)return orr;if(p===7936)return ov;if(p===7937)return orr;return g.apply(this,arguments)}}P(window.WebGLRenderingContext);P(window.WebGL2RenderingContext);")
        }
        if (mem != null) sb.append("D(navigator,'deviceMemory',$mem);")
        if (cores != null) sb.append("D(navigator,'hardwareConcurrency',$cores);")
        if (screen != null) {
            // JS reads CSS pixels: device px / pixel ratio
            val r = dpr ?: 1.0
            val w = Math.round(screen[0] / r)
            val h = Math.round(screen[1] / r)
            sb.append("D(screen,'width',$w);D(screen,'height',$h);D(screen,'availWidth',$w);D(screen,'availHeight',$h);")
            if (dpr != null) sb.append("D(window,'devicePixelRatio',$dpr);")
        }
        if (isApple) {
            sb.append("D(navigator,'platform','iPhone');D(navigator,'vendor','Apple Computer, Inc.');D(navigator,'maxTouchPoints',5);try{delete navigator.userAgentData;}catch(e){}D(navigator,'userAgentData',undefined);try{delete navigator.connection;}catch(e){}")
        } else {
            sb.append("D(navigator,'maxTouchPoints',5);")
            fields["model"]?.let { sb.append("try{if(navigator.userAgentData){var g=navigator.userAgentData.getHighEntropyValues.bind(navigator.userAgentData);navigator.userAgentData.getHighEntropyValues=function(h){return g(h).then(function(v){v.model=${jsStr(it)};v.platform='Android';return v})}}}catch(e){}") }
        }
        sb.append("}catch(e){}})();")
        return sb.toString()
    }

    private fun jsStr(s: String): String = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

    // ------------------------------------------------------------------ status-bar carrier text (SPN / PLMN broadcast)

    private fun hookCarrierBroadcast() {
        if (!hasAnySim("sim_operator_name")) return
        val action = "android.telephony.action.SERVICE_PROVIDERS_UPDATED"
        val keys = setOf("plmn", "spn", "android.telephony.extra.PLMN", "android.telephony.extra.SPN", "android.telephony.extra.DATA_SPN")
        try {
            hookOne(android.content.Intent::class.java.getDeclaredMethod("getStringExtra", String::class.java), object : XposedInterface.Hooker {
                override fun intercept(chain: XposedInterface.Chain): Any? {
                    val res = chain.proceed()
                    val key = chain.args.firstOrNull() as? String ?: return res
                    if (key !in keys || res == null) return res
                    val intent = chain.thisObject as? android.content.Intent ?: return res
                    if (intent.action != action) return res
                    val slot = try { intent.getIntExtra("android.telephony.extra.SLOT_INDEX", intent.getIntExtra("slot", 0)) } catch (_: Throwable) { 0 }
                    return sim(slot, "sim_operator_name") ?: res
                }
            })
        } catch (t: Throwable) {
            warn("hook carrier broadcast failed", t)
        }
    }

    // ================================================================== real carrier per SIM (phone process)

    /** Slot of the ServiceState being written on this thread (its towers belong to it). */
    private val parcelSlot = ThreadLocal<Int?>()

    /** Slot of the last tower resolved on this thread; MCC-less neighbours follow it. */
    private val lastTowerSlot = ThreadLocal<Int?>()

    @Volatile private var plmnSnapshot: List<Pair<Int, Set<String>>> = emptyList()
    @Volatile private var plmnAt = 0L

    /** Real network + SIM MCC/MNC of every phone (logical slot), read from PhoneFactory, cached 5 s. */
    private fun realPlmns(): List<Pair<Int, Set<String>>> {
        val now = SystemClock.elapsedRealtime()
        if (now - plmnAt < 5000L && plmnSnapshot.isNotEmpty()) return plmnSnapshot
        plmnAt = now
        val out = ArrayList<Pair<Int, Set<String>>>()
        try {
            val pf = Class.forName("com.android.internal.telephony.PhoneFactory", false, classLoader)
            val phones = pf.getMethod("getPhones").invoke(null) as? Array<*>
            phones?.forEachIndexed { i, ph ->
                if (ph == null) return@forEachIndexed
                val id = try { ph.javaClass.getMethod("getPhoneId").invoke(ph) as Int } catch (_: Throwable) { i }
                val set = HashSet<String>()
                try { (ph.javaClass.getMethod("getServiceState").invoke(ph) as? ServiceState)?.operatorNumeric?.let { if (it.length >= 5) set.add(it) } } catch (_: Throwable) {}
                try { (ph.javaClass.getMethod("getOperatorNumeric").invoke(ph) as? String)?.let { if (it.length >= 5) set.add(it) } } catch (_: Throwable) {}
                out.add(id to set)
            }
        } catch (_: Throwable) {
        }
        if (out.isNotEmpty()) plmnSnapshot = out
        return plmnSnapshot
    }

    /** Slot whose real carrier is [plmn]; -1 when unknown or when both SIMs share that carrier. */
    private fun slotForPlmn(plmn: String?): Int = Gen.slotForPlmn(plmn, realPlmns())


    // ================================================================== data carve-out (todo 27a/27f)

    private val procNames = java.util.concurrent.ConcurrentHashMap<String, String>()

    /**
     * Process name of [pid], cached by pid + start time. A bare pid cache goes stale when a pid is
     * reused: an app could then be taken for system_server and kept real values (a leak), or the
     * other way round (mobile data would read the fake network).
     */
    private fun procName(pid: Int): String {
        val key = try {
            // field 22 of /proc/<pid>/stat is the start time; after the ')' it is index 19
            val st = java.io.File("/proc/$pid/stat").readText().substringAfterLast(')').trim().split(' ').getOrNull(19).orEmpty()
            "$pid:$st"
        } catch (_: Throwable) {
            "$pid:"
        }
        procNames[key]?.let { return it }
        val n = try { java.io.File("/proc/$pid/cmdline").readText().substringBefore('\u0000').trim() } catch (_: Throwable) { "" }
        if (procNames.size > 4096) procNames.clear()
        procNames[key] = n
        return n
    }

    /**
     * True when the binder caller is part of the data plumbing: system_server (ConnectivityService,
     * NetworkPolicy, data/APN policy), NetworkStack (validation probe, captive portal, DNS), or the
     * carrier config / APN provider. They read the REAL carrier, serving cell and country so mobile data
     * keeps working on the real SIM. Everyone else (apps, SystemUI, Settings, SIM toolkit, LPA, carrier
     * apps, and the phone's own outgoing notifications that feed TelephonyRegistry listeners) keeps the
     * fake towers phone-wide. With the data guard tripped (field _tw_apps), only real apps get fakes.
     */
    private fun dataCaller(): Boolean = try {
        val pid = android.os.Binder.getCallingPid()
        if (pid == android.os.Process.myPid()) {
            // outgoing notification from the phone process itself
            fields["_tw_apps"] == "1"
        } else {
            val uid = android.os.Binder.getCallingUid() % 100000
            Gen.isDataPlumbing(uid, procName(pid), fields["_tw_apps"] == "1")
        }
    } catch (_: Throwable) {
        false
    }

    // ================================================================== system-wide: phone process

    /**
     * Runs inside com.android.phone. Answers every app's binder calls with the fake values,
     * so apps that are NOT in the LSPosed scope (and *#06#) see them too. Internal telephony objects
     * are only changed while they are written to a Parcel, then restored, so the phone keeps working.
     */
    fun installPhoneServer() {
        group = "sim"
        fun imeiFor(slot: Int): String? {
            val imei2 = fields["imei2"]
            return if (slot >= 1 && imei2 != null) imei2 else fields["imei"]
        }

        fun hookServer(clsName: String, method: String, value: (args: List<Any?>) -> String?) {
            try {
                val cls = Class.forName(clsName, false, classLoader)
                hookAllByName(cls, method, object : XposedInterface.Hooker {
                    override fun intercept(chain: XposedInterface.Chain): Any? {
                        val v = try { value(chain.args) } catch (_: Throwable) { null }
                        return v ?: chain.proceed()
                    }
                })
            } catch (t: Throwable) {
                warn("server hook $clsName.$method unavailable", t)
            }
        }
        fun intArg(a: List<Any?>): Int? = a.firstOrNull() as? Int

        val pim = "com.android.phone.PhoneInterfaceManager"
        val psi = "com.android.internal.telephony.PhoneSubInfoController"
        run {
            hookServer(pim, "getImeiForSlot") { a -> imeiFor(intArg(a) ?: 0) }
            hookServer(pim, "getDeviceIdWithFeature") { _ -> imeiFor(0) }
            hookServer(pim, "getTypeAllocationCodeForSlot") { a -> imeiFor(intArg(a) ?: 0)?.take(8) }
            hookServer(psi, "getDeviceIdForPhone") { a -> imeiFor(intArg(a) ?: 0) }
            hookServer(psi, "getImeiForSubscriber") { a -> imeiFor(slotOfSub(intArg(a) ?: -1)) }
            hookServer(psi, "getDeviceId") { _ -> imeiFor(0) }
        }
        hookServer(pim, "getMeidForSlot") { _ -> fields["meid"] }
        // EID: EuiccController answers EuiccManager.getEid for every app (Settings, *#06#);
        // UiccCardInfo carries it in TelephonyManager.getUiccCardsInfo. Physical cards (no EID) stay empty.
        run {
            try {
                val ec = Class.forName("com.android.internal.telephony.euicc.EuiccController", false, classLoader)
                hookAllByName(ec, "getEid", object : XposedInterface.Hooker {
                    override fun intercept(chain: XposedInterface.Chain): Any? {
                        val res = chain.proceed()
                        val eid = fields["eid"] ?: return res
                        return if ((res as? String).isNullOrEmpty()) res else eid
                    }
                })
            } catch (t: Throwable) {
                warn("server hook EuiccController.getEid unavailable", t)
            }
            try {
                val uci = Class.forName("android.telephony.UiccCardInfo")
                hookOne(uci.getDeclaredMethod("writeToParcel", android.os.Parcel::class.java, Int::class.javaPrimitiveType), object : XposedInterface.Hooker {
                    override fun intercept(chain: XposedInterface.Chain): Any? {
                        val info = chain.thisObject ?: return chain.proceed()
                        val eid = fields["eid"] ?: return chain.proceed()
                        val f = findField(info.javaClass, "mEid") ?: return chain.proceed()
                        val old = try { f.get(info) as? String } catch (_: Throwable) { null }
                        if (old.isNullOrEmpty()) return chain.proceed()
                        try {
                            f.set(info, eid)
                            return chain.proceed()
                        } finally {
                            try { f.set(info, old) } catch (_: Throwable) {}
                        }
                    }
                })
            } catch (t: Throwable) {
                warn("hook UiccCardInfo.writeToParcel failed", t)
            }
        }
        hookServer(psi, "getSubscriberIdForSubscriber") { a -> sim(slotOfSub(intArg(a) ?: -1), "subscriber_id") }
        hookServer(psi, "getSubscriberIdWithFeature") { _ -> sim(0, "subscriber_id") }
        hookServer(psi, "getIccSerialForSubscriber") { a -> sim(slotOfSub(intArg(a) ?: -1), "sim_serial") }
        hookServer(psi, "getLine1NumberForSubscriber") { a -> sim(slotOfSub(intArg(a) ?: -1), "phone_number") }
        hookServer(psi, "getMsisdnForSubscriber") { a -> sim(slotOfSub(intArg(a) ?: -1), "phone_number") }
        hookServer(pim, "getNetworkCountryIsoForPhone") { a -> if (!dataCaller()) sim(intArg(a) ?: 0, "sim_country")?.lowercase() else null }

        // SubscriptionInfo leaving the phone process (status bar, Settings, every app)
        try {
            hookOne(SubscriptionInfo::class.java.getDeclaredMethod("writeToParcel", android.os.Parcel::class.java, Int::class.javaPrimitiveType), object : XposedInterface.Hooker {
                override fun intercept(chain: XposedInterface.Chain): Any? {
                    val si = chain.thisObject as? SubscriptionInfo ?: return chain.proceed()
                    // Data carve-out: the phone's own data stack (radio uid), NetworkStack and other
                    // system consumers must see the REAL carrier so APN match / roaming / validation
                    // work on the real SIM. Only apps and the status bar get the faked carrier.
                    if (dataCaller()) return chain.proceed()
                    val slot = try { si.simSlotIndex.coerceAtLeast(0) } catch (_: Throwable) { 0 }
                    val saved = ArrayList<Pair<String, Any?>>()
                    fun put(f: String, v: Any?) {
                        if (v == null) return
                        val old = setFieldIfPresent(si, f, v)
                        if (old !== NO_FIELD) saved.add(f to old)
                    }
                    val op = sim(slot, "sim_operator")
                    put("mCarrierName", sim(slot, "sim_operator_name"))
                    put("mDisplayName", sim(slot, "sim_operator_name"))
                    put("mIccId", sim(slot, "sim_serial"))
                    put("mNumber", sim(slot, "phone_number"))
                    put("mCountryIso", sim(slot, "sim_country")?.lowercase())
                    if (op != null && op.length >= 5) {
                        put("mMcc", op.take(3))
                        put("mMnc", op.drop(3))
                    }
                    try {
                        return chain.proceed()
                    } finally {
                        for ((f, v) in saved) restoreField(si, f, v)
                    }
                }
            })
        } catch (t: Throwable) {
            warn("hook SubscriptionInfo.writeToParcel failed", t)
        }

        // ServiceState leaving the phone process: operator name / numeric and the serving cell
        try {
            hookOne(ServiceState::class.java.getDeclaredMethod("writeToParcel", android.os.Parcel::class.java, Int::class.javaPrimitiveType), object : XposedInterface.Hooker {
                override fun intercept(chain: XposedInterface.Chain): Any? {
                    val ss = chain.thisObject as? ServiceState ?: return chain.proceed()
                    // Data carve-out (see SubscriptionInfo): keep the real registration for the phone's
                    // own data decisions and NetworkStack; only apps / status bar see the fake operator.
                    if (dataCaller()) return chain.proceed()
                    val restores = ArrayList<() -> Unit>()
                    val prevSlot = parcelSlot.get()
                    // neighbours without MCC/MNC follow the last tower of THIS list, never of an
                    // earlier parcel on the same (pooled) binder thread
                    val prevTower = lastTowerSlot.get()
                    lastTowerSlot.set(null)
                    try {
                        val realNum = try { ss.operatorNumeric } catch (_: Throwable) { null }
                        val slot = slotForPlmn(realNum).coerceAtLeast(0)
                        parcelSlot.set(slot)
                        val name = sim(slot, "sim_operator_name")
                        val code = fakePlmn(slot)
                        // out of service (no real operator): leave it empty instead of inventing coverage
                        if ((name != null || code != null) && !realNum.isNullOrEmpty()) {
                            val oL = ss.operatorAlphaLong
                            val oS = ss.operatorAlphaShort
                            val oN = ss.operatorNumeric
                            try {
                                ss.javaClass.getMethod("setOperatorName", String::class.java, String::class.java, String::class.java)
                                    .invoke(ss, name ?: oL, name ?: oS, code ?: oN)
                                restores.add {
                                    try {
                                        ss.javaClass.getMethod("setOperatorName", String::class.java, String::class.java, String::class.java)
                                            .invoke(ss, oL, oS, oN)
                                    } catch (_: Throwable) {
                                    }
                                }
                            } catch (_: Throwable) {
                            }
                        }
                        try {
                            val nris = ss.javaClass.getMethod("getNetworkRegistrationInfoList").invoke(ss) as? List<*>
                            nris?.forEach { nri ->
                                val id = try { nri?.javaClass?.getMethod("getCellIdentity")?.invoke(nri) } catch (_: Throwable) { null }
                                mutateIdentity(id, 0, true, slot)?.let { restores.add(it) }
                            }
                        } catch (_: Throwable) {
                        }
                        return chain.proceed()
                    } finally {
                        for (r in restores) try { r() } catch (_: Throwable) {}
                        parcelSlot.set(prevSlot)
                        lastTowerSlot.set(prevTower)
                    }
                }
            })
        } catch (t: Throwable) {
            warn("hook ServiceState.writeToParcel failed", t)
        }

        // Every CellIdentity leaving the phone process (getAllCellInfo, callbacks, listeners)
        run {
            for (n in listOf("CellIdentityLte", "CellIdentityNr", "CellIdentityWcdma", "CellIdentityGsm", "CellIdentityTdscdma")) {
                try {
                    val cls = Class.forName("android.telephony.$n")
                    val m = cls.getDeclaredMethod("writeToParcel", android.os.Parcel::class.java, Int::class.javaPrimitiveType)
                    hookOne(m, object : XposedInterface.Hooker {
                        override fun intercept(chain: XposedInterface.Chain): Any? {
                            val id = chain.thisObject ?: return chain.proceed()
                            // Data carve-out (see SubscriptionInfo): real towers for the data stack /
                            // NetworkStack; apps and the status bar still get the faked serving cell.
                            if (dataCaller()) return chain.proceed()
                            val seed = try { (findField(id.javaClass, if (n.contains("Nr")) "mNci" else if (n.contains("Lte")) "mCi" else "mCid")?.get(id) as? Number)?.toLong() ?: 0L } catch (_: Throwable) { 0L }
                            val index = (Math.floorMod(seed, 8L)).toInt()
                            // Which SIM is this tower for? Its real MCC/MNC tells (works for eSIM too:
                            // an eSIM is a normal subscription on its logical slot). Neighbours without
                            // MCC/MNC follow the last tower of the same list.
                            val inSs = parcelSlot.get()
                            val p = plmnOf(id)
                            val bySim = if (inSs == null) slotForPlmn(p) else -1
                            val slot = when {
                                inSs != null -> inSs
                                bySim >= 0 -> bySim
                                p == null -> lastTowerSlot.get() ?: 0
                                else -> 0
                            }
                            if (inSs == null && p != null) lastTowerSlot.set(slot)
                            val restore = mutateIdentity(id, index, true, slot)
                            try {
                                return chain.proceed()
                            } finally {
                                restore?.invoke()
                            }
                        }
                    })
                } catch (t: Throwable) {
                    warn("hook $n.writeToParcel failed", t)
                }
            }
        }
        log("phone-server hooks installed")
    }

    // ================================================================== system-wide: system_server

    /**
     * Runs inside system_server, so apps that are NOT in the LSPosed scope get the fakes too:
     * location (incl. Google Play services' fused location), Android ID / device name / Bluetooth
     * address from the Settings provider, and the Wi-Fi connection info.
     */
    fun installSystemServer() {
        inGroup("location") { installLocationServer() }
        inGroup("ids") { installSettingsServer() }
        inGroup("net") { installWifiServer() }
        log("system_server hooks installed")
    }

    private fun installLocationServer() {
        val rnd = java.util.Random()
        try {
            hookOne(Location::class.java.getDeclaredMethod("writeToParcel", android.os.Parcel::class.java, Int::class.javaPrimitiveType), object : XposedInterface.Hooker {
                override fun intercept(chain: XposedInterface.Chain): Any? {
                    val loc = chain.thisObject as? Location ?: return chain.proceed()
                    val lat = fields["gps_lat"]?.trim()?.toDoubleOrNull() ?: return chain.proceed()
                    val lon = fields["gps_lon"]?.trim()?.toDoubleOrNull() ?: return chain.proceed()
                    if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return chain.proceed()
                    val oLat = loc.latitude
                    val oLon = loc.longitude
                    try {
                        // ~±3 m drift so the fix looks alive
                        loc.latitude = lat + (rnd.nextGaussian() * 0.00002)
                        loc.longitude = lon + (rnd.nextGaussian() * 0.00002)
                        return chain.proceed()
                    } finally {
                        loc.latitude = oLat
                        loc.longitude = oLon
                    }
                }
            })
        } catch (t: Throwable) {
            warn("hook Location.writeToParcel failed", t)
        }
    }

    /** True when an app (uid >= 10000) or Settings / another system app (uid 1000, other process) is asking. */
    private fun remoteAppCaller(): Boolean = try {
        val uid = android.os.Binder.getCallingUid() % 100000
        val remote = android.os.Binder.getCallingPid() != android.os.Process.myPid()
        uid >= 10000 || (uid == 1000 && remote)
    } catch (_: Throwable) {
        false
    }

    /** Wi-Fi info may also leave as an outgoing callback (network callbacks to apps); only system helpers (1001-9999) stay real. */
    private fun wifiCallerOk(): Boolean = try {
        val local = android.os.Binder.getCallingPid() == android.os.Process.myPid()
        local || remoteAppCaller()
    } catch (_: Throwable) {
        false
    }

    /**
     * SettingsProvider runs inside system_server. Every Settings.Secure / Settings.Global read from any
     * app arrives at ContentProvider.Transport.call("GET_secure" / "GET_global", name). The answer
     * Bundle's "value" is replaced for android_id, bluetooth_address, bluetooth_name and device_name.
     */
    private fun installSettingsServer() {
        fun secureVal(name: String): String? = when (name) {
            Settings.Secure.ANDROID_ID -> fields["android_id"]
            "bluetooth_address" -> fields["bt_mac"]
            "bluetooth_name" -> fields["device_name"]
            else -> null
        }
        fun globalVal(name: String): String? = if (name == "device_name") fields["device_name"] else null
        try {
            val cls = Class.forName("android.content.ContentProvider\$Transport")
            hookAllByName(cls, "call", object : XposedInterface.Hooker {
                override fun intercept(chain: XposedInterface.Chain): Any? {
                    // Mirage live-status channel: answered here, the real provider is never asked
                    try {
                        val a = chain.args
                        val gi = a.indexOfFirst { it == "GET_global" }
                        val nm = if (gi >= 0) a.getOrNull(gi + 1) as? String else null
                        if (Status.isOurs(nm)) return Status.handle(nm!!)
                    } catch (_: Throwable) {
                    }
                    val res = chain.proceed()
                    try {
                        val args = chain.args
                        val mi = args.indexOfFirst { it is String && (it == "GET_secure" || it == "GET_global") }
                        if (mi < 0) return res
                        val name = args.getOrNull(mi + 1) as? String ?: return res
                        val fake = (if (args[mi] == "GET_secure") secureVal(name) else globalVal(name)) ?: return res
                        // Only answers to other processes change: system_server's own reads (Bluetooth
                        // service pushing the adapter name/address) stay real, so nothing real is rewritten.
                        if (!remoteAppCaller()) return res
                        if (name != "device_name" && name != "bluetooth_name" &&
                            android.os.Binder.getCallingUid() % 100000 < 10000) return res
                        val out = if (res is android.os.Bundle) android.os.Bundle(res) else android.os.Bundle()
                        out.putString("value", fake)
                        return out
                    } catch (_: Throwable) {
                        return res
                    }
                }
            })
        } catch (t: Throwable) {
            warn("hook Settings provider call failed", t)
        }
    }

    /**
     * Wi-Fi connection info leaving system_server (WifiManager.getConnectionInfo, network callbacks).
     * Fields the system already redacted for an app without permission stay redacted.
     */
    private fun installWifiServer() {
        val redactedMac = "02:00:00:00:00:00"
        try {
            hookOne(WifiInfo::class.java.getDeclaredMethod("writeToParcel", android.os.Parcel::class.java, Int::class.javaPrimitiveType), object : XposedInterface.Hooker {
                override fun intercept(chain: XposedInterface.Chain): Any? {
                    val wi = chain.thisObject ?: return chain.proceed()
                    val mac = fields["wifi_mac"]
                    val bssid = fields["wifi_bssid"]
                    val ssid = fields["wifi_ssid"]
                    if (mac == null && bssid == null && ssid == null) return chain.proceed()
                    if (!wifiCallerOk()) return chain.proceed()
                    val saved = ArrayList<Pair<String, Any?>>()
                    try {
                        val curMac = findField(wi.javaClass, "mMacAddress")?.get(wi) as? String
                        if (mac != null && curMac != null && curMac != redactedMac) {
                            setFieldIfPresent(wi, "mMacAddress", mac).let { if (it !== NO_FIELD) saved.add("mMacAddress" to it) }
                        }
                        val curBssid = findField(wi.javaClass, "mBSSID")?.get(wi) as? String
                        val connected = curBssid != null && curBssid != redactedMac
                        if (bssid != null && connected) {
                            setFieldIfPresent(wi, "mBSSID", bssid).let { if (it !== NO_FIELD) saved.add("mBSSID" to it) }
                        }
                        if (ssid != null && connected) {
                            val f = findField(wi.javaClass, "mWifiSsid")
                            val fake = makeWifiSsid(ssid)
                            if (f != null && fake != null) {
                                val old = f.get(wi)
                                f.set(wi, fake)
                                saved.add("mWifiSsid" to old)
                            }
                        }
                        return chain.proceed()
                    } finally {
                        for ((n, v) in saved) {
                            try { findField(wi.javaClass, n)?.set(wi, v) } catch (_: Throwable) {}
                        }
                    }
                }
            })
        } catch (t: Throwable) {
            warn("hook WifiInfo.writeToParcel failed", t)
        }
    }

    private fun makeWifiSsid(text: String): Any? {
        val cls = try { Class.forName("android.net.wifi.WifiSsid") } catch (_: Throwable) { return null }
        val bytes = text.toByteArray(Charsets.UTF_8)
        return try {
            cls.getMethod("fromBytes", ByteArray::class.java).invoke(null, bytes)
        } catch (_: Throwable) {
            try {
                cls.getMethod("createFromAsciiEncoded", String::class.java).invoke(null, text)
            } catch (_: Throwable) {
                null
            }
        }
    }
}
