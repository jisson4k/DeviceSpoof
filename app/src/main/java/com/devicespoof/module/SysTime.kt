package com.devicespoof.module

import android.content.Context

/**
 * The phone's real time zone follows the active profile while system-wide is on, so the status bar
 * clock and date change with it. The user's own zone (and auto time zone setting) is saved the first
 * time and put back when Mirage or system-wide is off. Runs through root.
 *
 * 6.1.2: the boot script checks for itself whether Mirage is still installed and the lock flag file
 * is still there. If not, it puts the phone back on automatic time and deletes itself, so an
 * uninstalled Mirage can never keep the zone locked across a reboot.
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
     * Pure (unit-tested): put the phone back on automatic time, right now. Used when the Time lock
     * goes off, when Mirage's master switch goes off, on Reset, and by the boot script when Mirage is
     * gone. The persist.sys.timezone override is deleted where resetprop exists; otherwise network
     * time takes over again because auto_time_zone is 1.
     */
    fun restoreScript(): String = """
settings put global auto_time_zone 1
settings put global auto_time 1
if command -v resetprop >/dev/null 2>&1; then
  resetprop --delete persist.sys.timezone >/dev/null 2>&1
fi
echo "MIRAGE_TZ_RESTORED=${'$'}(settings get global auto_time_zone)"
""".trimStart()

    const val BOOT_DIR = "/data/adb/service.d"
    /** Flag file: present only while the user's Time lock is on. Its absence means "no lock". */
    const val FLAG = "/data/adb/mirage/tz.lock"

    /**
     * Pure (unit-tested): each edition writes its own boot script, so Mirage 6 and Mirage KM never
     * delete or overwrite each other's file.
     */
    fun scriptName(pkg: String): String =
        if (pkg == KM_PKG) "99-mirage-km-tz.sh" else "99-mirage-tz.sh"

    fun bootPath(pkg: String): String = "$BOOT_DIR/${scriptName(pkg)}"

    private const val KM_PKG = "app.mirage.zh.km"

    /**
     * Pure (unit-tested): the boot script that keeps a locked zone after a reboot. APatch and Magisk
     * run every script in /data/adb/service.d after boot. The script first checks that Mirage is still
     * installed and that the lock flag is still there; when either is missing it restores automatic
     * time and deletes itself.
     */
    fun bootScript(tz: String, pkg: String = "app.mirage.zh"): String {
        require(valid(tz))
        val self = bootPath(pkg)
        return """
#!/system/bin/sh
# Mirage: keep the locked time zone after a reboot. Written by the Mirage app.
until [ "${'$'}(getprop sys.boot_completed)" = "1" ]; do sleep 1; done
# 6.1.2 self-check: Mirage uninstalled or the lock flag gone -> automatic time, then delete this script.
if [ -z "${'$'}(pm path $pkg 2>/dev/null)" ] || [ ! -f $FLAG ]; then
${restoreScript().prependIndent("  ")}
  rm -f $self
  echo "${'$'}(date) mirage tz restored (no app or no lock)" >> /data/adb/mirage/tz.log
  exit 0
fi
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

    /**
     * Writes the boot script and the lock flag, or removes both. Blocking.
     * The script name follows the edition's own package.
     */
    fun writeBootScript(ctx: Context, tz: String?): Boolean {
        val pkg = ctx.packageName
        val script = bootPath(pkg)
        val cmd = if (tz != null && valid(tz)) {
            val b64 = android.util.Base64.encodeToString(bootScript(tz, pkg).toByteArray(), android.util.Base64.NO_WRAP)
            "mkdir -p '$BOOT_DIR' /data/adb/mirage\n" +
                "printf '%s' '$b64' | base64 -d > '$script'\n" +
                "chmod 755 '$script'\nchown 0:0 '$script'\n" +
                "printf '%s' '$tz' > '$FLAG'\n" +
                "chmod 644 '$FLAG'\n" +
                "echo MIRAGE_OK\n"
        } else {
            "rm -f '$script' '$FLAG'\necho MIRAGE_OK\n"
        }
        return RootProps.runSu(cmd)?.contains("MIRAGE_OK") == true
    }

    const val READ_SCRIPT = "echo \"MIRAGE_TZ=\$(getprop persist.sys.timezone)\"\necho \"MIRAGE_AUTO=\$(settings get global auto_time_zone)\"\n"

    /** Pure (unit-tested): reads a KEY=value line from script output. */
    fun parse(out: String?, key: String): String? =
        out?.lineSequence()?.firstOrNull { it.startsWith("$key=") }?.substringAfter("=")?.trim()?.takeIf { it.isNotEmpty() && it != "null" }

    /**
     * The shell that puts the phone back on the user's own time: the boot script and flag go away, the
     * locked zone is released, and the saved real zone (when known) is set again with auto time on.
     */
    fun offScript(real: String?, auto: String?): String {
        val head = restoreScript()
        if (real == null || !valid(real)) return head
        return head + setScript(real, auto ?: "1")
    }

    /**
     * Blocking. Applies [tz] when [requested], else restores the user's own zone at once (no reboot).
     * Returns null when nothing ran or ok.
     */
    fun sync(ctx: Context, requested: Boolean, tz: String?): String? {
        val sp = SpoofSchema.prefs(ctx)
        // 6.1.2: Mirage's master switch wins. Master off = release the zone, even if the Time lock is
        // still switched on (MirageController.MASTER_KEY).
        val on = requested && sp.getBoolean("master_on", true)
        val applied = sp.getString(APPLIED, null)
        if (on && valid(tz)) {
            if (applied == tz) {
                // the lock is on: check that the phone still reports the locked zone
                val live = parse(RootProps.runSu(READ_SCRIPT), "MIRAGE_TZ")
                if (live == tz) {
                    writeBootScript(ctx, tz)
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
            writeBootScript(ctx, tz)
            return null
        }
        // 6.1.2: lock off / master off / reset -> restore right away, even when no real zone was saved
        writeBootScript(ctx, null)
        val real = sp.getString(REAL_TZ, null)
        val auto = sp.getString(REAL_AUTO, "1")
        RootProps.runSu(offScript(real, auto)) ?: return "root"
        sp.edit().remove(REAL_TZ).remove(REAL_AUTO).remove(APPLIED).commit()
        return null
    }
}
