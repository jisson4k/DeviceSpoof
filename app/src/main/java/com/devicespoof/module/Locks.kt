package com.devicespoof.module

import android.content.Context
import org.json.JSONObject

/**
 * Settings locks (todo 27e): Language and Time. A lock fixes that value for the WHOLE phone (the real
 * system locale / time zone are set through root) and wins over every profile and app profile, so the
 * user always reads the phone and always has the right time, whatever region a profile fakes.
 * Also carries the data guard flag (todo 27f): when mobile data failed with fake towers, only real apps
 * keep getting fake towers and the data plumbing reads the real network.
 */
object Locks {
    private const val TZ_ON = "lock_tz_on"
    private const val TZ = "lock_tz"
    private const val LOC_ON = "lock_loc_on"
    private const val LOC = "lock_loc"
    private const val GUARD = "tw_apps"
    private const val MON = "mon"
    private val SAFE_TAG = Regex("^[A-Za-z]{2,3}(-[A-Za-z0-9]{2,8}){0,3}$")

    /** Pure (unit-tested): a language tag safe for a shell line. */
    fun validTag(tag: String?): Boolean = !tag.isNullOrEmpty() && tag.length <= 35 && SAFE_TAG.matches(tag)

    fun tzOn(ctx: Context) = SpoofSchema.prefs(ctx).getBoolean(TZ_ON, false)
    fun tzValue(ctx: Context): String = SpoofSchema.prefs(ctx).getString(TZ, "") ?: ""
    fun locOn(ctx: Context) = SpoofSchema.prefs(ctx).getBoolean(LOC_ON, false)
    fun locValue(ctx: Context): String = SpoofSchema.prefs(ctx).getString(LOC, "") ?: ""

    /** The locked zone, or null when the Time lock is off / empty. */
    fun tz(ctx: Context): String? = tzValue(ctx).takeIf { tzOn(ctx) && SysTime.valid(it) }

    /** The locked language tag, or null when the Language lock is off / empty. */
    fun locale(ctx: Context): String? = locValue(ctx).takeIf { locOn(ctx) && validTag(it) }

    fun guard(ctx: Context) = SpoofSchema.prefs(ctx).getBoolean(GUARD, false)

    /** Live monitor flag: only true while the Live monitor screen is open (off by default). */
    fun monitorOn(ctx: Context) = SpoofSchema.prefs(ctx).getBoolean(MON, false)

    fun setTz(ctx: Context, on: Boolean, tz: String) {
        SpoofSchema.prefs(ctx).edit().putBoolean(TZ_ON, on).putString(TZ, tz.trim()).commit()
        RemotePrefs.locksJson = json(ctx)
    }

    fun setLocale(ctx: Context, on: Boolean, tag: String) {
        SpoofSchema.prefs(ctx).edit().putBoolean(LOC_ON, on).putString(LOC, tag.trim()).commit()
        RemotePrefs.locksJson = json(ctx)
    }

    fun setGuard(ctx: Context, on: Boolean) {
        SpoofSchema.prefs(ctx).edit().putBoolean(GUARD, on).commit()
        RemotePrefs.locksJson = json(ctx)
    }

    fun setMonitor(ctx: Context, on: Boolean) {
        SpoofSchema.prefs(ctx).edit().putBoolean(MON, on).commit()
        RemotePrefs.locksJson = json(ctx)
    }

    /** Keys a lock currently owns (the editor greys them out). */
    fun lockedKeys(ctx: Context): Set<String> = buildSet {
        if (tz(ctx) != null) add("timezone")
        if (locale(ctx) != null) add("locale")
    }

    fun json(ctx: Context): String = make(tz(ctx), locale(ctx), guard(ctx), monitorOn(ctx)).toString()

    /** Pure (unit-tested). */
    fun make(tz: String?, locale: String?, guard: Boolean, mon: Boolean = false): JSONObject = JSONObject().apply {
        if (tz != null) put("timezone", tz)
        if (locale != null) put("locale", locale)
        if (guard) put("_tw_apps", "1")
        if (mon) put("_mon", "1")
    }

    /** Pure (unit-tested): the locks win over a profile's own values. */
    fun overlay(fields: MutableMap<String, String>, locks: JSONObject) {
        for (k in listOf("timezone", "locale", "_tw_apps", "_mon")) {
            val v = locks.optString(k, "")
            if (v.isNotEmpty()) fields[k] = v
        }
    }

