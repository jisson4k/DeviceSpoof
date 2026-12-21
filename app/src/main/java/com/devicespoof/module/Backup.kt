package com.devicespoof.module

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Export / import, through root, to Download/Mirage/<time>/ :
 *   settings.json                      Mirage's own settings (default profile, targets, switches)
 *   <pkg>/<id>/identity.json           one sandbox profile: app, version, name, its fake identity
 *   <pkg>/<id>/{data,de,ext,obb,media}.tar   that profile's exact app data
 * Import works on any rooted phone with Mirage: every profile comes back as a new parked profile of
 * the installed app (owner and SELinux label are fixed the first time it is switched in).
 */
object Backup {
    const val DIR = "/data/media/0/Download/Mirage"
    private val SKIP_KEYS = setOf(Profiles.KEY, Profiles.BLOBS_KEY, AutoScope.ADDED_KEY)

    fun settingsJson(ctx: Context): String {
        val o = JSONObject()
        for ((k, v) in SpoofSchema.prefs(ctx).all) {
            if (k in SKIP_KEYS) continue
            when (v) {
                is Set<*> -> o.put(k, JSONObject().put("set", JSONArray(v.map { it.toString() })))
                else -> o.put(k, v)
            }
        }
        return o.toString(1)
    }

    fun restoreSettings(ctx: Context, json: String) {
        val o = JSONObject(json)
        val e = SpoofSchema.prefs(ctx).edit()
        val it = o.keys()
        while (it.hasNext()) {
            val k = it.next()
            if (k in SKIP_KEYS) continue
            when (val v = o.get(k)) {
                is JSONObject -> v.optJSONArray("set")?.let { a -> e.putStringSet(k, (0 until a.length()).map { a.getString(it) }.toSet()) }
                is Boolean -> e.putBoolean(k, v)
                is Int -> e.putInt(k, v)
                is Long -> e.putLong(k, v)
                else -> e.putString(k, v.toString())
            }
        }
        e.commit()
    }

    private fun versionOf(ctx: Context, pkg: String): Long = try {
        val pi = ctx.packageManager.getPackageInfo(pkg, 0)
        if (android.os.Build.VERSION.SDK_INT >= 28) pi.longVersionCode else pi.versionCode.toLong()
    } catch (_: Throwable) { -1L }

    /** Pure (unit-tested): root script that archives one profile's parts into [out]. */
    fun archiveScript(pkg: String, id: String, active: Boolean, out: String): String {
        require(Profiles.safe(pkg, id))
        val src = if (active) mapOf(
            "data" to "/data/user/0/$pkg", "de" to "/data/user_de/0/$pkg", "ext" to "/data/media/0/Android/data/$pkg",
            "obb" to "/data/media/0/Android/obb/$pkg", "media" to "/data/media/0/Android/media/$pkg")
        else listOf("data", "de", "ext", "obb", "media").associateWith { "${Profiles.SANDBOX}/$pkg/$id/$it" }
        val sb = StringBuilder("mkdir -p '$out'\n")
        if (active) sb.append("am force-stop '$pkg'\n")
        for ((part, path) in src) {
            val parent = path.substringBeforeLast('/'); val name = path.substringAfterLast('/')
            sb.append("[ -e '$path' ] && tar -cf '$out/$part.tar' -C '$parent' '$name'\n")
        }
        return sb.toString()
    }

