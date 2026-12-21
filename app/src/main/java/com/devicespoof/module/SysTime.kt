package com.devicespoof.module

import android.content.Context

/**
 * The phone's real time zone follows the active profile while system-wide is on, so the status bar
 * clock and date change with it. The user's own zone (and auto time zone setting) is saved the first
 * time and put back when Mirage or system-wide is off. Runs through root.
 */
object SysTime {
    private const val REAL_TZ = "real_tz"
    private const val REAL_AUTO = "real_auto_tz"
    private const val APPLIED = "tz_applied"
    private val SAFE_TZ = Regex("^[A-Za-z]+(/[A-Za-z0-9_+\\-]+){0,2}$")

    /** Pure (unit-tested): a zone id safe to put in a shell line. */
    fun valid(tz: String?): Boolean = !tz.isNullOrEmpty() && tz.length <= 64 && SAFE_TZ.matches(tz)

    /** Pure (unit-tested): sets the system zone; prints the zone the system then reports. */
    fun setScript(tz: String, auto: String?): String {
        require(valid(tz))
        val a = if (auto == "1") "1" else "0"
        return """
settings put global auto_time_zone $a
cmd time_zone_detector suggest_manual_time_zone --zone_id '$tz' >/dev/null 2>&1
[ "${'$'}(getprop persist.sys.timezone)" = '$tz' ] || setprop persist.sys.timezone '$tz'
echo "MIRAGE_TZ=${'$'}(getprop persist.sys.timezone)"
""".trimStart()
    }

    const val READ_SCRIPT = "echo \"MIRAGE_TZ=\$(getprop persist.sys.timezone)\"\necho \"MIRAGE_AUTO=\$(settings get global auto_time_zone)\"\n"

    /** Pure (unit-tested): reads a KEY=value line from script output. */
    fun parse(out: String?, key: String): String? =
        out?.lineSequence()?.firstOrNull { it.startsWith("$key=") }?.substringAfter("=")?.trim()?.takeIf { it.isNotEmpty() && it != "null" }

    /** Blocking. Applies [tz] when [on], else restores the user's own zone. Returns null when nothing ran or ok. */
    fun sync(ctx: Context, on: Boolean, tz: String?): String? {
        val sp = SpoofSchema.prefs(ctx)
        val applied = sp.getString(APPLIED, null)
        if (on && valid(tz)) {
            if (applied == tz) return null
            if (sp.getString(REAL_TZ, null) == null) {
                val cur = RootProps.runSu(READ_SCRIPT) ?: return "root"
                val real = parse(cur, "MIRAGE_TZ") ?: return "read"
                sp.edit().putString(REAL_TZ, real).putString(REAL_AUTO, parse(cur, "MIRAGE_AUTO") ?: "1").commit()
            }
            val out = RootProps.runSu(setScript(tz!!, "0")) ?: return "root"
            if (parse(out, "MIRAGE_TZ") != tz) return "zone not taken"
            sp.edit().putString(APPLIED, tz).commit()
            return null
        }
        val real = sp.getString(REAL_TZ, null) ?: return null
        if (!valid(real)) { sp.edit().remove(REAL_TZ).remove(REAL_AUTO).remove(APPLIED).commit(); return null }
        RootProps.runSu(setScript(real, sp.getString(REAL_AUTO, "1"))) ?: return "root"
        sp.edit().remove(REAL_TZ).remove(REAL_AUTO).remove(APPLIED).commit()
        return null
    }
}