    /** Editor view: locked rows show the lock's value, switched on. */
    fun applyToEditor(ctx: Context, m: Map<String, FieldState>): LinkedHashMap<String, FieldState> {
        val out = LinkedHashMap(m)
        tz(ctx)?.let { out["timezone"] = FieldState(true, it) }
        locale(ctx)?.let { out["locale"] = FieldState(true, it) }
        return out
    }
}

/**
 * Real system language through root (Language lock). The user's own language is saved the first time
 * and put back when the lock goes off. Uses LocaleTool via app_process (CHANGE_CONFIGURATION as root),
 * with persist.sys.locale as the fallback that applies after a reboot.
 */
object SysLocale {
    private const val REAL = "real_locale"
    private const val APPLIED = "locale_applied"

    /** Pure (unit-tested). */
    fun setScript(apk: String, tag: String): String {
        require(Locks.validTag(tag))
        return """
app_process -Djava.class.path='$apk' /system/bin com.devicespoof.module.LocaleTool '$tag' 2>&1
[ "${'$'}(getprop persist.sys.locale)" = '$tag' ] || setprop persist.sys.locale '$tag'
echo "MIRAGE_LOC=${'$'}(getprop persist.sys.locale)"
""".trimStart()
    }

    const val READ_SCRIPT = "echo \"MIRAGE_LOC=\$(getprop persist.sys.locale)\"\necho \"MIRAGE_SYSLOC=\$(settings get system system_locales)\"\n"

    /** Blocking. Applies [tag] when non-null, else restores the user's own language. Null = ok / nothing to do. */
    fun sync(ctx: Context, tag: String?): String? {
        val sp = SpoofSchema.prefs(ctx)
        val apk = ctx.applicationInfo.sourceDir
        if (tag != null) {
            if (sp.getString(APPLIED, null) == tag) return null
            if (sp.getString(REAL, null) == null) {
                val cur = RootProps.runSu(READ_SCRIPT) ?: return "root"
                val real = SysTime.parse(cur, "MIRAGE_LOC") ?: SysTime.parse(cur, "MIRAGE_SYSLOC")?.substringBefore(',')
                    ?: java.util.Locale.getDefault().toLanguageTag()
                sp.edit().putString(REAL, real).commit()
            }
            val out = RootProps.runSu(setScript(apk, tag)) ?: return "root"
            if (SysTime.parse(out, "MIRAGE_LOC") != tag) return "language not taken"
            sp.edit().putString(APPLIED, tag).commit()
            return null
        }
        val real = sp.getString(REAL, null) ?: return null
        if (Locks.validTag(real)) RootProps.runSu(setScript(apk, real)) ?: return "root"
        sp.edit().remove(REAL).remove(APPLIED).commit()
        return null
    }
}

/**
 * Root helper run through app_process (never in the app): sets the system language like Settings does.
 *   app_process -Djava.class.path=<apk> /system/bin com.devicespoof.module.LocaleTool <tag>
 */
object LocaleTool {
    @JvmStatic
    fun main(args: Array<String>) {
        try {
            val tag = args.getOrNull(0) ?: run { println("MIRAGE_ERR no tag"); return }
            val list = android.os.LocaleList.forLanguageTags(tag)
            try {
                Class.forName("com.android.internal.app.LocalePicker")
                    .getMethod("updateLocales", android.os.LocaleList::class.java).invoke(null, list)
                println("MIRAGE_OK picker")
                return
            } catch (t: Throwable) {
                println("picker: ${t.cause ?: t}")
            }
            val am = Class.forName("android.app.ActivityManager").getMethod("getService").invoke(null)
            val cfg = am.javaClass.getMethod("getConfiguration").invoke(am) as android.content.res.Configuration
            cfg.setLocales(list)
            try { cfg.javaClass.getField("userSetLocale").setBoolean(cfg, true) } catch (_: Throwable) {}
            try {
                am.javaClass.getMethod("updatePersistentConfigurationWithAttribution",
                    android.content.res.Configuration::class.java, String::class.java, String::class.java)
                    .invoke(am, cfg, "com.android.shell", null)
            } catch (_: NoSuchMethodException) {
                am.javaClass.getMethod("updatePersistentConfiguration", android.content.res.Configuration::class.java).invoke(am, cfg)
            }
            println("MIRAGE_OK am")
        } catch (t: Throwable) {
            println("MIRAGE_ERR ${t.javaClass.simpleName}: ${t.cause ?: t.message}")
        }
    }
}