    /** Exports everything. Blocking: call off the main thread. Returns the export folder, or null. */
    fun export(ctx: Context, labels: Map<String, String>): String? {
        val ts = java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US).format(java.util.Date())
        val out = "$DIR/$ts"
        val tmp = File(ctx.cacheDir, "export").apply { deleteRecursively(); mkdirs() }
        File(tmp, "settings.json").writeText(settingsJson(ctx))
        val sb = StringBuilder("mkdir -p '$out'\ncp '${tmp.absolutePath}/settings.json' '$out/'\n")
        for (pkg in Profiles.apps(ctx)) {
            val ap = Profiles.get(ctx, pkg) ?: continue
            if (!Profiles.safe(pkg)) continue
            for (p in ap.list) {
                val f = JSONObject().put("pkg", pkg).put("label", labels[pkg] ?: pkg).put("version", versionOf(ctx, pkg))
                    .put("id", p.id).put("name", p.name).put("active", p.id == ap.active)
                    .put("fields", JSONObject((Profiles.fieldsOf(ctx, pkg, p.id) ?: emptyMap<String, String>()) as Map<*, *>))
                val idf = File(tmp, "$pkg.${p.id}.json"); idf.writeText(f.toString(1))
                val dir = "$out/$pkg/${p.id}"
                sb.append(archiveScript(pkg, p.id, p.id == ap.active, dir))
                sb.append("cp '${idf.absolutePath}' '$dir/identity.json'\n")
            }
        }
        // readable and deletable from any file manager
        sb.append("chown -R 1023:1023 '$DIR'; chmod -R 2775 '$DIR' 2>/dev/null; restorecon -R '$DIR' 2>/dev/null\necho MIRAGE_OK\n")
        for (f in tmp.listFiles() ?: emptyArray()) f.setReadable(true, false)
        val r = RootProps.runSu(sb.toString())
        tmp.deleteRecursively()
        return if (r?.contains("MIRAGE_OK") == true) out else null
    }

    /** Export folders, newest first (root). */
    fun list(): List<String> = (RootProps.runSu("ls -1 '$DIR' 2>/dev/null\necho MIRAGE_OK\n") ?: "")
        .lines().map { it.trim() }.filter { Regex("^[0-9]{8}-[0-9]{6}$").matches(it) }.sortedDescending()

    class ImportResult(val profiles: Int, val skipped: List<String>, val older: List<String>)

    /** Imports one export folder: settings, then every profile as a new parked profile. Blocking. */
    fun import(ctx: Context, folder: String): ImportResult? {
        if (!Regex("^[0-9]{8}-[0-9]{6}$").matches(folder)) return null
        val inDir = "$DIR/$folder"
        val raw = RootProps.runSu(
            "cat '$inDir/settings.json' 2>/dev/null; echo; echo '@@MIRAGE@@'\n" +
            "for f in '$inDir'/*/*/identity.json; do [ -f \"\$f\" ] && { echo \"@@ID@@ \$f\"; cat \"\$f\"; echo; }; done\necho MIRAGE_OK\n"
        ) ?: return null
        val settings = raw.substringBefore("@@MIRAGE@@").trim()
        if (settings.startsWith("{")) try { restoreSettings(ctx, settings) } catch (_: Throwable) {}
        var n = 0
        val skipped = ArrayList<String>(); val older = ArrayList<String>()
        val script = StringBuilder()
        for (chunk in raw.substringAfter("@@MIRAGE@@").split("@@ID@@ ").drop(1)) {
            val path = chunk.substringBefore("\n").trim()
            val o = try { JSONObject(chunk.substringAfter("\n").substringBefore("MIRAGE_OK").trim()) } catch (_: Throwable) { continue }
            val pkg = o.optString("pkg"); val label = o.optString("label", pkg)
            if (!Profiles.safe(pkg) || versionOf(ctx, pkg) < 0) { skipped.add(label); continue }
            if (versionOf(ctx, pkg) < o.optLong("version", 0)) older.add(label)
            val cur = Profiles.get(ctx, pkg) ?: Profiles.AppProfiles("p0", 1, listOf(Profiles.Profile("p0", T("主账号", "Main")))).also { Profiles.put(ctx, pkg, it) }
            val next = Profiles.added(cur, o.optString("name", "Imported").take(40))
            val id = next.list.last().id
            Profiles.put(ctx, pkg, next)
            val fo = o.optJSONObject("fields") ?: JSONObject()
            val m = LinkedHashMap<String, String>(); val ki = fo.keys(); while (ki.hasNext()) { val k = ki.next(); m[k] = fo.optString(k) }
            Profiles.putFields(ctx, pkg, id, m)
            val src = path.substringBeforeLast('/')
            val dst = "${Profiles.SANDBOX}/$pkg/$id"
            script.append("mkdir -p '$dst'\nfor t in data de ext obb media; do [ -f '$src'/\$t.tar ] || continue; rm -rf '$dst/.x'; mkdir -p '$dst/.x'; tar -xf '$src'/\$t.tar -C '$dst/.x' && mv '$dst/.x'/* '$dst'/\$t; done; rm -rf '$dst/.x'\n")
            n++
        }
        if (script.isNotEmpty()) {
            script.append("chmod 700 '${Profiles.SANDBOX}'\necho MIRAGE_OK\n")
            if (RootProps.runSu(script.toString())?.contains("MIRAGE_OK") != true) return null
        }
        return ImportResult(n, skipped, older)
    }
}
