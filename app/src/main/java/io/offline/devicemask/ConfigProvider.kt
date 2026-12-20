package io.offline.devicemask

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle

/** Read-only configuration bridge. LSPosed scope controls which apps receive the Hook module. */
class ConfigProvider : ContentProvider() {
    override fun onCreate() = true

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
        val ctx = context ?: return MatrixCursor(arrayOf("config_json"))
        val callerPackages = ctx.packageManager.getPackagesForUid(Binder.getCallingUid())?.toList().orEmpty()
        val caller = callerPackages.firstOrNull { it != ctx.packageName }
            ?: throw SecurityException("Unable to identify calling package")
        val cursor = MatrixCursor(arrayOf("config_json"))
        cursor.addRow(arrayOf(ConfigStore.configForPackage(ctx, caller).toString()))
        return cursor
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        if (method != "reportHook") return super.call(method, arg, extras)
        val ctx = context ?: return Bundle.EMPTY
        val packageName = arg?.takeIf { it.isNotBlank() } ?: throw SecurityException("Missing package name")
        val callerPackages = ctx.packageManager.getPackagesForUid(Binder.getCallingUid())?.toSet().orEmpty()
        if (packageName !in callerPackages) throw SecurityException("Caller package mismatch")
        ConfigStore.reportHook(
            ctx,
            packageName,
            extras?.getString("status").orEmpty().take(80),
            extras?.getString("details").orEmpty().take(500)
        )
        return Bundle().apply { putBoolean("ok", true) }
    }

    override fun getType(uri: Uri): String = "vnd.android.cursor.item/vnd.io.offline.devicemask.config"
    override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException("Read only")
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = throw UnsupportedOperationException("Read only")
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = throw UnsupportedOperationException("Read only")
}
