package com.devicespoof.module

import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import android.util.Log
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicBoolean

/**
 * LSPosed 现代 API（libxposed API 101）模块入口。
 *
 * 配置读取通道：
 *  1. getRemotePreferences("devicespoof")：模块 App 进程通过 libxposed service 写入框架的
 *     远程偏好仓库，LSPosed 直接同步给目标进程，不受 SELinux / 包可见性限制（主通道）。
 *  2. 如果远程偏好还是空的，挂 ContextWrapper.attachBaseContext，用 ContentResolver 调模块
 *     导出的 ConfigProvider 作为兜底。
 *
 * 所有日志打到 LSPosed 日志，标签 "DeviceSpoof"，方便排查。
 *
 * 1.5.0（5.5.0）起，除 Build 静态字段和 Keystore 别名键以外，被 Hook 的进程都通过
 * [LiveSource] 读取实时配置：保存后新建的 Hook 组与动态取值（SIM、运营商、基站、GPS、语言、
 * 时区、MAC、Android ID 派生值、getprop）立即生效，不必重启进程；Build.* 静态字段与
 * 沙箱数据切换仍需重启目标应用。
 */
class ModuleMain : XposedModule() {

    companion object {
        private const val TAG = "Mirage"
        private const val PHONE_PKG = "com.android.phone"
        private val fallbackInstalled = AtomicBoolean(false)
        /** Packages this process has already hooked, so a hot reload never installs a second set. */
        private val installedFor = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    }

    override fun onModuleLoaded(param: XposedModuleInterface.ModuleLoadedParam) {
        log(
            Log.INFO, TAG,
            "module loaded: process=${param.processName}, api=${getApiVersion()}, " +
                "framework=${getFrameworkName()} ${getFrameworkVersion()}"
        )
    }

    /**
     * System Framework in scope: in system-wide mode serve location, Android ID / device name and
     * Wi-Fi info to every app from system_server, so apps need no tick in LSPosed.
     */
    override fun onSystemServerStarting(param: XposedModuleInterface.SystemServerStartingParam) {
        try {
            // Hooks are always installed and read the config live: turning system-wide on/off or
            // changing any value applies on Save, no reboot.
            val eng = HookEngine(this, liveSystemFields(), param.classLoader, systemWide = true)
            eng.installSystemServer()
            Status.store(Status.beatJson("android", "system", eng.stats, eng.errors, 0))
            log(Log.INFO, TAG, "system_server: live system-wide hooks installed")
        } catch (t: Throwable) {
            log(Log.ERROR, TAG, "onSystemServerStarting error", t)
        }
    }

    /**
     * Hot reload (6.0.0, item B.3): a Save in the Mirage app hot-reloads every stale target.
     * The hookers read the config live ([LiveSource]), so the old handles remain correct: Mirage
     * supports the reload and keeps them instead of the default "unhook everything" behaviour.
     */
    override fun onHotReloading(param: XposedModuleInterface.HotReloadingParam): Boolean {
        log(Log.INFO, TAG, "hot reload: releasing config caches")
        liveCheckedAt = 0L
        liveBlob = null
        return true
    }

    override fun onHotReloaded(param: XposedModuleInterface.HotReloadedParam) {
        val kept = try { param.oldHookHandles.size } catch (_: Throwable) { 0 }
        liveCheckedAt = 0L
        liveBlob = null
        log(Log.INFO, TAG, "hot reloaded: $kept live hooks kept")
    }

    // ------------------------------------------------------------------ live config (every hooked process)

    /**
     * A field source that follows the config: re-reads the LSPosed remote prefs when they change
     * (listener) and at most every [window] ms as a fallback. [fetch] returns a change key and the
     * field map for that key, so a Save reaches the running hooks without restarting the process.
     */
    private class LiveSource(
        private val window: Long,
        private val fetch: () -> Pair<String, Map<String, String>>
    ) : () -> Map<String, String> {
        @Volatile private var at = 0L
        @Volatile private var key: String? = null
        @Volatile private var value: Map<String, String> = emptyMap()

        fun invalidate() {
            at = 0L
        }

        override fun invoke(): Map<String, String> {
            val now = android.os.SystemClock.elapsedRealtime()
            if (now - at < window) return value
            at = now
            val pair = try {
                fetch()
            } catch (_: Throwable) {
                return value
            }
            val k = pair.first
            if (k != key) {
                key = k
                value = pair.second
            }
            return value
        }
    }

