package com.devicespoof.module

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Sandbox profiles: one app can hold several profiles, each a separate account on the phone, with
 * its own app data and its own frozen fake identity.
 *
 *  - Data: the profile in use lives at the app's real data paths; the others are parked, untouched,
 *    under /data/adb/mirage/sandbox/<pkg>/<id>/. Switching is a rename on the same /data partition
 *    (instant, nothing copied), done through root with the app force-stopped.
 *  - Identity: each profile keeps its own field map; the active one is the app's own profile
 *    (app_blobs[pkg]) with "_profile" = its id, which also gives it its own Keystore aliases.
 *  - "p0" is the app's original data (Main).
 */
object Profiles {
    const val KEY = "app_profiles"
    const val BLOBS_KEY = "app_profile_blobs"
    const val SANDBOX = "/data/adb/mirage/sandbox"
    private val SAFE_PKG = Regex("^[A-Za-z0-9._]{2,200}$")
    private val SAFE_ID = Regex("^p[0-9]{1,4}$")

    data class Profile(val id: String, val name: String)
    data class AppProfiles(val active: String, val next: Int, val list: List<Profile>)

    // ---------------------------------------------------------------- storage

    private fun root(ctx: Context): JSONObject = try {
        JSONObject(SpoofSchema.prefs(ctx).getString(KEY, "{}") ?: "{}")
    } catch (_: Throwable) { JSONObject() }

    private fun blobs(ctx: Context): JSONObject = try {
        JSONObject(SpoofSchema.prefs(ctx).getString(BLOBS_KEY, "{}") ?: "{}")
    } catch (_: Throwable) { JSONObject() }

    fun get(ctx: Context, pkg: String): AppProfiles? {
        val o = root(ctx).optJSONObject(pkg) ?: return null
        val arr = o.optJSONArray("list") ?: return null
        val list = (0 until arr.length()).mapNotNull { i ->
            arr.optJSONObject(i)?.let { Profile(it.optString("id"), it.optString("name")) }
        }.filter { SAFE_ID.matches(it.id) }
        if (list.isEmpty()) return null
        return AppProfiles(o.optString("active", list[0].id), o.optInt("next", list.size), list)
    }

    fun put(ctx: Context, pkg: String, ap: AppProfiles) {
        val r = root(ctx)
        val arr = JSONArray()
        for (p in ap.list) arr.put(JSONObject().put("id", p.id).put("name", p.name))
        r.put(pkg, JSONObject().put("active", ap.active).put("next", ap.next).put("list", arr))
        SpoofSchema.prefs(ctx).edit().putString(KEY, r.toString()).commit()
    }

    fun remove(ctx: Context, pkg: String) {
        val r = root(ctx); r.remove(pkg)
        SpoofSchema.prefs(ctx).edit().putString(KEY, r.toString()).commit()
    }

    fun apps(ctx: Context): Set<String> {
        val r = root(ctx); val out = HashSet<String>()
        val it = r.keys(); while (it.hasNext()) out.add(it.next())
        return out
    }

    fun fieldsOf(ctx: Context, pkg: String, id: String): Map<String, String>? {
        val raw = blobs(ctx).optString("$pkg/$id", "")
        if (raw.isEmpty()) return null
        return try {
            val f = JSONObject(raw)
            val m = LinkedHashMap<String, String>()
            val it = f.keys(); while (it.hasNext()) { val k = it.next(); m[k] = f.optString(k) }
            m
        } catch (_: Throwable) { null }
    }

    fun putFields(ctx: Context, pkg: String, id: String, fields: Map<String, String>?) {
        val b = blobs(ctx)
        if (fields == null) b.remove("$pkg/$id")
        else {
            val f = JSONObject()
            for ((k, v) in fields) if (!k.startsWith("_") && v.isNotEmpty()) f.put(k, v)
            b.put("$pkg/$id", f)
        }
        SpoofSchema.prefs(ctx).edit().putString(BLOBS_KEY, b.toString()).commit()
    }

    /** Pure (unit-tested): a new profile entry with the next free id. */
    fun added(ap: AppProfiles, name: String): AppProfiles {
        var n = ap.next.coerceAtLeast(1)
        while (ap.list.any { it.id == "p$n" }) n++
        return ap.copy(next = n + 1, list = ap.list + Profile("p$n", name))
    }

    /** Pure (unit-tested): a profile's identity rerolled from a base: same model and country, new IDs. */
    fun rerolled(base: Map<String, String>): LinkedHashMap<String, String> =
        linkedMapOf("android_id" to Rand.androidId()).also { m -> base["gps_lat"]?.let { m["gps_lat"] = it }; base["gps_lon"]?.let { m["gps_lon"] = it } }

