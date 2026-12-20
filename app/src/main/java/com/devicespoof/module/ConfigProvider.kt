package com.devicespoof.module

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Bundle

/**
 * 配置读取通道。
 * 被 Hook 的应用通过 contentResolver.call("content://com.devicespoof.module.config", "config", ...)
 * 拿到模块保存的 JSON 配置（作为 XSharedPreferences 的兜底方案）。
 */
class ConfigProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        val out = Bundle()
        if (method == "config") {
            val ctx = context ?: return out
            val prefs = SpoofSchema.prefs(ctx)
            out.putString("json", prefs.getString(SpoofSchema.BLOB_KEY, "{}"))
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