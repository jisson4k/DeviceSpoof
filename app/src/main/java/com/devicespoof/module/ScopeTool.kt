package com.devicespoof.module

import android.database.sqlite.SQLiteDatabase
import java.io.File

/**
 * Root helper, run by Mirage through `su` + app_process (never in the app process):
 *   app_process -Djava.class.path=<Mirage apk> /system/bin com.devicespoof.module.ScopeTool <plan file>
 * Plan file lines: "+pkg" add to Mirage's LSPosed scope, "-pkg" remove, "auto=1|0" LSPosed auto-include, "?" list the scope.
 * Edits LSPosed's own config database in one transaction (SQLite locking keeps it safe beside lspd).
 */
object ScopeTool {
    private val DB_PATHS = listOfNotNull(System.getenv("MIRAGE_DB"), "/data/adb/lspd/config/modules_config.db")

    @JvmStatic
    fun main(args: Array<String>) {
        try {
            val lines = File(args[0]).readLines().map { it.trim() }.filter { it.isNotEmpty() }
            val path = DB_PATHS.firstOrNull { File(it).exists() } ?: run { println("MIRAGE_ERR no LSPosed database"); return }
            val db = SQLiteDatabase.openDatabase(path, null, SQLiteDatabase.OPEN_READWRITE)
            // 27c: wait for lspd instead of failing (and leaving LSPosed half-updated) when it holds the DB
            try { db.rawQuery("PRAGMA busy_timeout=5000", null).use { it.moveToFirst() } } catch (_: Throwable) {}
            var added = 0; var removed = 0
            db.beginTransaction()
            try {
                val cols = db.rawQuery("PRAGMA table_info(modules)", null).use { cur ->
                    val s = HashSet<String>(); while (cur.moveToNext()) s.add(cur.getString(1)); s
                }
                // Classic LSPosed keys modules by an integer "mid"; newer builds (2.2.x, API 102) key by module_pkg_name
                val byName = "mid" !in cols
                val key: String = if (byName) {
                    val n = db.rawQuery("SELECT count(*) FROM modules WHERE module_pkg_name=?", arrayOf(SpoofSchema.MODULE_PKG)).use { if (it.moveToFirst()) it.getInt(0) else 0 }
                    if (n == 0) { println("MIRAGE_ERR Mirage is not enabled in LSPosed"); return }
                    SpoofSchema.MODULE_PKG
                } else {
                    val mid = db.rawQuery("SELECT mid FROM modules WHERE module_pkg_name=?", arrayOf(SpoofSchema.MODULE_PKG)).use { if (it.moveToFirst()) it.getInt(0) else -1 }
                    if (mid < 0) { println("MIRAGE_ERR Mirage is not enabled in LSPosed"); return }
                    mid.toString()
                }
                val kc = if (byName) "module_pkg_name" else "mid"
                for (l in lines) {
                    when {
                        l.startsWith("auto=") -> if ("auto_include" in cols)
                            db.execSQL("UPDATE modules SET auto_include=? WHERE $kc=?", arrayOf<Any>(if (l.endsWith("1")) 1 else 0, key))
                        l.startsWith("+") -> {
                            val id = db.compileStatement("INSERT OR IGNORE INTO scope ($kc, app_pkg_name, user_id) VALUES (?, ?, 0)").use { st ->
                                st.bindString(1, key); st.bindString(2, l.substring(1)); st.executeInsert()
                            }
                            if (id != -1L) { added++; println("ADDED " + l.substring(1)) }
                        }
                        l.startsWith("-") -> removed += db.delete("scope", "$kc=? AND app_pkg_name=? AND user_id=0", arrayOf(key, l.substring(1)))
                        l == "?" -> db.rawQuery("SELECT app_pkg_name FROM scope WHERE $kc=?", arrayOf(key)).use { c -> while (c.moveToNext()) println("IN " + c.getString(0)) }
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