    /** Old full reroll (every device ID), kept for reference by tests. */
    fun rerolledFull(base: Map<String, String>): LinkedHashMap<String, String> {
        val m = LinkedHashMap(base.filterKeys { !it.startsWith("_") })
        fun re(k: String, v: () -> String) { if (m.containsKey(k)) m[k] = v() }
        re("android_id") { Rand.androidId() }
        re("imei") { Gen.imeiFor(m["brand"]) }
        re("imei2") { Gen.imeiFor(m["brand"]) }
        re("meid") { Rand.meid() }
        re("serial") { Gen.serialFor(m["brand"]) }
        re("wifi_mac") { Rand.mac() }
        re("bt_mac") { Rand.mac() }
        re("eid") { Rand.eid() }
        m["sim_operator"]?.takeIf { it.length >= 5 }?.let { op -> re("subscriber_id") { Rand.imsi(op) } }
        m["sim2_operator"]?.takeIf { it.length >= 5 }?.let { op -> re("subscriber_id2") { Rand.imsi(op) } }
        // Always a fresh Android ID and IMEI even when the base had none: each profile is its own device
        if (!m.containsKey("android_id")) m["android_id"] = Rand.androidId()
        if (!m.containsKey("imei")) m["imei"] = Gen.imeiFor(m["brand"])
        return m
    }

    // ---------------------------------------------------------------- root data switch

    fun safe(pkg: String, vararg ids: String): Boolean = SAFE_PKG.matches(pkg) && ids.all { SAFE_ID.matches(it) }

    /**
     * Pure (unit-tested): the root script that parks [from]'s data and brings [to]'s in.
     * Owner, mode and SELinux label are read from the live data dir first, so a fresh profile's
     * empty dirs and data from an older install of the app get the right ones. Any failed move is
     * rolled back, so the app is never left without its data dir.
     */
    fun switchScript(pkg: String, from: String, to: String): String {
        require(safe(pkg, from, to))
        return """
P='$pkg'; S='$SANDBOX/$pkg'; FROM='$from'; TO='$to'
D='/data/user/0/'"${'$'}P"; E='/data/user_de/0/'"${'$'}P"; X='/data/media/0/Android/data/'"${'$'}P"; O='/data/media/0/Android/obb/'"${'$'}P"; MD='/data/media/0/Android/media/'"${'$'}P"
[ -d "${'$'}D" ] || { echo "MIRAGE_ERR app data missing"; exit 1; }
U=${'$'}(stat -c %u "${'$'}D"); G=${'$'}(stat -c %g "${'$'}D"); M=${'$'}(stat -c %a "${'$'}D"); C=${'$'}(stat -c %C "${'$'}D")
if [ -d "${'$'}E" ]; then EU=${'$'}(stat -c %u "${'$'}E"); EG=${'$'}(stat -c %g "${'$'}E"); EM=${'$'}(stat -c %a "${'$'}E"); EC=${'$'}(stat -c %C "${'$'}E"); else EU=${'$'}U; EG=${'$'}G; EM=${'$'}M; EC=${'$'}C; fi
XU=""; [ -d "${'$'}X" ] && { XU=${'$'}(stat -c %u "${'$'}X"); XG=${'$'}(stat -c %g "${'$'}X"); XC=${'$'}(stat -c %C "${'$'}X"); }
am force-stop "${'$'}P"; sleep 0.3
mkdir -p "${'$'}S/${'$'}FROM" "${'$'}S/${'$'}TO"; chmod 700 /data/adb/mirage "$SANDBOX" "${'$'}S" 2>/dev/null
# swap <name> <path> <need-dir>
swap() {
  n="${'$'}1"; d="${'$'}2"
  if [ -e "${'$'}d" ]; then mv "${'$'}d" "${'$'}S/${'$'}FROM/${'$'}n" || return 1; fi
  if [ -e "${'$'}S/${'$'}TO/${'$'}n" ]; then
    mv "${'$'}S/${'$'}TO/${'$'}n" "${'$'}d" || { mv "${'$'}S/${'$'}FROM/${'$'}n" "${'$'}d"; return 1; }
  elif [ "${'$'}3" = 1 ]; then
    mkdir -p "${'$'}d" || { mv "${'$'}S/${'$'}FROM/${'$'}n" "${'$'}d"; return 1; }
  fi
  return 0
}
# fix <path> <uid> <gid> <mode> <context>: only when the owner is not the app (fresh dir or reinstall)
fix() {
  [ -e "${'$'}1" ] || return 0
  if [ "${'$'}(stat -c %u "${'$'}1")" != "${'$'}2" ]; then chown -R "${'$'}2:${'$'}3" "${'$'}1"; chmod "${'$'}4" "${'$'}1"; chcon -R "${'$'}5" "${'$'}1" 2>/dev/null; fi
  return 0
}
swap data "${'$'}D" 1 || { echo "MIRAGE_ERR data move failed"; exit 1; }
swap de "${'$'}E" 1 || { echo "MIRAGE_ERR device storage move failed"; exit 1; }
swap ext "${'$'}X" 0 || echo "MIRAGE_WARN shared storage not moved"
swap obb "${'$'}O" 0 || echo "MIRAGE_WARN obb not moved"
swap media "${'$'}MD" 0 || echo "MIRAGE_WARN media not moved"
# the incoming profile starts with clean caches (nothing cached from another profile)
rm -rf "${'$'}D/cache/"* "${'$'}D/code_cache/"* 2>/dev/null
fix "${'$'}D" "${'$'}U" "${'$'}G" "${'$'}M" "${'$'}C"
fix "${'$'}E" "${'$'}EU" "${'$'}EG" "${'$'}EM" "${'$'}EC"
[ -n "${'$'}XU" ] && fix "${'$'}X" "${'$'}XU" "${'$'}XG" 771 "${'$'}XC"
[ -n "${'$'}XU" ] && fix "${'$'}O" "${'$'}XU" "${'$'}XG" 771 "${'$'}XC"
[ -n "${'$'}XU" ] && fix "${'$'}MD" "${'$'}XU" "${'$'}XG" 771 "${'$'}XC"
# verify: the live data dir belongs to the app again
[ "${'$'}(stat -c %u "${'$'}D")" = "${'$'}U" ] || { echo "MIRAGE_ERR verify failed"; exit 1; }
echo MIRAGE_OK
""".trimStart()
    }

