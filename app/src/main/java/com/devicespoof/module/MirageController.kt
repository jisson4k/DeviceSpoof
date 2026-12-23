package com.devicespoof.module

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.content.pm.ShortcutManager
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Arrays
import java.util.Date
import java.util.Locale

data class FieldState(
    val on: Boolean = false,
    val value: String = ""
)

data class ProfileSummary(
    val name: String,
    val brand: String,
    val model: String,
    val carrier: String,
    val countryIso: String,
    val timezone: String,
    val targetPackages: List<String>,
    val isLive: Boolean,
    val fieldsCount: Int
)

data class AppEntry(
    val pkg: String,
    val label: String,
    val isSystem: Boolean,
    val hasOwnProfile: Boolean,
    val hasSandboxProfiles: Boolean,
    val sandboxCount: Int,
    val activeProfileId: String?,
    val activeProfileName: String?
)

data class MonitorEventRow(
    val time: Long,
    val pkg: String,
    val profileId: String,
    val where: String,
    val key: String,
    val value: String,
    val count: Int
)

data class PendingProfileDelete(
    val name: String,
    val previousActive: String,
    val previousMaster: Boolean,
    val rawEntryJson: String
)

/**
 * Plain controller holding the business logic moved verbatim from MainActivity.kt.
 * Keeps every SharedPreferences key and JSON format identical to existing Mirage installs.
 */
class MirageController(private val appContext: Context) {

    val prefs: SharedPreferences = SpoofSchema.prefs(appContext)
    val targets = LinkedHashSet<String>()

    /** Currently edited app package override (null = phone profile). */
    var editingApp: String? = null

    /** Non-live phone profile currently open for editing (null = live active profile). */
    var viewingPhone: String? = null

    /** Snapshot of the live profile's targets while viewing a non-live profile. */
    val liveTargets = LinkedHashSet<String>()

    /** Last timezone auto-filled from locale. */
    var lastAutoTz: String? = null

    companion object {
        const val MASTER_KEY = "master_on"
        const val UI_THEME_KEY = "ui_theme"
        const val UI_OPEN_KEY = "ui_open"
        const val UI_SANDBOX_LAST_OPENED = "ui_sandbox_last_opened"
        const val PHONE_PROFILES_KEY = "phone_profiles"
        const val ROOT_PROPS_SIG_KEY = "root_props_sig"
        const val CARRIER_SIG_KEY = "carrier_sig"
    }

    init {
        L10n.init(appContext)
        targets.addAll(prefs.getStringSet(SpoofSchema.TARGETS_KEY, emptySet()) ?: emptySet())
    }

    // ------------------------------------------------------------------ theme & language

    fun isDarkTheme(): Boolean = prefs.getString(UI_THEME_KEY, "dark") != "light"

    fun setDarkTheme(dark: Boolean) {
        prefs.edit().putString(UI_THEME_KEY, if (dark) "dark" else "light").apply()
    }

    fun languageMode(): String = L10n.mode(appContext)

    fun setLanguageMode(mode: String) {
        L10n.setMode(appContext, mode)
    }

    fun isMasterOn(): Boolean = prefs.getBoolean(MASTER_KEY, true)

    fun setMasterOn(on: Boolean) {
        prefs.edit().putBoolean(MASTER_KEY, on).commit()
    }

    fun isSystemWide(): Boolean = prefs.getBoolean(SpoofSchema.SYSTEM_KEY, false)

    fun setSystemWide(on: Boolean) {
        prefs.edit().putBoolean(SpoofSchema.SYSTEM_KEY, on).commit()
    }

    fun isAutoScopeOn(): Boolean = AutoScope.isOn(appContext)

    fun setAutoScopeOn(on: Boolean) {
        prefs.edit().putBoolean(AutoScope.ON_KEY, on).commit()
    }

    fun getOpenGroups(): Set<String> =
        HashSet(prefs.getStringSet(UI_OPEN_KEY, emptySet()) ?: emptySet())

    fun toggleOpenGroup(group: String): Set<String> {
        val set = HashSet(prefs.getStringSet(UI_OPEN_KEY, emptySet()) ?: emptySet())
        if (group in set) set.remove(group) else set.add(group)
        prefs.edit().putStringSet(UI_OPEN_KEY, set).apply()
        return set
    }

    fun versionName(): String = try {
        appContext.packageManager.getPackageInfo(appContext.packageName, 0).versionName ?: ""
    } catch (_: Throwable) {
        ""
    }

    fun isInstalled(pkg: String): Boolean = try {
        appContext.packageManager.getApplicationInfo(pkg, 0)
        true
    } catch (_: Throwable) {
        false
    }

    fun appLabel(pkg: String): String = try {
        val pm = appContext.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    } catch (_: Throwable) {
        pkg
    }

    fun appLabelMap(): Map<String, String> = try {
        val pm = appContext.packageManager
        val intent = Intent(Intent.ACTION_MAIN, null).addCategory(Intent.CATEGORY_LAUNCHER)
        pm.queryIntentActivities(intent, 0)
            .associate { it.activityInfo.packageName to it.loadLabel(pm).toString() }
    } catch (_: Throwable) {
        emptyMap()
    }

