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

    /**
     * Pure (unit-tested): sets the system zone; prints the zone the system then reports.
     * The global setting, the detector and the property are all set, and the value is re-checked a few
     * times, because the time-zone detector can put its own zone back right after a change.
     */
    fun setScript(tz: String, auto: String?): String {
        require(valid(tz))
        val a = if (auto == "1") "1" else "0"
        return """
settings put global auto_time_zone $a
settings put global time_zone '$tz'
for i in 1 2 3 4 5; do
  cmd time_zone_detector suggest_manual_time_zone --zone_id '$tz' >/dev/null 2>&1
  [ "${'$'}(getprop persist.sys.timezone)" = '$tz' ] || setprop persist.sys.timezone '$tz'
  [ "${'$'}(getprop persist.sys.timezone)" = '$tz' ] && break
  sleep 1
done
echo "MIRAGE_TZ=${'$'}(getprop persist.sys.timezone)"
""".trimStart()
    }

    /**
     * Pure (unit-tested): the boot script that keeps a locked zone after a reboot. APatch and Magisk
     * run every script in /data/adb/service.d after boot, so the locked zone is set again before the
     * user can look at the clock, and the detector is held off for the first two minutes.
     */
    fun bootScript(tz: String): String {
        require(valid(tz))
        return """
#!/system/bin/sh
# Mirage: keep the locked time zone after a reboot. Written by the Mirage app.
until [ "${'$'}(getprop sys.boot_completed)" = "1" ]; do sleep 1; done
settings put global auto_time_zone 0
settings put global time_zone '$tz'
setprop persist.sys.timezone '$tz'
for i in 3 5 10 20 30; do
  cmd time_zone_detector suggest_manual_time_zone --zone_id '$tz' >/dev/null 2>&1
  [ "${'$'}(getprop persist.sys.timezone)" = '$tz' ] || setprop persist.sys.timezone '$tz'
  sleep ${'$'}i
done
echo "${'$'}(date) mirage tz '$tz'" >> /data/adb/mirage/tz.log
exit 0
""".trimStart()
    }

    const val BOOT_DIR = "/data/adb/service.d"
    const val BOOT_SCRIPT = "$BOOT_DIR/99-mirage-tz.sh"

    /** Writes (or removes) the boot script through root. Blocking. */
    fun writeBootScript(tz: String?): Boolean {
        val cmd = if (tz != null && valid(tz)) {
            val b64 = android.util.Base64.encodeToString(bootScript(tz).toByteArray(), android.util.Base64.NO_WRAP)
            "mkdir -p '$BOOT_DIR' /data/adb/mirage\n" +
                "printf '%s' '$b64' | base64 -d > '$BOOT_SCRIPT'\n" +
                "chmod 755 '$BOOT_SCRIPT'\nchown 0:0 '$BOOT_SCRIPT'\necho MIRAGE_OK\n"
        } else {
            "rm -f '$BOOT_SCRIPT'\necho MIRAGE_OK\n"
        }
        return RootProps.runSu(cmd)?.contains("MIRAGE_OK") == true
    }

    const val READ_SCRIPT = "echo \"MIRAGE_TZ=\$(getprop persist.sys.timezone)\"\necho \"MIRAGE_AUTO=\$(settings get global auto_time_zone)\"\n"

    /** Pure (unit-tested): reads a KEY=value line from script output. */
    fun parse(out: String?, key: String): String? =
        out?.lineSequence()?.firstOrNull { it.startsWith("$key=") }?.substringAfter("=")?.trim()?.takeIf { it.isNotEmpty() && it != "null" }

    /**
     * Blocking. Applies [tz] when [on], else restores the user's own zone. Returns null when nothing ran or ok.
     * When a zone is locked it also writes the boot script, so the zone comes back after a reboot, and it
     * re-applies the zone when the live value drifted (the phone's detector or the network changed it).
     */
    fun sync(ctx: Context, on: Boolean, tz: String?): String? {
        val sp = SpoofSchema.prefs(ctx)
        val applied = sp.getString(APPLIED, null)
        if (on && valid(tz)) {
            if (applied == tz) {
                // the lock is on: check that the phone still reports the locked zone
                val live = parse(RootProps.runSu(READ_SCRIPT), "MIRAGE_TZ")
                if (live == tz) {
                    writeBootScript(tz)
                    return null
                }
            }
            if (sp.getString(REAL_TZ, null) == null) {
                val cur = RootProps.runSu(READ_SCRIPT) ?: return "root"
                val real = parse(cur, "MIRAGE_TZ") ?: return "read"
                sp.edit().putString(REAL_TZ, real).putString(REAL_AUTO, parse(cur, "MIRAGE_AUTO") ?: "1").commit()
            }
            val out = RootProps.runSu(setScript(tz!!, "0")) ?: return "root"
            if (parse(out, "MIRAGE_TZ") != tz) return "zone not taken"
            sp.edit().putString(APPLIED, tz).commit()
            writeBootScript(tz)
            return null
        }
        writeBootScript(null)
        val real = sp.getString(REAL_TZ, null) ?: return null
        if (!valid(real)) { sp.edit().remove(REAL_TZ).remove(REAL_AUTO).remove(APPLIED).commit(); return null }
        RootProps.runSu(setScript(real, sp.getString(REAL_AUTO, "1"))) ?: return "root"
        sp.edit().remove(REAL_TZ).remove(REAL_AUTO).remove(APPLIED).commit()
        return null
    }
}