    /** Pure (unit-tested): root script that deletes one parked profile's data. */
    fun deleteScript(pkg: String, id: String): String {
        require(safe(pkg, id) && id != "p0")
        return "rm -rf '$SANDBOX/$pkg/$id'\necho MIRAGE_OK\n"
    }

    // ---------------------------------------------------------------- switch + open (shortcuts, launcher icon)

    const val EXTRA_PKG = "mirage_pkg"
    const val EXTRA_ID = "mirage_profile"
    /** Set on every launch Mirage itself makes, so the launch router lets it through. */
    const val EXTRA_VIA = "mirage_via"

    /** Layered identity: a profile owns only these; everything else comes from the system-wide phone profile. */
    val APP_LEVEL = setOf("android_id", "gps_lat", "gps_lon")

    /** Prefix of per-profile overrides set in the app page's ID editor (empty = from the phone profile). */
    const val OWN = "own."

    /** Keys the per-profile ID editor offers, in order: the profile's own keys, then optional overrides. */
    val EDITOR_KEYS = listOf("android_id", "gps_lat", "gps_lon", "own.imei", "own.imei2", "own.serial", "own.wifi_mac", "own.bt_mac")

    /** Pure (unit-tested): the system-wide fields with the profile's app-level values on top. */
    fun layered(system: Map<String, String>, profile: Map<String, String>, id: String): LinkedHashMap<String, String> {
        val f = LinkedHashMap(system)
        for ((k, v) in profile) if (k in APP_LEVEL && v.isNotEmpty()) f[k] = v
        // 30b: IDs the user set by hand for just this profile ("own.<key>"), over the phone profile
        for ((k, v) in profile) if (k.startsWith(OWN) && v.isNotEmpty()) f[k.removePrefix(OWN)] = v
        f["_profile"] = id
        return f
    }

    private fun systemFields(ctx: Context): Map<String, String> {
        val sp = SpoofSchema.prefs(ctx); val m = LinkedHashMap<String, String>()
        for (d in SpoofSchema.fields) if (sp.getBoolean(SpoofSchema.onKey(d.key), false)) (sp.getString(SpoofSchema.valKey(d.key), "") ?: "").trim().let { if (it.isNotEmpty()) m[d.key] = it }
        return m
    }

    /** Writes [id]'s identity as the app's own blob (with "_profile") in local prefs. */
    fun activate(ctx: Context, pkg: String, id: String) {
        val sp = SpoofSchema.prefs(ctx)
        val f = layered(systemFields(ctx), fieldsOf(ctx, pkg, id) ?: emptyMap(), id)
        val targets = sp.getStringSet(SpoofSchema.TARGETS_KEY, emptySet()) ?: emptySet()
        val map = try { JSONObject(sp.getString(SpoofSchema.APP_BLOBS_KEY, "{}") ?: "{}") } catch (_: Throwable) { JSONObject() }
        map.put(pkg, SpoofSchema.makeBlob(f, targets))
        sp.edit().putString(SpoofSchema.APP_BLOBS_KEY, map.toString()).commit()
    }

    /** Re-layers every sandboxed app's blob on the current system-wide identity (after the phone profile changed). */
    fun relayerAll(ctx: Context) {
        for (pkg in apps(ctx)) get(ctx, pkg)?.let { activate(ctx, pkg, it.active) }
    }