    /**
     * Live fields for one process. [requireSystemWide] = the phone-wide profile must be on (the
     * system_server / phone-process hooks answer for every app, so they serve nothing when it is off).
     * [enforceTargets] = the default profile's target list decides (an app's own blob does not).
     */
    private fun liveSourceFor(pkg: String, enforceTargets: Boolean, requireSystemWide: Boolean): LiveSource {
        lateinit var src: LiveSource
        src = LiveSource(3000L) {
            val sp = try { getRemotePreferences(SpoofSchema.PREFS) } catch (_: Throwable) { null }
            val blob = try { sp?.getString(SpoofSchema.BLOB_KEY, null) } catch (_: Throwable) { null }
            val apps = try { sp?.getString(SpoofSchema.APP_BLOBS_KEY, "") ?: "" } catch (_: Throwable) { "" }
            val locks = try { sp?.getString(SpoofSchema.LOCKS_KEY, "") ?: "" } catch (_: Throwable) { "" }
            val key = blob.orEmpty() + "\u0000" + apps + "\u0000" + locks
            if (requireSystemWide && (blob == null || !isSystemWide(blob))) return@LiveSource key to emptyMap()
            val own = if (apps.isBlank()) null else try {
                JSONObject(apps).optString(pkg, "").ifBlank { null }
            } catch (_: Throwable) {
                null
            }
            val use = own ?: blob
            val fields = if (use.isNullOrBlank()) emptyMap()
            else try {
                parseFields(pkg, use, enforceTargets && own == null) ?: emptyMap()
            } catch (_: Throwable) {
                emptyMap()
            }
            key to fields
        }
        try {
            getRemotePreferences(SpoofSchema.PREFS)
                ?.registerOnSharedPreferenceChangeListener { _, _ -> src.invalidate() }
        } catch (_: Throwable) {
        }
        return src
    }

    @Volatile private var liveBlob: String? = null
    @Volatile private var liveFields: Map<String, String> = emptyMap()
    @Volatile private var liveCheckedAt = 0L
    private var liveListener: android.content.SharedPreferences.OnSharedPreferenceChangeListener? = null

