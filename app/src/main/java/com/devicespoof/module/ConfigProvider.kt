package com.devicespoof.module

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import org.json.JSONObject

/**
 * 配置读取通道（远程偏好不可用时的兜底）。
 * 被 Hook 的应用通过 contentResolver.call("content://com.devicespoof.module.config", "config", 包名, ...)
 * 拿到配置 JSON：优先返回该包名的单独配置，没有则返回默认配置。
 *
 * 6.1.2: also the live-monitor transport. A hooked app calls method "monitor_event" with its batch JSON;
 * the provider stores it only while the monitor is on (see MonitorStore).
 */
class ConfigProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        val out = Bundle()
        // 6.1.2: live-monitor batches from hooked apps. Stored only while the monitor is on.
        if (method == MonitorStore.METHOD) {
            val ok = context?.let { MonitorStore.append(it, arg.orEmpty()) } == true
            out.putString("value", if (ok) "ok" else "off")
            return out
        }
        if (method == MonitorStore.CLEAR) {
            context?.let { MonitorStore.clear(it) }
            out.putString("value", "ok")
            return out
        }
        if (method == "config") {
            val ctx = context ?: return out
            val prefs = SpoofSchema.prefs(ctx)
            val defaultBlob = prefs.getString(SpoofSchema.BLOB_KEY, "{}") ?: "{}"
            var result: String? = null
            if (!arg.isNullOrBlank()) {
                try {
                    val map = JSONObject(prefs.getString(SpoofSchema.APP_BLOBS_KEY, "{}") ?: "{}")
                    val own = map.optString(arg, "")
                    if (own.isNotBlank()) result = own
                } catch (_: Throwable) {
                }
            }
            out.putString("json", result ?: defaultBlob)
        }
        return out
    }

    override fun query(
        uri: Uri, projection: Array<out String>?, selection: String?,
        selectionArgs: Array<out String>?, sortOrder: String?
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?
    ): Int = 0
}
