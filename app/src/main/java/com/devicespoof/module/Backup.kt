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

    /**
     * 6.0.0 note, shown with every restore: Android Keystore keys never leave the phone's secure
     * hardware, so they are not in the backup. Banking and messenger apps will ask for a new login.
     */
    const val KEYSTORE_NOTE =
        "Keystore keys stay in the phone's security chip. Apps that bind keys to them (banking, messengers) ask for a new login after a restore."

    /** One backed-up file, with the sha256 the restore checks first. */
    data class Part(val path: String, val sha256: String, val bytes: Long)

    /** Pure (unit-tested): the manifest that goes into every export folder. */
    fun manifestJson(fullName: String, parts: List<Part>, created: Long = System.currentTimeMillis()): String {
        val arr = JSONArray()
        for (p in parts) arr.put(JSONObject().put("path", p.path).put("sha256", p.sha256).put("bytes", p.bytes))
        return JSONObject()
            .put("format", 2)
            .put("app", "Mirage")
            .put("name", fullName)
            .put("created", created)
            .put("files", arr)
            .put("keystore", KEYSTORE_NOTE)
            .toString(1)
    }

    /** Pure (unit-tested): paths whose sha256 in the manifest does not match the file on disk. */
    fun brokenParts(manifest: JSONObject, actual: Map<String, String>): List<String> {
        val arr = manifest.optJSONArray("files") ?: return emptyList()
        val out = ArrayList<String>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val path = o.optString("path")
            val want = o.optString("sha256").lowercase()
            val have = actual[path]?.lowercase()
            if (path.isEmpty() || want.isEmpty() || have != want) out.add(path.ifEmpty { "?" })
        }
        return out
    }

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
            if (active) {
                sb.append("[ -e '$path' ] && tar -cf '$out/$part.tar' -C '$parent' '$name'\n")
            } else {
                // 6.0.0: parked data lives in a slot (bind mode) or in the old sandbox (rename mode)
                val slot = Slots.part(pkg, id, if (part == "data") "ce" else if (part == "de") "de" else part)
                sb.append("P='$slot'; [ -d \"\$P\" ] || P='$path'\n")
                sb.append("if [ -d \"\$P\" ]; then tar -cf '$out/$part.tar' -C \"\$(dirname \"\$P\")\" \"\$(basename \"\$P\")\"; fi\n")
            }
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
        if (r?.contains("MIRAGE_OK") != true) return null
        // 6.0.0 (item F): a manifest with the sha256 of every part, written last so it covers them all
        writeManifest(out, labels.values.firstOrNull() ?: "mirage")
        return out
    }

    /** Hashes every file of [out] through root and writes manifest.json there. Best effort. */
    private fun writeManifest(out: String, fullName: String) {
        val listing = RootProps.runSu(
            "cd '$out' && find . -type f | sort | while read f; do " +
                "echo \"\$(sha256sum \"\$f\" | cut -d' ' -f1) \$(stat -c %s \"\$f\") \$f\"; done\necho MIRAGE_OK\n"
        ) ?: return
        val parts = ArrayList<Part>()
        for (line in listing.lines()) {
            val m = Regex("^([0-9a-f]{64}) ([0-9]+) (\\./.+)$").find(line.trim()) ?: continue
            parts.add(Part(m.groupValues[3], m.groupValues[1], m.groupValues[2].toLongOrNull() ?: 0L))
        }
        if (parts.isEmpty()) return
        val json = manifestJson(fullName, parts)
        val b64 = android.util.Base64.encodeToString(json.toByteArray(), android.util.Base64.NO_WRAP)
        RootProps.runSu(
            "printf '%s' '$b64' | base64 -d > '$out/manifest.json'\n" +
                "chown 1023:1023 '$out/manifest.json' 2>/dev/null\nchmod 664 '$out/manifest.json' 2>/dev/null\necho MIRAGE_OK\n"
        )
    }

    /** Export folders, newest first (root). */
    fun list(): List<String> = (RootProps.runSu("ls -1 '$DIR' 2>/dev/null\necho MIRAGE_OK\n") ?: "")
        .lines().map { it.trim() }.filter { Regex("^[0-9]{8}-[0-9]{6}(\\.mirage)?$").matches(it) }.sortedDescending()

    class ImportResult(
        val profiles: Int,
        val skipped: List<String>,
        val older: List<String>,
        /** Parts whose sha256 did not match the manifest: not restored. */
        val damaged: List<String> = emptyList(),
        val keystoreNote: String = KEYSTORE_NOTE
    )

    /** Imports one export folder: settings, then every profile as a new parked profile. Blocking. */
    fun import(ctx: Context, folder: String): ImportResult? {
        if (!Regex("^[0-9]{8}-[0-9]{6}$").matches(folder)) return null
        val inDir = "$DIR/$folder"
        val raw = RootProps.runSu(
            "cat '$inDir/settings.json' 2>/dev/null; echo; echo '@@MIRAGE@@'\n" +
            "for f in '$inDir'/*/*/identity.json; do [ -f \"\$f\" ] && { echo \"@@ID@@ \$f\"; cat \"\$f\"; echo; }; done\n" +
            "echo '@@MANIFEST@@'; cat '$inDir/manifest.json' 2>/dev/null; echo\n" +
            "echo '@@HASHES@@'; cd '$inDir' && find . -name '*.tar' | sort | while read f; do sha256sum \"\$f\"; done\necho MIRAGE_OK\n"
        ) ?: return null
        val settings = raw.substringBefore("@@MIRAGE@@").trim()
        if (settings.startsWith("{")) try { restoreSettings(ctx, settings) } catch (_: Throwable) {}
        // 6.0.0 (item F): check every sha256 before anything is written
        val manifest = try {
            JSONObject(raw.substringAfter("@@MANIFEST@@", "").substringBefore("@@HASHES@@").trim())
        } catch (_: Throwable) { null }
        val actual = LinkedHashMap<String, String>()
        for (line in raw.substringAfter("@@HASHES@@", "").lines()) {
            val m = Regex("^([0-9a-fA-F]{64})\\s+\\./(.+)$").find(line.trim()) ?: continue
            actual[m.groupValues[2]] = m.groupValues[1]
        }
        val broken = if (manifest != null) brokenParts(manifest, actual).toSet() else emptySet()
        // restored data always belongs to the current install, not to the old phone's uid
        val uidOfPkg: (String) -> Int = { p -> try { ctx.packageManager.getApplicationInfo(p, 0).uid } catch (_: Throwable) { -1 } }
        var n = 0
        val skipped = ArrayList<String>(); val older = ArrayList<String>(); val damaged = ArrayList<String>()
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
            // A slot is the 6.0.0 home of a profile; the old sandbox folder is the rename fallback.
            val dst = if (Profiles.modeOf(ctx, pkg) == "bind") Slots.dir(pkg, id) else "${Profiles.SANDBOX}/$pkg/$id"
            script.append("mkdir -p '$dst'\n")
            for (t in listOf("ce", "de", "ext", "obb", "media")) {
                val tar = if (t == "ce") "data" else t
                val rel = "$pkg/$id/$tar.tar"
                if ("./$rel" in broken) { damaged.add("${o.optString("name", id)}:$tar"); continue }
                script.append("[ -f '$src/$tar.tar' ] || continue\n")
                script.append("rm -rf '$dst/.x' '$dst/$t'; mkdir -p '$dst/.x'\n")
                script.append("tar -xf '$src/$tar.tar' -C '$dst/.x' && mv '$dst/.x'/* '$dst/.x'/.[!.]* '$dst/$t' 2>/dev/null; true\n")
                script.append("mv '$dst/.x' '$dst/$t' 2>/dev/null; rm -rf '$dst/.x'\n")
            }
            val u = uidOfPkg(pkg)
            if (u > 0) script.append("chown -R '$u:$u' '$dst' 2>/dev/null\nchmod 771 '$dst' '$dst/ce' 2>/dev/null\n")
            n++
        }
        if (script.isNotEmpty()) {
            script.append("chmod 700 '${Profiles.SANDBOX}' 2>/dev/null\necho MIRAGE_OK\n")
            if (RootProps.runSu(script.toString())?.contains("MIRAGE_OK") != true) return null
        }
        return ImportResult(n, skipped, older, damaged)
    }

    // ---------------------------------------------------------------- password-locked archive

    private val MAGIC = "MIRAGE1".toByteArray()

    private fun keys(pw: CharArray, salt: ByteArray): Pair<javax.crypto.spec.SecretKeySpec, javax.crypto.spec.SecretKeySpec> {
        val k = javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(javax.crypto.spec.PBEKeySpec(pw, salt, 120000, 512)).encoded
        return javax.crypto.spec.SecretKeySpec(k.copyOfRange(0, 32), "AES") to javax.crypto.spec.SecretKeySpec(k.copyOfRange(32, 64), "HmacSHA256")
    }

    /** Pure (unit-tested): AES-256-CTR + HMAC-SHA256 (encrypt-then-MAC), streamed, key from the password. */
    fun encrypt(input: java.io.InputStream, out: java.io.OutputStream, pw: CharArray) {
        val rnd = java.security.SecureRandom()
        val salt = ByteArray(16).also { rnd.nextBytes(it) }; val iv = ByteArray(16).also { rnd.nextBytes(it) }
        val (ek, mk) = keys(pw, salt)
        val c = javax.crypto.Cipher.getInstance("AES/CTR/NoPadding").apply { init(javax.crypto.Cipher.ENCRYPT_MODE, ek, javax.crypto.spec.IvParameterSpec(iv)) }
        val mac = javax.crypto.Mac.getInstance("HmacSHA256").apply { init(mk) }
        out.write(MAGIC); out.write(salt); out.write(iv); mac.update(salt); mac.update(iv)
        val buf = ByteArray(65536)
        while (true) {
            val n = input.read(buf); if (n < 0) break
            val e = c.update(buf, 0, n) ?: continue
            mac.update(e); out.write(e)
        }
        c.doFinal()?.let { if (it.isNotEmpty()) { mac.update(it); out.write(it) } }
        out.write(mac.doFinal()); out.flush()
    }

    /** Pure (unit-tested): false = wrong password or damaged file (nothing usable was written then). */
    fun decrypt(input: java.io.InputStream, out: java.io.OutputStream, pw: CharArray): Boolean {
        val head = ByteArray(MAGIC.size + 32)
        if (readFully(input, head) != head.size || !head.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)) return false
        val salt = head.copyOfRange(MAGIC.size, MAGIC.size + 16); val iv = head.copyOfRange(MAGIC.size + 16, MAGIC.size + 32)
        val (ek, mk) = keys(pw, salt)
        val c = javax.crypto.Cipher.getInstance("AES/CTR/NoPadding").apply { init(javax.crypto.Cipher.DECRYPT_MODE, ek, javax.crypto.spec.IvParameterSpec(iv)) }
        val mac = javax.crypto.Mac.getInstance("HmacSHA256").apply { init(mk) }
        mac.update(salt); mac.update(iv)
        // keep the last 32 bytes back: they are the tag
        val buf = ByteArray(65536); var tail = ByteArray(0)
        while (true) {
            val n = input.read(buf); if (n < 0) break
            val all = tail + buf.copyOfRange(0, n)
            if (all.size <= 32) { tail = all; continue }
            val body = all.copyOfRange(0, all.size - 32); tail = all.copyOfRange(all.size - 32, all.size)
            mac.update(body); c.update(body)?.let { out.write(it) }
        }
        c.doFinal()?.let { out.write(it) }
        out.flush()
        return tail.size == 32 && java.security.MessageDigest.isEqual(mac.doFinal(), tail)
    }

    private fun readFully(i: java.io.InputStream, b: ByteArray): Int {
        var o = 0
        while (o < b.size) { val n = i.read(b, o, b.size - o); if (n < 0) break; o += n }
        return o
    }

    private fun su(cmd: String): Process = ProcessBuilder("su", "-c", cmd).start()

    /** Locks an export folder into Download/Mirage/<ts>.mirage with a password (the plain folder is removed). */
    fun lock(ctx: Context, folder: String, pw: CharArray): Boolean {
        val ts = folder.substringAfterLast('/')
        if (!Regex("^[0-9]{8}-[0-9]{6}$").matches(ts)) return false
        val tmp = File(ctx.cacheDir, "$ts.mirage")
        val p = su("tar -cf - -C '$DIR' '$ts'")
        tmp.outputStream().buffered().use { o -> p.inputStream.use { encrypt(it, o, pw) } }
        if (p.waitFor() != 0) { tmp.delete(); return false }
        tmp.setReadable(true, false)
        val ok = RootProps.runSu("mv '${tmp.absolutePath}' '$DIR/$ts.mirage' && rm -rf '$DIR/$ts' && chown 1023:1023 '$DIR/$ts.mirage' && echo MIRAGE_OK\n")?.contains("MIRAGE_OK") == true
        tmp.delete()
        return ok
    }

    /** Unlocks Download/Mirage/<ts>.mirage back to its folder. False = wrong password. */
    fun unlock(ctx: Context, name: String, pw: CharArray): Boolean {
        val ts = name.removeSuffix(".mirage")
        if (!Regex("^[0-9]{8}-[0-9]{6}$").matches(ts)) return false
        val tmp = File(ctx.cacheDir, "$ts.tar")
        val p = su("cat '$DIR/$ts.mirage'")
        val ok = tmp.outputStream().buffered().use { o -> p.inputStream.use { decrypt(it, o, pw) } }
        p.waitFor()
        if (!ok) { tmp.delete(); return false }
        tmp.setReadable(true, false)
        val r = RootProps.runSu("tar -xf '${tmp.absolutePath}' -C '$DIR' && echo MIRAGE_OK\n")?.contains("MIRAGE_OK") == true
        tmp.delete()
        return r
    }
}
