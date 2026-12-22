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
 */
class ModuleMain : XposedModule() {

    companion object {
        private const val TAG = "Mirage"
        private const val PHONE_PKG = "com.android.phone"
        private val fallbackInstalled = AtomicBoolean(false)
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
            installLaunchRouter(param.classLoader)
        } catch (t: Throwable) {
            log(Log.ERROR, TAG, "onSystemServerStarting error", t)
        }
    }

    /**
     * Profiles never mix: a launcher tap on an app whose live profile is not Main goes through Mirage's
     * trampoline, which brings Main's data back before the app starts. Profile shortcuts and Mirage's own
     * launches carry EXTRA_VIA and pass. Hooked at ActivityStarter.execute(), before the target resolves.
     */
    private fun installLaunchRouter(cl: ClassLoader) {
        try {
            val starter = Class.forName("com.android.server.wm.ActivityStarter", false, cl)
            val exec = starter.getDeclaredMethod("execute")
            val reqF = starter.getDeclaredField("mRequest").apply { isAccessible = true }
            hook(exec).intercept(object : XposedInterface.Hooker {
                override fun intercept(chain: XposedInterface.Chain): Any? {
                    try {
                        val req = reqF.get(chain.thisObject) ?: return chain.proceed()
                        val rc = req.javaClass
                        val intF = rc.getDeclaredField("intent").apply { isAccessible = true }
                        val intent = intF.get(req) as? android.content.Intent ?: return chain.proceed()
                        val pkg = intent.component?.packageName ?: return chain.proceed()
                        val tap = intent.action == android.content.Intent.ACTION_MAIN && intent.hasCategory(android.content.Intent.CATEGORY_LAUNCHER)
                        if (!tap || pkg == SpoofSchema.MODULE_PKG) return chain.proceed()
                        val via = try { intent.getBooleanExtra(Profiles.EXTRA_VIA, false) } catch (_: Throwable) { false }
                        val own = readAppOverride(pkg)
                        val active = own?.let { try { JSONObject(it).optJSONObject("fields")?.optString("_profile", "") } catch (_: Throwable) { null } }
                        val to = Profiles.routeFor(active, via, tap) ?: return chain.proceed()
                        val ni = android.content.Intent(intent).setComponent(android.content.ComponentName(SpoofSchema.MODULE_PKG, ProfileLaunchActivity::class.java.name))
                            .setAction(android.content.Intent.ACTION_VIEW).putExtra(Profiles.EXTRA_PKG, pkg).putExtra(Profiles.EXTRA_ID, to)
                        ni.categories?.toList()?.forEach { ni.removeCategory(it) }
                        intF.set(req, ni)
                        for (n in listOf("activityInfo", "resolveInfo", "resolvedType")) try { rc.getDeclaredField(n).apply { isAccessible = true }.set(req, null) } catch (_: Throwable) {}
                    } catch (t: Throwable) {
                        log(Log.WARN, TAG, "launch router: $t")
                    }
                    return chain.proceed()
                }
            })
            log(Log.INFO, TAG, "launch router installed")
        } catch (t: Throwable) {
            log(Log.WARN, TAG, "launch router not installed: $t")
        }
    }

    // ------------------------------------------------------------------ live config (system processes)

    @Volatile private var liveBlob: String? = null
    @Volatile private var liveFields: Map<String, String> = emptyMap()
    @Volatile private var liveCheckedAt = 0L
    private var liveListener: android.content.SharedPreferences.OnSharedPreferenceChangeListener? = null

    /**
     * Fields of the default profile while system-wide is on, else empty. Re-reads LSPosed remote prefs
     * when they change (listener) and at most every 1.5 s as a fallback, so a Save lands live.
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
                val fields = parseFields(pkg, (readAppOverride(pkg) ?: defaultBlob), enforceTargets = false)
                    ?: parseFields(pkg, defaultBlob, enforceTargets = false)
                if (fields == null) return
                val eng = HookEngine(this, fields, param.classLoader, systemWide = true)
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
            val fields = parseFields(pkg, blob, enforceTargets = override == null)
            if (fields == null) {
                log(Log.INFO, TAG, "skip $pkg (no enabled fields or not in targets)")
                return
            }
            val eng = HookEngine(this, fields, param.classLoader)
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