    /**
     * Pure (unit-tested): which app profile [pkg]'s data should be when a phone profile goes live.
     * [mapped] = the profile this phone profile used last time, [exists] = the app's profile ids,
     * [usedByOthers] = ids other phone profiles hold for this app. Null = make a new one.
     */
    fun pickFor(mapped: String?, exists: Collection<String>, usedByOthers: Collection<String>): String? = when {
        mapped != null && mapped in exists -> mapped
        "p0" !in usedByOthers -> "p0"
        else -> null
    }

    /** Blocking: swaps the app's data to [id] (if not already), activates and publishes. Null = ok, else the error. */
    fun switchNow(ctx: Context, pkg: String, id: String): String? {
        val ap = get(ctx, pkg) ?: return "no profiles"
        if (ap.list.none { it.id == id }) return "profile deleted"
        if (id != ap.active) {
            val out = RootProps.runSu(switchScript(pkg, ap.active, id)) ?: return "root"
            if (!out.contains("MIRAGE_OK")) return Regex("MIRAGE_ERR (.*)").find(out)?.groupValues?.get(1) ?: out.takeLast(120)
            put(ctx, pkg, ap.copy(active = id))
        }
        activate(ctx, pkg, id)
        // the module service binds a moment after a cold start
        for (i in 0 until 20) { if (RemotePrefs.publishFromLocal(ctx)) break; Thread.sleep(100) }
        return null
    }

    /** Pins a home-screen shortcut that opens [pkg] in profile [id], labelled with the profile's name. */
    fun pinShortcut(ctx: Context, pkg: String, id: String, name: String): Boolean = try {
        val sm = ctx.getSystemService(android.content.pm.ShortcutManager::class.java)
        val d = ctx.packageManager.getApplicationIcon(pkg)
        val bmp = android.graphics.Bitmap.createBitmap(192, 192, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        d.setBounds(0, 0, 192, 192); d.draw(c)
        // small Mirage dot so profile icons stand apart from the app's own
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        paint.color = 0xFF7C4DFF.toInt(); c.drawCircle(160f, 160f, 30f, paint)
        paint.color = 0xFFFFFFFF.toInt(); paint.textSize = 36f; paint.textAlign = android.graphics.Paint.Align.CENTER
        paint.isFakeBoldText = true; c.drawText("M", 160f, 173f, paint)
        val i = android.content.Intent(ctx, ProfileLaunchActivity::class.java).setAction(android.content.Intent.ACTION_VIEW)
            .putExtra(EXTRA_PKG, pkg).putExtra(EXTRA_ID, id)
        val info = android.content.pm.ShortcutInfo.Builder(ctx, "$pkg/$id").setShortLabel(name.take(24)).setLongLabel(name)
            .setIcon(android.graphics.drawable.Icon.createWithBitmap(bmp)).setIntent(i).build()
        sm != null && sm.isRequestPinShortcutSupported && sm.requestPinShortcut(info, null)
    } catch (_: Throwable) { false }

    /** Pure (unit-tested): which profile a launcher tap should open. Null = let it through as is. */
    fun routeFor(activeInBlob: String?, viaMirage: Boolean, isLauncherTap: Boolean): String? =
        if (viaMirage || !isLauncherTap || activeInBlob.isNullOrEmpty() || activeInBlob == "p0") null else "p0"
}

/** No-UI trampoline: a profile shortcut (or the app's own icon while another profile is live) lands here. */
class ProfileLaunchActivity : android.app.Activity() {
    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        val pkg = intent?.getStringExtra(Profiles.EXTRA_PKG)
        val id = intent?.getStringExtra(Profiles.EXTRA_ID) ?: "p0"
        if (pkg == null || !Profiles.safe(pkg, id) || Profiles.get(this, pkg) == null) { finish(); return }
        val name = Profiles.get(this, pkg)?.list?.firstOrNull { it.id == id }?.name ?: id
        val app = applicationContext
        if (Profiles.get(this, pkg)?.active != id)
            android.widget.Toast.makeText(app, T("正在打开 $name…", "Opening $name…"), android.widget.Toast.LENGTH_SHORT).show()
        Thread {
            val err = try { Profiles.switchNow(app, pkg, id) } catch (t: Throwable) { t.toString() }
            runOnUiThread {
                if (err != null) android.widget.Toast.makeText(app, T("切换失败：$err", "Switch failed: $err"), android.widget.Toast.LENGTH_LONG).show()
                else packageManager.getLaunchIntentForPackage(pkg)?.let {
                    it.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK).putExtra(Profiles.EXTRA_VIA, true)
                    try { startActivity(it) } catch (_: Throwable) {}
                }
                finish()
            }
        }.start()
    }
}
