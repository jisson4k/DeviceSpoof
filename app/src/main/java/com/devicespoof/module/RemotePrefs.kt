package com.devicespoof.module

import android.content.Context
import android.util.Log
import io.github.libxposed.service.XposedService

/**
 * 把模块配置同步到 LSPosed 的「远程偏好」仓库。
 *
 * 写入端（模块 App 进程）：通过 XposedService.getRemotePreferences(name) 写入；
 * 读取端（被 Hook 的目标进程）：通过 XposedInterface.getRemotePreferences(name) 读取。
 * 两边使用同一个分组名 [SpoofSchema.PREFS]（devicespoof）。
 *
 * v1.4.0 起写入两个键：
 *  - json_blob：默认配置（未单独配置的生效应用都用它，受 targets 白名单约束）
 *  - app_blobs：按应用单独配置的 JSON 对象 { 包名 -> blob }
 */
object RemotePrefs {
    private const val TAG = "DeviceSpoof"

    /** XposedServiceHelper 回调里保存下来的 LSPosed 服务连接 */
    @Volatile
    var service: XposedService? = null

    /** Live LSPosed connection for the UI (bind arrives a moment after a cold start / soft restart). */
    val connected = kotlinx.coroutines.flow.MutableStateFlow(false)

    /** Settings locks JSON, published next to every blob (see [Locks]). */
    @Volatile
    var locksJson: String = "{}"

    /** 把默认配置与按应用单独配置写入 LSPosed 远程偏好；未连接框架或写入失败返回 false */
    fun publish(blob: String, appBlobsJson: String = "{}"): Boolean {
        val svc = service ?: return false
        return try {
            val sp = svc.getRemotePreferences(SpoofSchema.PREFS) ?: return false
            val ok = sp.edit()
                .putString(SpoofSchema.BLOB_KEY, blob)
                .putString(SpoofSchema.APP_BLOBS_KEY, appBlobsJson)
                .putString(SpoofSchema.LOCKS_KEY, locksJson)
                .commit()
            Log.i(TAG, "publish remote prefs: ok=$ok, defaultBytes=${blob.length}, appBlobs=${appBlobsJson.length}")
            ok
        } catch (t: Throwable) {
            Log.w(TAG, "publish remote prefs failed", t)
            false
        }
    }

    /** 服务刚连上时，把本地 SharedPreferences 里已保存的配置补写进远程偏好 */
    fun publishFromLocal(ctx: Context): Boolean {
        return try {
            val sp = ctx.getSharedPreferences(SpoofSchema.PREFS, Context.MODE_PRIVATE)
            locksJson = Locks.json(ctx)
            val blob = sp.getString(SpoofSchema.BLOB_KEY, null)
            if (blob.isNullOrBlank()) return false
            val appBlobs = sp.getString(SpoofSchema.APP_BLOBS_KEY, "{}") ?: "{}"
            publish(blob, appBlobs)
        } catch (t: Throwable) {
            Log.w(TAG, "publishFromLocal failed", t)
            false
        }
    }
}