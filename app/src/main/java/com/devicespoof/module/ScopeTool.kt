package com.devicespoof.module

import android.database.sqlite.SQLiteDatabase
import java.io.File

/**
 * Root helper, run by Mirage through `su` + app_process (never in the app process):
 *   app_process -Djava.class.path=<Mirage apk> /system/bin com.devicespoof.module.ScopeTool <plan file>
 * Plan file lines: "+pkg" add to Mirage's LSPosed scope, "-pkg" remove, "auto=1|0" LSPosed auto-include.
 * Edits LSPosed's own config database in one transaction (SQLite locking keeps it safe beside lspd).
 */
object ScopeTool {
    private val DB_PATHS = listOf("/data/adb/lspd/config/modules_config.db")

    @JvmStatic
    fun main(args: Array<String>) {
        try {
            val lines = File(args[0]).readLines().map { it.trim() }.filter { it.isNotEmpty() }
            val path = DB_PATHS.firstOrNull { File(it).exists() } ?: run { println("MIRAGE_ERR no LSPosed database"); return }
            val db = SQLiteDatabase.openDatabase(path, null, SQLiteDatabase.OPEN_READWRITE)
            var added = 0; var removed = 0
            db.beginTransaction()
            try {
                val c = db.rawQuery("SELECT mid FROM modules WHERE module_pkg_name=?", arrayOf(SpoofSchema.MODULE_PKG))
                val mid = c.use { if (it.moveToFirst()) it.getInt(0) else -1 }
                if (mid < 0) { println("MIRAGE_ERR Mirage is not enabled in LSPosed"); return }
                val cols = db.rawQuery("PRAGMA table_info(modules)", null).use { cur ->
                    val s = HashSet<String>(); while (cur.moveToNext()) s.add(cur.getString(1)); s
                }
                for (l in lines) {
                    when {
                        l.startsWith("auto=") -> if ("auto_include" in cols)
                            db.execSQL("UPDATE modules SET auto_include=? WHERE mid=?", arrayOf<Any>(if (l.endsWith("1")) 1 else 0, mid))
                        l.startsWith("+") -> {
                            val id = db.compileStatement("INSERT OR IGNORE INTO scope (mid, app_pkg_name, user_id) VALUES (?, ?, 0)").use { st ->
                                st.bindLong(1, mid.toLong()); st.bindString(2, l.substring(1)); st.executeInsert()
                            }
                            if (id != -1L) { added++; println("ADDED " + l.substring(1)) }
                        }
                        l.startsWith("-") -> removed += db.delete("scope", "mid=? AND app_pkg_name=? AND user_id=0", arrayOf(mid.toString(), l.substring(1)))
                    }
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction(); db.close()
            }
            println("MIRAGE_OK added=$added removed=$removed")
        } catch (t: Throwable) {
            println("MIRAGE_ERR ${t.javaClass.simpleName}: ${t.message}")
        }
    }
}