    fun copyToClipboard(label: String, text: String) {
        if (text.isEmpty()) return
        val cm = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    // ------------------------------------------------------------------ sandbox last-opened (UI-only key)

    private fun lastOpenedRoot(): JSONObject = try {
        JSONObject(prefs.getString(UI_SANDBOX_LAST_OPENED, "{}") ?: "{}")
    } catch (_: Throwable) {
        JSONObject()
    }

    fun getLastOpened(pkg: String, id: String): Long =
        lastOpenedRoot().optLong("$pkg/$id", 0L)

    fun markLastOpened(pkg: String, id: String) {
        val r = lastOpenedRoot().put("$pkg/$id", System.currentTimeMillis())
        prefs.edit().putString(UI_SANDBOX_LAST_OPENED, r.toString()).apply()
    }

    // ------------------------------------------------------------------ saved fields & blobs

    /** The default profile's enabled fields, as saved. */
    fun savedDefaultFields(): LinkedHashMap<String, String> {
        val m = LinkedHashMap<String, String>()
        for (def in SpoofSchema.fields) {
            if (prefs.getBoolean(SpoofSchema.onKey(def.key), false)) {
                val v = (prefs.getString(SpoofSchema.valKey(def.key), "") ?: "").trim()
                if (v.isNotEmpty()) m[def.key] = v
            }
        }
        return m
    }

    /** Reads local per-app profile blobs map { pkg -> blob }. */
    fun appBlobs(): LinkedHashMap<String, String> {
        val result = LinkedHashMap<String, String>()
        try {
            val obj = JSONObject(prefs.getString(SpoofSchema.APP_BLOBS_KEY, "{}") ?: "{}")
            val it = obj.keys()
            while (it.hasNext()) {
                val k = it.next()
                val v = obj.optString(k, "")
                if (v.isNotBlank()) result[k] = v
            }
        } catch (_: Throwable) {
        }
        return result
    }

    fun mapToJson(map: Map<String, String>): String {
        val obj = JSONObject()
        for ((k, v) in map) obj.put(k, v)
        return obj.toString()
    }

    /** Writes the default blob and every app blob from what is saved and publishes them. */
    fun publishSaved(): Boolean {
        val sw = prefs.getBoolean(SpoofSchema.SYSTEM_KEY, false)
        val defaultBlob = SpoofSchema.makeBlob(savedDefaultFields(), targets, sw)
        val appJson = mapToJson(appBlobs())
        prefs.edit().putStringSet(SpoofSchema.TARGETS_KEY, HashSet(targets))
            .putString(SpoofSchema.BLOB_KEY, defaultBlob)
            .putString(SpoofSchema.APP_BLOBS_KEY, appJson).commit()
        val on = prefs.getBoolean(MASTER_KEY, true)
        return if (on) RemotePrefs.publish(defaultBlob, appJson)
        else RemotePrefs.publish(SpoofSchema.makeBlob(emptyMap(), emptySet()), "{}")
    }

    /** Makes [id] the app's own profile in the hook config (fields + its id). */
    fun activateBlob(pkg: String, id: String) {
        if (Profiles.fieldsOf(appContext, pkg, id) == null) {
            Profiles.putFields(appContext, pkg, id, Profiles.rerolled(savedDefaultFields()))
        }
        Profiles.activate(appContext, pkg, id)
    }

    /** First use: the app's current data and identity become profile "Main" (p0). */
    fun profilesInit(pkg: String): Profiles.AppProfiles {
        Profiles.get(appContext, pkg)?.let { return it }
        val own = appBlobs()[pkg]
        val base = try {
            val o = JSONObject(own ?: "").optJSONObject("fields")
            val m = LinkedHashMap<String, String>()
            if (o != null) {
                val it = o.keys()
                while (it.hasNext()) {
                    val k = it.next()
                    m[k] = o.optString(k)
                }
            }
            m
        } catch (_: Throwable) {
            LinkedHashMap()
        }
        val fields = if (base.isEmpty()) savedDefaultFields() else base
        val ap = Profiles.AppProfiles("p0", 1, listOf(Profiles.Profile("p0", T("主账号", "Main"))))
        Profiles.put(appContext, pkg, ap)
        Profiles.putFields(appContext, pkg, "p0", fields)
        activateBlob(pkg, "p0")
        if (targets.isNotEmpty() && pkg !in targets) targets.add(pkg)
        publishSaved()
        return ap
    }

    fun loadEditorFields(): LinkedHashMap<String, FieldState> {
        val result = LinkedHashMap<String, FieldState>()
        val pkg = editingApp
        val vp = viewingPhone
        if (pkg != null) {
            for (def in SpoofSchema.fields) result[def.key] = FieldState(false, "")
            val blob = appBlobs()[pkg]
            if (!blob.isNullOrBlank()) {
                try {
                    val fields = JSONObject(blob).optJSONObject("fields")
                    if (fields != null) {
                        val it = fields.keys()
                        while (it.hasNext()) {
                            val k = it.next()
                            val v = fields.optString(k, "")
                            if (result.containsKey(k)) {
                                result[k] = FieldState(v.isNotEmpty(), v)
                            }
                        }
                    }
                } catch (_: Throwable) {
                }
            }
        } else if (vp != null) {
            val f = phoneRoot().optJSONObject("list")?.optJSONObject(vp) ?: JSONObject()
            for (def in SpoofSchema.fields) {
                val v = f.optString(def.key, "")
                result[def.key] = FieldState(v.isNotEmpty(), v)
            }
        } else {
            for (def in SpoofSchema.fields) {
                val on = prefs.getBoolean(SpoofSchema.onKey(def.key), false)
                val v = prefs.getString(SpoofSchema.valKey(def.key), "") ?: ""
                result[def.key] = FieldState(on, v)
            }
        }
        lastAutoTz = result["timezone"]?.value?.trim()?.ifEmpty { null }
        return result
    }

    // ------------------------------------------------------------------ phone profiles

    fun phoneRoot(): JSONObject = try {
        JSONObject(prefs.getString(PHONE_PROFILES_KEY, "{}") ?: "{}")
    } catch (_: Throwable) {
        JSONObject()
    }

    fun activePhoneName(): String =
        phoneRoot().optString("active", T("默认", "Default"))

    fun ensureActiveProfileExists() {
        val r = phoneRoot()
        val active = r.optString("active", T("默认", "Default"))
        if (r.optJSONObject("list")?.has(active) != true) {
            storePhone(r, active)
        }
    }

    fun listPhoneProfiles(): List<ProfileSummary> {
        ensureActiveProfileExists()
        val r = phoneRoot()
        val active = r.optString("active", T("默认", "Default"))
        val list = r.optJSONObject("list") ?: JSONObject()
        val on = prefs.getBoolean(MASTER_KEY, true)
        val names = list.keys().asSequence().toList()
            .sortedBy { (if (it == active) "0" else "1") + it.lowercase() }
        return names.map { n ->
            val f = if (n == active) {
                JSONObject(savedDefaultFields() as Map<*, *>).put("_targets", JSONArray(targets.toList()))
            } else {
                list.optJSONObject(n) ?: JSONObject()
            }
            val tArr = f.optJSONArray("_targets")
            val tList = ArrayList<String>()
            if (tArr != null) {
                for (i in 0 until tArr.length()) {
                    val p = tArr.optString(i)
                    if (p.isNotEmpty() && p != appContext.packageName) tList.add(p)
                }
            }
            val count = SpoofSchema.fields.count { f.optString(it.key, "").isNotEmpty() }
            ProfileSummary(
                name = n,
                brand = f.optString("brand", ""),
                model = f.optString("model", ""),
                carrier = f.optString("sim_operator_name", ""),
                countryIso = f.optString("sim_country", ""),
                timezone = f.optString("timezone", ""),
                targetPackages = tList,
                isLive = n == active && on,
                fieldsCount = count
            )
        }
    }

    /** Saves the default identity as it is now under the active phone profile's name. */
    fun storePhone(r: JSONObject, name: String, fresh: Boolean = false) {
        val list = r.optJSONObject("list") ?: JSONObject()
        val apps = JSONObject()
        val had = r.optJSONObject("list")?.optJSONObject(name)?.optJSONObject("_apps")
        if (!fresh) {
            for (p in targets) {
                (Profiles.get(appContext, p)?.active ?: had?.optString(p, "")?.ifEmpty { null })
                    ?.let { apps.put(p, it) }
            }
        }
        list.put(
            name,
            JSONObject(savedDefaultFields() as Map<*, *>)
                .put("_targets", JSONArray(targets.toList()))
                .put("_apps", apps)
        )
        r.put("list", list).put("active", name)
        prefs.edit().putString(PHONE_PROFILES_KEY, r.toString()).commit()
    }

    /** Prepares targets & prefs when switching to phone profile [name]. Returns app binding plan. */
    fun usePhone(name: String, currentFields: Map<String, FieldState>): Pair<Set<String>, Set<String>> {
        saveAll(currentFields)
        val r = phoneRoot()
        storePhone(r, r.optString("active", T("默认", "Default")))
        val f = r.optJSONObject("list")?.optJSONObject(name) ?: return emptySet<String>() to emptySet()
        val e = prefs.edit()
        for (def in SpoofSchema.fields) {
            val v = f.optString(def.key, "")
            e.putBoolean(SpoofSchema.onKey(def.key), v.isNotEmpty())
                .putString(SpoofSchema.valKey(def.key), v)
        }
        e.commit()
        r.put("active", name)
        prefs.edit().putString(PHONE_PROFILES_KEY, r.toString()).commit()
        var add = emptySet<String>()
        var drop = emptySet<String>()
        f.optJSONArray("_targets")?.let { a ->
            val before = HashSet(targets)
            targets.clear()
            for (i in 0 until a.length()) targets.add(a.getString(i))
            add = targets - before
            drop = before - targets - Profiles.apps(appContext)
        }
        editingApp = null
        viewingPhone = null
        return add to drop
    }

    /**
     * Puts each app's data on the app profile this phone profile owns; makes one when another phone
     * profile holds it. Blocking call: run off main thread.
     */
    fun bindPhoneAppsBlocking(name: String): List<String> {
        val r = phoneRoot()
        val list = r.optJSONObject("list") ?: JSONObject()
        val me = list.optJSONObject(name) ?: JSONObject()
        val mine = me.optJSONObject("_apps") ?: JSONObject()
        val plan = LinkedHashMap<String, String>()
        val pkgs = (targets + Profiles.apps(appContext))
            .filter { it != appContext.packageName && Profiles.safe(it) && isInstalled(it) }
            .toSortedSet()
        for (pkg in pkgs) {
            if (pkg !in targets) {
                if (Profiles.get(appContext, pkg) != null) plan[pkg] = "p0"
                continue
            }
            val others = ArrayList<String>()
            for (k in list.keys().asSequence().toList()) {
                if (k != name) list.optJSONObject(k)?.let { o ->
                    val t = o.optJSONArray("_targets")
                    var has = false
                    if (t != null) for (i in 0 until t.length()) {
                        if (t.optString(i) == pkg) has = true
                    }
                    if (has) {
                        others.add(o.optJSONObject("_apps")?.optString(pkg, "")?.ifEmpty { null } ?: "p0")
                    }
                }
            }
            val exists = Profiles.get(appContext, pkg)?.list?.map { it.id } ?: listOf("p0")
            var id = Profiles.pickFor(mine.optString(pkg, "").ifEmpty { null }, exists, others)
            if (id == null) {
                val ap = Profiles.added(profilesInit(pkg), name)
                Profiles.put(appContext, pkg, ap)
                id = ap.list.last().id
                Profiles.putFields(appContext, pkg, id, Profiles.rerolled(savedDefaultFields()))
            }
            plan[pkg] = id
            mine.put(pkg, id)
        }
        me.put("_apps", mine)
        list.put(name, me)
        prefs.edit().putString(PHONE_PROFILES_KEY, phoneRoot().put("list", list).toString()).commit()
        val errs = ArrayList<String>()
        for ((pkg, id) in plan) {
            if (Profiles.get(appContext, pkg) == null) continue
            val e = try {
                Profiles.switchNow(appContext, pkg, id)
            } catch (t: Throwable) {
                t.toString()
            }
            if (e != null) errs.add("$pkg: $e")
        }
        return errs
    }

    fun renamePhone(oldName: String, newName: String): Boolean {
        val nn = newName.trim().take(40)
        if (nn.isEmpty() || nn == oldName) return false
        val cur = phoneRoot()
        val l = cur.optJSONObject("list") ?: JSONObject()
        if (l.has(nn)) return false
        val src = l.optJSONObject(oldName) ?: JSONObject()
        l.put(nn, src)
        l.remove(oldName)
        if (cur.optString("active") == oldName) cur.put("active", nn)
        prefs.edit().putString(PHONE_PROFILES_KEY, cur.put("list", l).toString()).commit()
        if (viewingPhone == oldName) viewingPhone = nn
        return true
    }

    fun duplicatePhone(name: String, copyName: String): Boolean {
        val nn = copyName.trim().take(40)
        if (nn.isEmpty()) return false
        val cur = phoneRoot()
        val l = cur.optJSONObject("list") ?: JSONObject()
        if (l.has(nn)) return false
        val src = l.optJSONObject(name) ?: JSONObject()
        // A copy gets its own app data (made when it goes live), never the original's
        l.put(nn, JSONObject(src.toString()).apply { remove("_apps") })
        prefs.edit().putString(PHONE_PROFILES_KEY, cur.put("list", l).toString()).commit()
        return true
    }

    fun prepareDeletePhone(name: String): PendingProfileDelete? {
        val cur = phoneRoot()
        val l = cur.optJSONObject("list") ?: return null
        val raw = l.optJSONObject(name)?.toString() ?: return null
        return PendingProfileDelete(
            name = name,
            previousActive = cur.optString("active", T("默认", "Default")),
            previousMaster = prefs.getBoolean(MASTER_KEY, true),
            rawEntryJson = raw
        )
    }

    fun removePhoneRecord(name: String) {
        val cur = phoneRoot()
        val l = cur.optJSONObject("list") ?: JSONObject()
        l.remove(name)
        prefs.edit().putString(PHONE_PROFILES_KEY, cur.put("list", l).toString()).commit()
    }

    fun restorePhoneRecord(pending: PendingProfileDelete) {
        val cur = phoneRoot()
        val l = cur.optJSONObject("list") ?: JSONObject()
        l.put(pending.name, JSONObject(pending.rawEntryJson))
        cur.put("list", l).put("active", pending.previousActive)
        prefs.edit()
            .putString(PHONE_PROFILES_KEY, cur.toString())
            .putBoolean(MASTER_KEY, pending.previousMaster)
            .commit()
    }

    fun profileAppsToWipe(name: String): List<Pair<String, String>> {
        val entry = phoneRoot().optJSONObject("list")?.optJSONObject(name) ?: return emptyList()
        val apps = entry.optJSONObject("_apps") ?: return emptyList()
        val out = ArrayList<Pair<String, String>>()
        val it = apps.keys()
        while (it.hasNext()) {
            val pkg = it.next()
            val id = apps.optString(pkg, "")
            if (pkg.isNotEmpty() && id.isNotEmpty() && id != "p0" && Profiles.safe(pkg, id)) {
                out.add(pkg to id)
            }
        }
        return out
    }

    // ------------------------------------------------------------------ validation & save

    fun validateGps(latText: String, lonText: String): Boolean {
        val laStr = latText.trim()
        val loStr = lonText.trim()
        if (laStr.isEmpty() && loStr.isEmpty()) return true
        val la = laStr.toDoubleOrNull()
        val lo = loStr.toDoubleOrNull()
        return la != null && la in -90.0..90.0 && lo != null && lo in -180.0..180.0
    }

    data class SaveOutcome(
        val ok: Boolean,
        val remoteOk: Boolean = true,
        val propsChanged: Boolean = false,
        val propsSig: String = "",
        val defaultFieldMap: Map<String, String> = emptyMap(),
        val systemWide: Boolean = false,
        val masterOn: Boolean = true,
        val isPhoneEdit: Boolean = false,
        val carrierChanged: Boolean = false,
        val errorMsg: String? = null
    )

    fun saveAll(fields: Map<String, FieldState>): SaveOutcome {
        val latText = fields["gps_lat"]?.value?.trim().orEmpty()
        val lonText = fields["gps_lon"]?.value?.trim().orEmpty()
        if (!validateGps(latText, lonText)) {
            return SaveOutcome(
                ok = false,
                errorMsg = T(
                    "GPS 坐标无效：纬度需在 -90 ~ 90、经度需在 -180 ~ 180（可点「地图选点」重新选择）",
                    "Invalid GPS: latitude must be -90 to 90 and longitude -180 to 180 (tap «Map» to pick again)"
                )
            )
        }

        // Auto-match timezone from locale before saving when user hasn't manually changed timezone
        val working = LinkedHashMap(fields)
        val localeTag = working["locale"]?.value?.trim().orEmpty()
        if (localeTag.isNotEmpty()) {
            val c = Presets.byLocale(localeTag)
            val tzState = working["timezone"]
            val curTz = tzState?.value?.trim().orEmpty()
            if (c != null && (curTz.isEmpty() || curTz == lastAutoTz)) {
                working["timezone"] = FieldState(true, c.timezone)
                lastAutoTz = c.timezone
            }
        }

        val vp = viewingPhone
        if (vp != null && editingApp == null) {
            val r = phoneRoot()
            val l = r.optJSONObject("list") ?: JSONObject()
            val old = l.optJSONObject(vp) ?: JSONObject()
            val o = JSONObject()
            for ((k, st) in working) {
                val v = st.value.trim()
                if (st.on && v.isNotEmpty()) o.put(k, v)
            }
            o.put("_targets", JSONArray(targets.toList()))
            old.optJSONObject("_apps")?.let { o.put("_apps", it) }
            l.put(vp, o)
            prefs.edit().putString(PHONE_PROFILES_KEY, r.put("list", l).toString()).commit()
            return SaveOutcome(ok = true, remoteOk = true, isPhoneEdit = false)
        }

        val fieldMap = LinkedHashMap<String, String>()
        val editor = prefs.edit()
        val pkg = editingApp
        if (pkg == null) {
            for ((key, st) in working) {
                val value = st.value.trim()
                editor.putBoolean(SpoofSchema.onKey(key), st.on)
                editor.putString(SpoofSchema.valKey(key), value)
                if (st.on && value.isNotEmpty()) fieldMap[key] = value
            }
        } else {
            for ((key, st) in working) {
                val value = st.value.trim()
                if (st.on && value.isNotEmpty()) fieldMap[key] = value
            }
        }
        editor.putStringSet(SpoofSchema.TARGETS_KEY, HashSet(targets))

        val defaultFieldMap = LinkedHashMap<String, String>()
        if (pkg == null) {
            defaultFieldMap.putAll(fieldMap)
        } else {
            for (def in SpoofSchema.fields) {
                if (prefs.getBoolean(SpoofSchema.onKey(def.key), false)) {
                    val v = (prefs.getString(SpoofSchema.valKey(def.key), "") ?: "").trim()
                    if (v.isNotEmpty()) defaultFieldMap[def.key] = v
                }
            }
        }

        val systemWide = prefs.getBoolean(SpoofSchema.SYSTEM_KEY, false)
        val defaultBlob = SpoofSchema.makeBlob(defaultFieldMap, targets, systemWide)
        editor.putString(SpoofSchema.BLOB_KEY, defaultBlob)

        val map = appBlobs()
        if (pkg != null) {
            val ap = Profiles.get(appContext, pkg)
            if (ap != null) {
                // One identity path for an app that has sandbox profiles: its app-level values plus
                // "own.*" overrides, layered on the phone profile by Profiles.activate(). The app editor
                // writes every field, so a non-app-level value is kept as own.<key> instead of being
                // written into the blob and dropped again by the next profile switch.
                val prev = Profiles.fieldsOf(appContext, pkg, ap.active).orEmpty()
                val fieldKeys = SpoofSchema.fields.mapTo(HashSet()) { it.key }
                val store = LinkedHashMap<String, String>()
                for ((k, v) in prev) {
                    if (k.startsWith(Profiles.OWN) && k.removePrefix(Profiles.OWN) !in fieldKeys) store[k] = v
                }
                for ((k, v) in fieldMap) {
                    if (k in Profiles.APP_LEVEL) store[k] = v else store[Profiles.OWN + k] = v
                }
                Profiles.putFields(appContext, pkg, ap.active, store)
                Profiles.activate(appContext, pkg, ap.active)
                appBlobs()[pkg]?.let { map[pkg] = it }
            } else {
                map[pkg] = SpoofSchema.makeBlob(fieldMap + ("_profile" to "p0"), targets)
            }
        }
        var appJson = mapToJson(map)
        editor.putString(SpoofSchema.APP_BLOBS_KEY, appJson)
        editor.commit()

        if (pkg == null) {
            Profiles.relayerAll(appContext)
            appJson = prefs.getString(SpoofSchema.APP_BLOBS_KEY, "{}") ?: "{}"
        }

        val on = prefs.getBoolean(MASTER_KEY, true)
        val remoteOk = if (on) RemotePrefs.publish(defaultBlob, appJson)
        else RemotePrefs.publish(SpoofSchema.makeBlob(emptyMap(), emptySet()), "{}")

        // Evaluate root props & carrier changes (executed off main thread by ViewModel)
        var propsChanged = false
        var propsSig = ""
        var carrierChanged = false
        if (pkg == null) {
            val props = if (systemWide && on) RootProps.propsFor(defaultFieldMap) else LinkedHashMap()
            propsSig = props.entries.joinToString("\n") { "${it.key}=${it.value}" }.hashCode().toString()
            val last = prefs.getString(ROOT_PROPS_SIG_KEY, null)
            val carrierKeys = SpoofSchema.fields
                .filter { it.group in setOf(SpoofSchema.G_SIM, SpoofSchema.G_SIM2, SpoofSchema.G_CELL, SpoofSchema.G_CELL2) }
                .map { it.key }
            val carrierSig = (if (systemWide && on) carrierKeys.joinToString("|") { defaultFieldMap[it].orEmpty() } else "off").hashCode().toString()
            val lastCarrier = prefs.getString(CARRIER_SIG_KEY, null)
            propsChanged = last != propsSig && !(last == null && props.isEmpty())
            carrierChanged = lastCarrier != null && lastCarrier != carrierSig
            prefs.edit().putString(CARRIER_SIG_KEY, carrierSig).apply()
            if (!propsChanged && last == null) {
                prefs.edit().putString(ROOT_PROPS_SIG_KEY, propsSig).apply()
            }
        }

        return SaveOutcome(
            ok = true,
            remoteOk = remoteOk,
            propsChanged = propsChanged,
            propsSig = propsSig,
            defaultFieldMap = defaultFieldMap,
            systemWide = systemWide,
            masterOn = on,
            isPhoneEdit = pkg == null,
            carrierChanged = carrierChanged
        )
    }

    fun markRootPropsSig(sig: String) {
        prefs.edit().putString(ROOT_PROPS_SIG_KEY, sig).apply()
    }

    // ------------------------------------------------------------------ generators & presets

    fun fmtCoord(v: Double): String = String.format(Locale.US, "%.6f", v)

    fun currentCountry(fields: Map<String, FieldState>): CountryProfile? {
        val tz = fields["timezone"]?.value?.trim().orEmpty()
        val iso = fields["sim_country"]?.value?.trim()?.lowercase().orEmpty()
        val loc = fields["locale"]?.value?.trim().orEmpty()
        return Presets.countries.firstOrNull { it.timezone == tz }
            ?: Presets.byIso(iso)
            ?: Presets.byLocale(loc)
    }

    fun applyModel(current: Map<String, FieldState>, preset: ModelPreset): LinkedHashMap<String, FieldState> {
        val next = LinkedHashMap(current)
        for ((k, v) in preset.toMap()) {
            next[k] = if (v.isNotEmpty()) FieldState(true, v) else FieldState(false, "")
        }
        next["imei"] = FieldState(true, Gen.imeiFor(preset.brand))
        next["imei2"] = FieldState(true, Gen.imeiFor(preset.brand))
        next["serial"] = FieldState(true, Gen.serialFor(preset.brand))
        return next
    }

    fun fillCells(current: Map<String, FieldState>, slot: Int): LinkedHashMap<String, FieldState> {
        val next = LinkedHashMap(current)
        for ((k, v) in Gen.cellFields(slot)) next[k] = FieldState(true, v)
        return next
    }

    fun fillSim(
        current: Map<String, FieldState>,
        slot: Int,
        c: CountryProfile,
        op: Pair<String, String>? = null
    ): LinkedHashMap<String, FieldState> {
        val next = LinkedHashMap(current)
        val (code, name) = op ?: (c.simOperator to c.operatorName)
        val s = if (slot == 2) "2" else ""
        next[if (slot == 2) "sim2_operator" else "sim_operator"] = FieldState(true, code)
        next[if (slot == 2) "sim2_operator_name" else "sim_operator_name"] = FieldState(true, name)
        next[if (slot == 2) "sim2_country" else "sim_country"] = FieldState(true, c.iso)
        next["subscriber_id$s"] = FieldState(true, Rand.imsi(code))
        next["sim_serial$s"] = FieldState(true, Rand.iccid(c.callingCode, code.drop(3)))
        next["phone_number$s"] = FieldState(true, Rand.phone(c))
        if (slot == 2) {
            for ((k, v) in Gen.cellFields(2)) next[k] = FieldState(true, v)
            next["eid"] = FieldState(true, Rand.eid())
        }
        return next
    }

    fun fillMobile(
        current: Map<String, FieldState>,
        c: CountryProfile,
        op: Pair<String, String>? = null
    ): LinkedHashMap<String, FieldState> {
        val next = fillSim(current, 1, c, op)
        next["timezone"] = FieldState(true, c.timezone)
        next["locale"] = FieldState(true, c.locale)
        lastAutoTz = c.timezone
        if (c.lat != 0.0 || c.lon != 0.0) {
            next["gps_lat"] = FieldState(true, fmtCoord(c.lat))
            next["gps_lon"] = FieldState(true, fmtCoord(c.lon))
        }
        for ((k, v) in Gen.cellFields(1)) next[k] = FieldState(true, v)
        return next
    }

    fun applyCountry(
        current: Map<String, FieldState>,
        c: CountryProfile,
        op1: Pair<String, String>? = null
    ): LinkedHashMap<String, FieldState> {
        val first = op1 ?: c.operators.firstOrNull()
        val next = fillMobile(current, c, first)
        val second = c.operators.firstOrNull { it != first } ?: first
        val out = fillSim(next, 2, c, second)
        out["wifi_ssid"] = FieldState(true, Rand.ssid())
        out["wifi_bssid"] = FieldState(true, Rand.mac())
        return out
    }

    fun applyLocale(current: Map<String, FieldState>, tag: String): Pair<LinkedHashMap<String, FieldState>, CountryProfile?> {
        val next = LinkedHashMap(current)
        next["locale"] = FieldState(true, tag)
        val c = Presets.byLocale(tag)
        if (c != null) {
            next["timezone"] = FieldState(true, c.timezone)
            lastAutoTz = c.timezone
        }
        return next to c
    }

    fun randomAll(current: Map<String, FieldState>): LinkedHashMap<String, FieldState>? {
        val all = Presets.allModels(appContext)
        if (all.isEmpty()) return null
        val preset = all.random()
        val next = applyModel(current, preset)
        next["android_id"] = FieldState(true, Rand.androidId())
        next["imei"] = FieldState(true, Gen.imeiFor(preset.brand))
        next["imei2"] = FieldState(true, Gen.imeiFor(preset.brand))
        next["meid"] = FieldState(true, Rand.meid())
        next["eid"] = FieldState(true, Rand.eid())
        next["serial"] = FieldState(true, Gen.serialFor(preset.brand))
        next["wifi_mac"] = FieldState(true, Rand.mac())
        next["wifi_bssid"] = FieldState(true, Rand.mac())
        next["wifi_ssid"] = FieldState(true, Rand.ssid())
        next["bt_mac"] = FieldState(true, Rand.mac())
        val country = Presets.countries.random()
        return applyCountry(next, country, country.operators.randomOrNull())
    }

    fun hasGenerator(key: String): Boolean = when (key) {
        "android_id", "imei", "imei2", "meid", "eid", "serial",
        "wifi_mac", "wifi_bssid", "bt_mac", "wifi_ssid",
        "subscriber_id", "subscriber_id2",
        "cell_tac", "cell_ci", "cell_pci", "cell_earfcn",
        "cell2_tac", "cell2_ci", "cell2_pci", "cell2_earfcn" -> true
        else -> false
    }

    fun generateField(key: String, fields: Map<String, FieldState>): LinkedHashMap<String, FieldState>? {
        fun cur(k: String) = fields[k]?.value?.trim().orEmpty()
        return when (key) {
            "android_id" -> LinkedHashMap(fields).apply { put(key, FieldState(true, Rand.androidId())) }
            "imei", "imei2" -> LinkedHashMap(fields).apply { put(key, FieldState(true, Gen.imeiFor(cur("brand")))) }
            "meid" -> LinkedHashMap(fields).apply { put(key, FieldState(true, Rand.meid())) }
            "eid" -> LinkedHashMap(fields).apply { put(key, FieldState(true, Rand.eid())) }
            "serial" -> LinkedHashMap(fields).apply { put(key, FieldState(true, Gen.serialFor(cur("brand")))) }
            "wifi_mac", "wifi_bssid", "bt_mac" -> LinkedHashMap(fields).apply { put(key, FieldState(true, Rand.mac())) }
            "wifi_ssid" -> LinkedHashMap(fields).apply { put(key, FieldState(true, Rand.ssid())) }
            "subscriber_id" -> cur("sim_operator").takeIf { it.length >= 5 }?.let { op ->
                LinkedHashMap(fields).apply { put(key, FieldState(true, Rand.imsi(op))) }
            }
            "subscriber_id2" -> cur("sim2_operator").takeIf { it.length >= 5 }?.let { op ->
                LinkedHashMap(fields).apply { put(key, FieldState(true, Rand.imsi(op))) }
            }
            "cell_tac", "cell_ci", "cell_pci", "cell_earfcn" -> fillCells(fields, 1)
            "cell2_tac", "cell2_ci", "cell2_pci", "cell2_earfcn" -> fillCells(fields, 2)
            else -> null
        }
    }

    fun groupSummary(group: String, fields: Map<String, FieldState>): String {
        fun v(k: String): String = fields[k]?.let { if (it.on) it.value.trim() else "" }.orEmpty()
        val on = SpoofSchema.fields.count { it.group == group && v(it.key).isNotEmpty() }
        val off = T("未开启", "off")
        val text = when (group) {
            SpoofSchema.G_BUILD -> listOf(v("brand"), v("model")).filter { it.isNotEmpty() }.joinToString(" ")
            SpoofSchema.G_ID -> v("imei").let { if (it.isEmpty()) "" else "IMEI $it" }
            SpoofSchema.G_NET -> listOf(v("wifi_ssid"), v("wifi_mac")).filter { it.isNotEmpty() }.joinToString(" · ")
            SpoofSchema.G_SIM -> listOf(v("sim_operator_name"), v("sim_country").uppercase()).filter { it.isNotEmpty() }.joinToString(" · ")
            SpoofSchema.G_SIM2 -> listOf(v("sim2_operator_name"), v("sim2_country").uppercase()).filter { it.isNotEmpty() }.joinToString(" · ")
                .ifEmpty { if (on == 0 && v("sim_operator_name").isNotEmpty()) T("跟随 SIM 1", "follows SIM 1") else "" }
            SpoofSchema.G_CELL -> v("cell_tac").let { if (it.isEmpty()) "" else "TAC $it · CI ${v("cell_ci")}" }
            SpoofSchema.G_CELL2 -> v("cell2_tac").let { if (it.isEmpty()) "" else "TAC $it · CI ${v("cell2_ci")}" }
                .ifEmpty { if (v("cell_tac").isNotEmpty()) T("跟随 SIM 1", "follows SIM 1") else "" }
            SpoofSchema.G_SYS -> listOf(v("timezone"), v("locale")).filter { it.isNotEmpty() }.joinToString(" · ")
            SpoofSchema.G_HW -> listOf(v("soc_model"), v("gpu"), v("ram_gb").let { if (it.isEmpty()) "" else "$it GB" }).filter { it.isNotEmpty() }.joinToString(" · ")
            else -> ""
        }
        val count = if (on > 0) T("$on 项", "$on on") else off
        return if (text.isEmpty()) count else "$text  ·  $count"
    }

    // ------------------------------------------------------------------ apps & sandbox

    fun installedLauncherApps(): List<AppEntry> {
        val pm = appContext.packageManager
        val intent = Intent(Intent.ACTION_MAIN, null).addCategory(Intent.CATEGORY_LAUNCHER)
        val own = appBlobs().keys
        val withProfiles = Profiles.apps(appContext)
        return try {
            pm.queryIntentActivities(intent, 0)
                .map { it.activityInfo }
                .distinctBy { it.packageName }
                .filter { it.packageName != appContext.packageName }
                .map { ai ->
                    val pkg = ai.packageName
                    val ap = Profiles.get(appContext, pkg)
                    val sys = (ai.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                    AppEntry(
                        pkg = pkg,
                        label = ai.loadLabel(pm).toString(),
                        isSystem = sys,
                        hasOwnProfile = pkg in own,
                        hasSandboxProfiles = pkg in withProfiles,
                        sandboxCount = ap?.list?.size ?: 0,
                        activeProfileId = ap?.active,
                        activeProfileName = ap?.list?.firstOrNull { it.id == ap.active }?.name
                    )
                }
                .sortedBy { it.label.lowercase() }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    @Suppress("DEPRECATION")
    fun allInstalledAppsForExclude(): List<AppEntry> {
        val pm = appContext.packageManager
        val own = appBlobs().keys
        return try {
            pm.getInstalledApplications(0)
                .filter { it.packageName != appContext.packageName && it.packageName !in AutoScope.FIXED }
                .map { ai ->
                    val pkg = ai.packageName
                    val ap = Profiles.get(appContext, pkg)
                    val sys = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                    AppEntry(
                        pkg = pkg,
                        label = ai.loadLabel(pm).toString(),
                        isSystem = sys,
                        hasOwnProfile = pkg in own,
                        hasSandboxProfiles = ap != null,
                        sandboxCount = ap?.list?.size ?: 0,
                        activeProfileId = ap?.active,
                        activeProfileName = ap?.list?.firstOrNull { it.id == ap.active }?.name
                    )
                }
                .sortedBy { it.label.lowercase() }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun removeFromCurrentProfile(pkg: String) {
        targets.remove(pkg)
        val vp = viewingPhone
        if (vp != null) {
            val r = phoneRoot()
            val l = r.optJSONObject("list") ?: JSONObject()
            val entry = l.optJSONObject(vp) ?: JSONObject()
            entry.put("_targets", JSONArray(targets.toList()))
            l.put(vp, entry)
            prefs.edit().putString(PHONE_PROFILES_KEY, r.put("list", l).toString()).commit()
        } else {
            prefs.edit().putStringSet(SpoofSchema.TARGETS_KEY, HashSet(targets)).commit()
            storePhone(phoneRoot(), activePhoneName())
            publishSaved()
        }
    }

    fun removeAppBlocking(pkg: String, wipeData: Boolean): String? {
        val ap = Profiles.get(appContext, pkg)
        var err: String? = null
        if (ap != null && ap.active != "p0") {
            err = Profiles.switchNow(appContext, pkg, "p0")
        }
        if (err == null && ap != null) {
            if (wipeData) {
                for (p in ap.list) {
                    if (p.id != "p0") RootProps.runSu(Profiles.deleteScript(pkg, p.id))
                }
            }
            try {
                appContext.getSystemService(ShortcutManager::class.java)
                    ?.disableShortcuts(ap.list.map { "$pkg/${it.id}" })
            } catch (_: Throwable) {
            }
            for (p in ap.list) Profiles.putFields(appContext, pkg, p.id, null)
            Profiles.remove(appContext, pkg)
        }
        if (err == null) AutoScope.release(appContext, pkg)
        return err
    }

    fun finalizeRemoveApp(pkg: String) {
        val m = appBlobs()
        m.remove(pkg)
        prefs.edit().putString(SpoofSchema.APP_BLOBS_KEY, mapToJson(m)).commit()
        targets.remove(pkg)
        if (editingApp == pkg) editingApp = null
        publishSaved()
    }

    fun switchSandboxBlocking(pkg: String, targetId: String): String? {
        val ap = Profiles.get(appContext, pkg) ?: return T("未找到配置", "Profile not found")
        if (targetId != ap.active && ap.list.none { it.id == targetId }) return T("未找到配置", "Profile not found")
        // A sandbox is always a target: without this the app's blob is never served to it.
        // An empty target list means "every app in scope", so it must stay empty.
        if (targets.isNotEmpty() && pkg !in targets) {
            targets.add(pkg)
            prefs.edit().putStringSet(SpoofSchema.TARGETS_KEY, HashSet(targets)).commit()
            storePhone(phoneRoot(), activePhoneName())
            publishSaved()
        }
        // Data swap + stamp + identity + verified publish, all through one path
        return Profiles.switchNow(appContext, pkg, targetId)
    }

    /**
     * Called after [switchSandboxBlocking] succeeded: the data, the identity and the published config
     * are already in place there. Keep only the UI-side bookkeeping (no disk I/O on the main thread).
     */
    fun commitSandboxSwitch(pkg: String, id: String) {
        markLastOpened(pkg, id)
    }

    /** Blocking publish that waits for the LSPosed service: false = the UI must say a restart is needed. */
    fun publishSavedBlocking(): Boolean = publishSaved() || RemotePrefs.publishFromLocalRetry(appContext)

    fun deleteSandboxBlocking(pkg: String, id: String, wipeData: Boolean): Boolean {
        if (!wipeData) return true
        val out = RootProps.runSu(Profiles.deleteScript(pkg, id))
        return out?.contains("MIRAGE_OK") == true
    }

    fun commitSandboxDelete(pkg: String, id: String) {
        val cur = Profiles.get(appContext, pkg) ?: return
        Profiles.put(appContext, pkg, cur.copy(list = cur.list.filter { it.id != id }))
        Profiles.putFields(appContext, pkg, id, null)
        // the code stays in the used set: a code is never handed out twice (item G)
        Codes.forgetProfile(appContext, pkg, id)
        Profiles.syncBoot(appContext)
    }

    fun addSandboxProfile(pkg: String, name: String): Profiles.Profile? {
        val cur = Profiles.get(appContext, pkg) ?: return null
        val clean = name.trim().take(40).ifEmpty { "$pkg-${cur.list.size + 1}" }
        val next = Profiles.added(cur, clean)
        val created = next.list.last()
        // 6.0.0 (G): every new app profile gets its own unused 3-digit code
        Codes.profile(appContext, pkg, created.id)
        Profiles.put(appContext, pkg, next)
        Profiles.putFields(
            appContext,
            pkg,
            created.id,
            Profiles.rerolled(Profiles.fieldsOf(appContext, pkg, cur.active) ?: savedDefaultFields())
        )
        return created
    }

    fun renameSandboxProfile(pkg: String, id: String, name: String) {
        val clean = name.trim().take(40)
        if (clean.isEmpty()) return
        val cur = Profiles.get(appContext, pkg) ?: return
        Profiles.put(
            appContext,
            pkg,
            cur.copy(list = cur.list.map { if (it.id == id) it.copy(name = clean) else it })
        )
    }

    /** Shortcut label = full name (item G), e.g. tiktok-ABC-123-456, shortened for the launcher. */
    fun pinShortcut(pkg: String, id: String, name: String): Boolean =
        Profiles.pinShortcut(appContext, pkg, id, fullName(pkg, id))

    /** Full name of one app profile (item G), e.g. `tiktok-ABC-123-456`. */
    fun fullName(pkg: String, id: String): String = try {
        Codes.name(appContext, pkg, id, appLabel(pkg), activePhoneName())
    } catch (_: Throwable) {
        id
    }

    /**
     * 6.0.0 (G) migration: gives a short code to every existing phone profile, app and app profile,
     * once. Safe to call on every start: existing codes are kept.
     */
    fun migrateCodes() {
        try {
            val phones = listPhoneProfiles().map { it.name }
            val apps = Profiles.apps(appContext)
            val profiles = ArrayList<Triple<String, String, String>>()
            for (pkg in apps) Profiles.get(appContext, pkg)?.list?.forEach { profiles.add(Triple(pkg, it.id, it.name)) }
            Codes.migrate(appContext, phones, apps, profiles)
        } catch (_: Throwable) {
        }
    }

    /** 6.0.0 (D): one repair action - scope, config, slots and hot reload. Blocking. */
    fun relinkBlocking(): Relink.Out =
        Relink.relink(appContext, LinkedHashSet(targets) + Profiles.apps(appContext))

    /**
     * 6.0.0 (E.10): an app that Mirage keeps in scope and that has no profiles yet gets its Main
     * profile (p0) and its app code, so a newly installed app is usable at once.
     */
    fun adoptNewApp(pkg: String) {
        if (!Profiles.safe(pkg)) return
        profilesInit(pkg)
        Codes.app(appContext, pkg)
    }

    fun launchApp(pkg: String): Boolean {
        val li = appContext.packageManager.getLaunchIntentForPackage(pkg) ?: return false
        li.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            appContext.startActivity(li)
            true
        } catch (_: Throwable) {
            false
        }
    }

    // ------------------------------------------------------------------ status / root / backup

    fun checkRootBlocking(): Pair<Boolean, Boolean> {
        val out = RootProps.runSu(
            "id -u\n[ -d ${RootProps.MOD_DIR} ] && [ ! -f ${RootProps.MOD_DIR}/disable ] && echo MIRAGE_PROPS\necho MIRAGE_OK\n"
        )
        val rooted = out != null && out.contains("MIRAGE_OK")
        val props = out?.contains("MIRAGE_PROPS") == true
        return rooted to props
    }

    fun exportBlocking(pw: CharArray?): Pair<String?, Boolean> {
        val labels = appLabelMap()
        var out = try {
            Backup.export(appContext, labels)
        } catch (_: Throwable) {
            null
        }
        var locked = false
        if (out != null && pw != null) {
            locked = try {
                Backup.lock(appContext, out, pw)
            } catch (_: Throwable) {
                false
            }
            Arrays.fill(pw, ' ')
            if (!locked) out = null
        }
        return out to locked
    }

    fun listBackupsBlocking(): List<String> = try {
        Backup.list()
    } catch (_: Throwable) {
        emptyList()
    }

    data class ImportOutcome(val badPassword: Boolean, val result: Backup.ImportResult?)

    fun importBlocking(pick: String, pw: CharArray?): ImportOutcome {
        var folder = pick
        var bad = false
        if (pick.endsWith(".mirage")) {
            folder = pick.removeSuffix(".mirage")
            bad = !(try {
                Backup.unlock(appContext, pick, pw ?: CharArray(0))
            } catch (_: Throwable) {
                false
            })
            pw?.let { Arrays.fill(it, ' ') }
        }
        val r = if (bad) null else try {
            Backup.import(appContext, folder)
        } catch (_: Throwable) {
            null
        }
        if (!bad && pick.endsWith(".mirage")) {
            RootProps.runSu("rm -rf '${Backup.DIR}/$folder'\necho MIRAGE_OK\n")
        }
        return ImportOutcome(bad, r)
    }

    fun formatAgo(ms: Long): String {
        if (ms <= 0L) return ""
        val s = ((System.currentTimeMillis() - ms) / 1000).coerceAtLeast(0)
        return when {
            s < 60 -> T("${s} 秒前", "${s}s ago")
            s < 3600 -> T("${s / 60} 分钟前", "${s / 60}m ago")
            s < 86400 -> T("${s / 3600} 小时前", "${s / 3600}h ago")
            else -> T("${s / 86400} 天前", "${s / 86400}d ago")
        }
    }

    fun groupName(g: String): String = when (g) {
        "build" -> T("机型", "Model")
        "hw" -> T("硬件/网页", "Hardware/web")
        "ids" -> T("标识", "IDs")
        "sim" -> "SIM"
        "towers" -> T("基站", "Towers")
        "net" -> T("网络", "Network")
        "location" -> T("位置", "Location")
        else -> g
    }

    fun fieldLabel(key: String): String =
        SpoofSchema.fields.firstOrNull { it.key == key }?.label ?: key

    fun formatClock(ms: Long): String =
        SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(ms))

    fun excludeCount(): Int =
        AutoScope.excludes(appContext).count { isInstalled(it) }
}