    /**
     * System-wide fields for the phone process and system_server. Empty while system-wide is off;
     * re-read when the remote prefs change and at most every 1.5 s as a fallback.
     */
    private fun liveSystemFields(): () -> Map<String, String> {
        try {
            val sp = getRemotePreferences(SpoofSchema.PREFS)
            val l = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> liveCheckedAt = 0L }
            liveListener = l
            sp.registerOnSharedPreferenceChangeListener(l)
        } catch (_: Throwable) {
        }
        return {
            val now = android.os.SystemClock.elapsedRealtime()
            if (now - liveCheckedAt > 1500L) {
                liveCheckedAt = now
                val blob = try {
                    val sp = getRemotePreferences(SpoofSchema.PREFS)
                    sp.getString(SpoofSchema.BLOB_KEY, null)?.let { it + "\u0000" + sp.getString(SpoofSchema.LOCKS_KEY, "") }
                } catch (_: Throwable) { null }
                if (blob != liveBlob) {
                    liveBlob = blob
                    val b = blob?.substringBefore("\u0000")
                    liveFields = if (b != null && isSystemWide(b)) {
                        try { parseFields("android", b, enforceTargets = false) ?: emptyMap() } catch (_: Throwable) { emptyMap() }
                    } else emptyMap()
                }
            }
            liveFields
        }
    }

    override fun onPackageReady(param: XposedModuleInterface.PackageReadyParam) {
        val pkg = param.packageName
        try {
            // Never the framework itself (handled in onSystemServerStarting) or this app
            if (pkg == "android" || pkg == SpoofSchema.MODULE_PKG) return
            // A hot reload can run the module entry again in the same process: keep one set of hooks.
            if (!installedFor.add(pkg)) {
                liveCheckedAt = 0L
                log(Log.INFO, TAG, "already hooked $pkg, config reloaded")
                return
            }

            // Phone process: always hooked, reading the config live (IMEI, SIMs, towers, EID switch on Save)
            if (pkg == PHONE_PKG) {
                val eng = HookEngine(this, liveSystemFields(), param.classLoader, systemWide = true)
                eng.installPhoneServer()
                Status.sendWhenReady(Status.beatJson(pkg, "system", eng.stats, eng.errors, 0))
                log(Log.INFO, TAG, "phone: live hooks installed")
                return
            }

            // System-wide mode: the default profile applies to every scoped process, no target list.
            val defaultBlob = readConfig(pkg)
            if (defaultBlob != null && isSystemWide(defaultBlob)) {
                val src = liveSourceFor(pkg, enforceTargets = false, requireSystemWide = true)
                val fields = src()
                if (fields.isEmpty()) {
                    log(Log.WARN, TAG, "system-wide: no fields yet for $pkg")
                    return
                }
                val eng = HookEngine(this, src, param.classLoader, systemWide = true)
                if (pkg !in setOf("com.android.systemui", "com.android.settings")) eng.monitorPkg = pkg
                eng.install()
                Status.sendWhenReady(Status.beatJson(pkg, if (readAppOverride(pkg) != null) "own" else "system-wide", eng.stats, eng.errors, fields.size))
                log(Log.INFO, TAG, "system-wide: hooked $pkg with ${fields.size} fields")
                return
            }
            val override = readAppOverride(pkg)
            val blob = override ?: readConfig(pkg)
            if (blob.isNullOrBlank()) {
                log(Log.WARN, TAG, "config not available for $pkg, trying provider fallback")
                installProviderFallback(pkg, param.classLoader)
                return
            }
            val source = if (override != null) "app override" else "default"
            // 单独配置：白名单仍以「默认配置里的 targets」为准，避免旧覆盖配置残留旧白名单
            if (override != null) {
                val defBlob = readConfig(pkg)
                if (defBlob != null && !inTargets(pkg, defBlob)) {
                    log(Log.INFO, TAG, "skip $pkg (app override exists but not in targets)")
                    return
                }
            }
            // Live source: a Save reaches the running process (SIM, carrier, towers, GPS, locale,
            // time zone, MACs, IDs, getprop). Build.* statics and Keystore aliases still need a restart.
            val src = liveSourceFor(pkg, enforceTargets = override == null, requireSystemWide = false)
            val fields = src()
            if (fields.isEmpty()) {
                log(Log.INFO, TAG, "skip $pkg (no enabled fields or not in targets)")
                return
            }
            val eng = HookEngine(this, src, param.classLoader)
            eng.monitorPkg = pkg
            eng.install()
            Status.sendWhenReady(Status.beatJson(pkg, if (override != null) "own" else "default", eng.stats, eng.errors, fields.size))
            log(Log.INFO, TAG, "hooked $pkg ($source) with ${fields.size} fields: ${fields.keys}")
        } catch (t: Throwable) {
            log(Log.ERROR, TAG, "onPackageReady error for $pkg", t)
        }
    }

    // ------------------------------------------------------------------ 配置读取

    /** 主通道：LSPosed 远程偏好（由模块 App 通过 XposedService.getRemotePreferences 写入） */
    private fun readConfig(pkg: String): String? {
        try {
            val sp = getRemotePreferences(SpoofSchema.PREFS)
            val blob = sp.getString(SpoofSchema.BLOB_KEY, null)
            if (!blob.isNullOrBlank()) return blob
            log(Log.WARN, TAG, "remote prefs empty for $pkg, keys=${sp.all?.keys}")
        } catch (t: Throwable) {
            log(Log.WARN, TAG, "getRemotePreferences failed for $pkg: $t")
        }
        return null
    }

    /** 按应用单独配置：远程偏好 app_blobs 中存在该包名的 blob 则优先使用 */
    private fun readAppOverride(pkg: String): String? {
        try {
            val sp = getRemotePreferences(SpoofSchema.PREFS)
            val raw = sp.getString(SpoofSchema.APP_BLOBS_KEY, null)
            if (raw.isNullOrBlank()) return null
            val own = JSONObject(raw).optString(pkg, "")
            if (own.isNotBlank()) return own
        } catch (t: Throwable) {
            log(Log.WARN, TAG, "read app override failed for $pkg: $t")
        }
        return null
    }

    /** 兜底通道：拿到 Context 后通过 ContentProvider 读取 */
    private fun installProviderFallback(pkg: String, classLoader: ClassLoader) {
        if (!fallbackInstalled.compareAndSet(false, true)) return
        val done = AtomicBoolean(false)
        try {
            // attachBaseContext 声明在 ContextWrapper 上（Application 没有重写它）
            val method = ContextWrapper::class.java.getDeclaredMethod(
                "attachBaseContext", Context::class.java
            )
            method.isAccessible = true
            hook(method).intercept(object : XposedInterface.Hooker {
                override fun intercept(chain: XposedInterface.Chain): Any? {
                    val result = chain.proceed()
                    if (done.get()) return result
                    try {
                        val ctx = chain.getArg(0) as? Context ?: return result
                        val blob = readFromProvider(ctx, pkg)
                        val fields = blob?.let { parseFields(pkg, it) }
                        if (fields != null) {
                            done.set(true)
                            val eng = HookEngine(this@ModuleMain, fields, classLoader)
                            eng.monitorPkg = pkg
                            eng.install()
                            Status.sendWhenReady(Status.beatJson(pkg, "default", eng.stats, eng.errors, fields.size))
                            log(Log.INFO, TAG, "fallback hooked $pkg with ${fields.size} fields")
                        }
                    } catch (t: Throwable) {
                        log(Log.ERROR, TAG, "fallback error for $pkg", t)
                    }
                    return result
                }
            })
        } catch (t: Throwable) {
            log(Log.ERROR, TAG, "install attachBaseContext fallback failed", t)
        }
    }

    private fun readFromProvider(ctx: Context, pkg: String): String? {
        try {
            val uri = Uri.parse("content://${SpoofSchema.AUTHORITY}")
            val bundle = ctx.contentResolver.call(uri, "config", pkg, null) ?: return null
            val blob = bundle.getString("json")
            if (!blob.isNullOrBlank()) return blob
        } catch (t: Throwable) {
            log(Log.WARN, TAG, "provider read failed: $t")
        }
        return null
    }

    private fun isSystemWide(blob: String): Boolean = try {
        JSONObject(blob).optBoolean(SpoofSchema.BLOB_SYSTEM, false)
    } catch (_: Throwable) {
        false
    }

    /** pkg 是否在 blob 的生效白名单内（targets 为空表示作用域内全部应用） */
    private fun inTargets(pkg: String, blob: String): Boolean {
        return try {
            val targets = JSONObject(blob).optJSONArray("targets") ?: return true
            if (targets.length() == 0) return true
            for (i in 0 until targets.length()) {
                if (targets.optString(i) == pkg) return true
            }
            false
        } catch (_: Throwable) {
            true
        }
    }

    /** 解析 JSON：返回 null 表示不是生效目标或没有启用的字段 */
    private fun parseFields(pkg: String, blob: String, enforceTargets: Boolean = true): Map<String, String>? {
        val root = JSONObject(blob)
        val fieldsObj = root.optJSONObject("fields") ?: return null
        if (fieldsObj.length() == 0) return null

        // 生效应用过滤：未选择任何应用时，作用于 LSPosed 作用域内的全部应用
        if (enforceTargets && !inTargets(pkg, blob)) return null

        val fields = HashMap<String, String>()
        val it = fieldsObj.keys()
        while (it.hasNext()) {
            val k = it.next()
            val v = fieldsObj.optString(k, "")
            if (v.isNotEmpty()) fields[k] = v
        }
        if (fields.isEmpty()) return null
        // Settings locks (Language / Time) and the data guard win over every profile
        try {
            val raw = getRemotePreferences(SpoofSchema.PREFS).getString(SpoofSchema.LOCKS_KEY, null)
            if (!raw.isNullOrBlank()) Locks.overlay(fields, JSONObject(raw))
        } catch (_: Throwable) {
        }
        return fields
    }
}
