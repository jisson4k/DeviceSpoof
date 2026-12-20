package com.devicespoof.module

import android.app.Application
import android.content.Context
import android.net.Uri
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XSharedPreferences
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.callbacks.XC_LoadPackage
import org.json.JSONObject

/**
 * Xposed 入口：在目标应用进程启动时读取模块配置并安装 Hook。
 *
 * 配置获取顺序：
 *  1. XSharedPreferences（LSPosed 支持，直接读取模块的 SharedPreferences）
 *  2. ContentProvider（模块导出的只读通道，作为兜底）
 */
class HookEntry : IXposedHookLoadPackage {

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        try {
            val pkg = lpparam.packageName
            // 不处理系统进程和模块自身
            if (pkg == "android" || pkg == SpoofSchema.MODULE_PKG) return

            val blob = readFromXSharedPrefs()
            if (blob != null) {
                applyIfTarget(pkg, lpparam, blob)
                return
            }

            // 兜底：等 Application 拿到 Context 后，通过 ContentProvider 读取
            XposedBridge.hookAllMethods(
                Application::class.java,
                "attachBaseContext",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        try {
                            val ctx = param.args.getOrNull(0) as? Context ?: return
                            val b = readFromProvider(ctx) ?: return
                            applyIfTarget(pkg, lpparam, b)
                        } catch (t: Throwable) {
                            XposedBridge.log("DeviceSpoof: attachBaseContext error: $t")
                        }
                    }
                }
            )
        } catch (t: Throwable) {
            XposedBridge.log("DeviceSpoof: handleLoadPackage error: $t")
        }
    }

    private fun applyIfTarget(pkg: String, lpparam: XC_LoadPackage.LoadPackageParam, blob: String) {
        try {
            val root = JSONObject(blob)
            val fieldsObj = root.optJSONObject("fields") ?: return
            if (fieldsObj.length() == 0) return

            // 生效应用过滤：未选择任何应用时，作用于 LSPosed 作用域内的全部应用
            val targets = root.optJSONArray("targets")
            if (targets != null && targets.length() > 0) {
                var hit = false
                for (i in 0 until targets.length()) {
                    if (targets.optString(i) == pkg) {
                        hit = true
                        break
                    }
                }
                if (!hit) return
            }

            val fields = HashMap<String, String>()
            val it = fieldsObj.keys()
            while (it.hasNext()) {
                val k = it.next()
                val v = fieldsObj.optString(k, "")
                if (v.isNotEmpty()) fields[k] = v
            }
            HookEngine.apply(lpparam, fields)
            XposedBridge.log("DeviceSpoof: hooked $pkg with ${fields.size} fields")
        } catch (t: Throwable) {
            XposedBridge.log("DeviceSpoof: apply error: $t")
        }
    }

    private fun readFromXSharedPrefs(): String? {
        try {
            val xp = XSharedPreferences(SpoofSchema.MODULE_PKG, SpoofSchema.PREFS)
            xp.reload()
            val blob = xp.getString(SpoofSchema.BLOB_KEY, null)
            if (!blob.isNullOrBlank()) return blob
        } catch (t: Throwable) {
            XposedBridge.log("DeviceSpoof: XSharedPreferences error: $t")
        }
        return null
    }

    private fun readFromProvider(ctx: Context): String? {
        try {
            val uri = Uri.parse("content://${SpoofSchema.AUTHORITY}")
            val bundle = ctx.contentResolver.call(uri, "config", null, null) ?: return null
            val blob = bundle.getString("json")
            if (!blob.isNullOrBlank()) return blob
        } catch (t: Throwable) {
            XposedBridge.log("DeviceSpoof: provider error: $t")
        }
        return null
    }
}