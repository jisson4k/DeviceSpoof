package io.offline.devicemask

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Binder

/** Exported read-only bridge. A caller must be one of the explicitly configured target packages. */
class ConfigProvider : ContentProvider() {
    override fun onCreate() = true

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
        val ctx = context ?: return MatrixCursor(arrayOf("config_json"))
        val allowed = ConfigStore.targets(ctx)
        val callerPackages = ctx.packageManager.getPackagesForUid(Binder.getCallingUid())?.toSet().orEmpty()
        if (allowed.isEmpty() || callerPackages.intersect(allowed).isEmpty()) {
            throw SecurityException("Caller is not an enabled target package")
        }
        val cursor = MatrixCursor(arrayOf("config_json"))
        cursor.addRow(arrayOf(ConfigStore.json(ctx).toString()))
        return cursor
    }

    override fun getType(uri: Uri): String = "vnd.android.cursor.item/vnd.io.offline.devicemask.config"
    override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException("Read only")
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = throw UnsupportedOperationException("Read only")
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = throw UnsupportedOperationException("Read only")
}
