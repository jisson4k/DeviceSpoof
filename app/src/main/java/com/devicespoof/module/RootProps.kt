package com.devicespoof.module

import java.util.concurrent.TimeUnit

/**
 * Phone-wide model / build props for system-wide mode, through root (APatch, KernelSU or Magisk).
 *
 * Android reads Build.MODEL & co. once in zygote, before any app starts, so a hook inside one app
 * can't reach apps outside the LSPosed scope. Mirage drops a tiny module in /data/adb/modules whose
 * post-fs-data.sh sets the props with resetprop before zygote starts. Safety:
 *  - resetprop only changes props in memory; nothing on /system or /vendor is written, a reboot
 *    with the module removed gives the real values back.
 *  - Hardware, platform, SDK / Android version and vendor-only props are never touched (HALs and
 *    drivers depend on them).
 *  - Boot guard: post-fs-data marks "booting", service.sh clears it once boot completes. If a boot
 *    never completes, the next boot skips the props and disables the module.
 */
object RootProps {
    const val MOD_ID = "mirage_props"
    const val MOD_DIR = "/data/adb/modules/$MOD_ID"

    /** Default limit for one root script. Long jobs (tar, restorecon of a big dir) pass their own. */
    const val TIMEOUT_MS = 60_000L

    private val partitions = listOf("", "system.", "system_ext.", "product.", "vendor.", "odm.")

    /** Props for the enabled Build fields. Pure function (unit-tested). */
    fun propsFor(f: Map<String, String>): LinkedHashMap<String, String> {
        val p = LinkedHashMap<String, String>()
        fun each(field: String, suffix: String) {
            val v = f[field]?.trim()?.takeIf { it.isNotEmpty() } ?: return
            for (part in partitions) p["ro.product.$part$suffix"] = v
        }
        each("brand", "brand")
        each("manufacturer", "manufacturer")
        each("model", "model")
        each("device", "device")
        each("product", "name")
        each("board", "board")   // Build.BOARD = ro.product.*.board; safe (drivers use ro.board.platform, left real)
        f["device_name"]?.trim()?.takeIf { it.isNotEmpty() }?.let {
            p["ro.product.marketname"] = it
            p["ro.product.system.marketname"] = it
            p["ro.product.vendor.marketname"] = it
        }
        f["fingerprint"]?.trim()?.takeIf { it.isNotEmpty() }?.let {
            p["ro.build.fingerprint"] = it
            p["ro.system.build.fingerprint"] = it
            p["ro.product.build.fingerprint"] = it
        }
        f["build_id"]?.trim()?.takeIf { it.isNotEmpty() }?.let { p["ro.build.id"] = it }
        // Build.SOC_MANUFACTURER / SOC_MODEL (informational, no HAL reads them)
        f["soc_manufacturer"]?.trim()?.takeIf { it.isNotEmpty() }?.let { p["ro.soc.manufacturer"] = it }
        f["soc_model"]?.trim()?.takeIf { it.isNotEmpty() }?.let { p["ro.soc.model"] = it }
        f["display"]?.trim()?.takeIf { it.isNotEmpty() }?.let { p["ro.build.display.id"] = it }
        f["bootloader"]?.trim()?.takeIf { it.isNotEmpty() }?.let { p["ro.bootloader"] = it }
        f["serial"]?.trim()?.takeIf { it.isNotEmpty() }?.let {
            p["ro.serialno"] = it
            p["ro.boot.serialno"] = it
        }
        // never: ro.hardware, ro.board.platform, ro.build.version.*, ro.vendor.build.* (ro.product.board IS faked above)
        return LinkedHashMap(p.filterValues { v -> v.none { it == '\n' || it == '\r' } })
    }

    private val POST_FS = """#!/system/bin/sh
MODDIR=${'$'}{0%/*}
RP=""
for c in /data/adb/ap/bin/resetprop /data/adb/ksu/bin/resetprop /data/adb/magisk/resetprop; do
  [ -x "${'$'}c" ] && RP="${'$'}c" && break
done
[ -z "${'$'}RP" ] && command -v resetprop >/dev/null 2>&1 && RP="resetprop"
[ -z "${'$'}RP" ] && command -v magisk >/dev/null 2>&1 && RP="magisk resetprop"
[ -z "${'$'}RP" ] && exit 0
if [ -f "${'$'}MODDIR/booting" ]; then
  # the previous boot never finished: stay real this time and switch the module off
  rm -f "${'$'}MODDIR/booting"
  touch "${'$'}MODDIR/disable"
  exit 0
fi
touch "${'$'}MODDIR/booting"
while IFS='=' read -r k v; do
  [ -n "${'$'}k" ] && ${'$'}RP -n "${'$'}k" "${'$'}v"
done < "${'$'}MODDIR/props.conf"
exit 0
"""

    private val SERVICE = """#!/system/bin/sh
MODDIR=${'$'}{0%/*}
until [ "${'$'}(getprop sys.boot_completed)" = "1" ]; do sleep 2; done
rm -f "${'$'}MODDIR/booting"
exit 0
"""

    data class Result(val ok: Boolean, val rooted: Boolean, val count: Int)

    /** Finds resetprop (APatch, KernelSU, Magisk) into ${'$'}RP. */
    private val FIND_RP = """RP=""
for c in /data/adb/ap/bin/resetprop /data/adb/ksu/bin/resetprop /data/adb/magisk/resetprop; do
  [ -x "${'$'}c" ] && RP="${'$'}c" && break
done
[ -z "${'$'}RP" ] && command -v resetprop >/dev/null 2>&1 && RP="resetprop"
[ -z "${'$'}RP" ] && command -v magisk >/dev/null 2>&1 && RP="magisk resetprop"
"""

    /** Single-quotes a value for the shell (keeps the quoting already used by the saved scripts). */
    private fun q(s: String): String = "'" + s.replace("'", "'\\''") + "'"

    /**
     * Live part (no reboot): saves each prop's real value once into orig.conf, then sets the fakes
     * in memory right now. New app processes only see them after zygote reloads ([softRestart]).
     */
    fun liveApplyScript(props: Map<String, String>): String = buildString {
        append(FIND_RP)
        append("[ -z \"${'$'}RP\" ] && { echo MIRAGE_NORP; exit 0; }\n")
        append("touch $MOD_DIR/orig.conf\n")
        for ((k, v) in props) {
            // save the real value once, quoted, and keep empty values restorable ("k=")
            append("grep -q '^$k=' $MOD_DIR/orig.conf 2>/dev/null || { o=\"${'$'}(getprop '$k')\"; printf '%s=%s\\n' '$k' \"${'$'}o\" >> $MOD_DIR/orig.conf; }\n")
            append("${'$'}RP -n ${q(k)} ${q(v)} || echo \"MIRAGE_WARN $k\"\n")
        }
        append("echo MIRAGE_OK\n")
    }

    /** Puts the saved real values back in memory, then removes the module. */
    fun liveRestoreScript(): String = buildString {
        append(FIND_RP)
        append("if [ -n \"${'$'}RP\" ] && [ -f $MOD_DIR/orig.conf ]; then\n")
        // an empty saved value is a real value too: it must be put back, not skipped
        append("  while IFS='=' read -r k v; do [ -n \"${'$'}k\" ] && ${'$'}RP -n \"${'$'}k\" \"${'$'}v\"; done < $MOD_DIR/orig.conf\n")
        append("fi\n")
        append("rm -rf $MOD_DIR\necho MIRAGE_OK\n")
    }

    /** Restarts zygote only (soft reboot, ~10 s): every app and system service reloads with the props. */
    fun softRestart(): Boolean = runSu("setprop ctl.restart zygote || { stop; start; }\necho MIRAGE_OK\n") != null

    /** Restarts System UI so the status bar re-reads both SIMs' carriers right away. */
    fun restartSystemUi(): Boolean =
        runSu("pkill -f com.android.systemui || killall com.android.systemui\necho MIRAGE_OK\n") != null

    /** Shell script that writes the module. Pure function (unit-tested). */
    fun installScript(props: Map<String, String>, version: String): String {
        val conf = props.entries.joinToString("\n") { "${it.key}=${it.value}" }
        return buildString {
            append("mkdir -p $MOD_DIR\n")
            append("rm -f $MOD_DIR/disable $MOD_DIR/remove $MOD_DIR/booting\n")
            append("cat > $MOD_DIR/module.prop <<'MIRAGE_EOF'\n")
            append("id=$MOD_ID\nname=Mirage system-wide props\nversion=$version\nversionCode=1\nauthor=Mirage\n")
            append("description=Model and build props for Mirage system-wide mode (memory only, boot-guarded). Managed by the Mirage app.\n")
            append("MIRAGE_EOF\n")
            append("cat > $MOD_DIR/props.conf <<'MIRAGE_EOF'\n").append(conf).append("\nMIRAGE_EOF\n")
            append("cat > $MOD_DIR/post-fs-data.sh <<'MIRAGE_EOF'\n").append(POST_FS).append("MIRAGE_EOF\n")
            append("cat > $MOD_DIR/service.sh <<'MIRAGE_EOF'\n").append(SERVICE).append("MIRAGE_EOF\n")
            append("chmod 755 $MOD_DIR/post-fs-data.sh $MOD_DIR/service.sh\n")
            append("chmod 644 $MOD_DIR/module.prop $MOD_DIR/props.conf\n")
            append("echo MIRAGE_OK\n")
        }
    }

    fun removeScript(): String = liveRestoreScript()

    /**
     * Writes the boot module (persists across real reboots) and applies the props live now; or, when
     * [fields] gives no props, restores the real values and removes the module. Call off the main thread.
     */
    fun sync(fields: Map<String, String>?, version: String): Result {
        val props = if (fields == null) LinkedHashMap() else propsFor(fields)
        val script = if (props.isEmpty()) removeScript() else installScript(props, version) + liveApplyScript(props)
        val out = runSu(script) ?: return Result(false, false, 0)
        return Result(out.contains("MIRAGE_OK"), true, props.size)
    }

    /**
     * Runs [script] as root; null when su is missing, was denied, or the script ran too long.
     *
     * The output is read on its own thread and the process is killed at the deadline. Reading the
     * output on the caller thread (the old code) can block for ever when a script waits on input,
     * so the timeout never fired.
     */
    internal fun runSu(script: String, timeoutMs: Long = TIMEOUT_MS): String? = try {
        val p = ProcessBuilder("su").redirectErrorStream(true).start()
        try {
            p.outputStream.bufferedWriter().use {
                it.write(script)
                it.write("\nexit\n")
            }
        } catch (_: Throwable) {
        }
        val out = StringBuilder()
        val reader = Thread {
            try {
                p.inputStream.bufferedReader().use { r ->
                    val buf = CharArray(8192)
                    while (true) {
                        val n = r.read(buf)
                        if (n < 0) break
                        synchronized(out) { out.appendRange(buf, 0, n) }
                    }
                }
            } catch (_: Throwable) {
            }
        }
        reader.isDaemon = true
        reader.name = "mirage-su"
        reader.start()
        if (!p.waitFor(timeoutMs, TimeUnit.MILLISECONDS)) {
            try { p.destroyForcibly() } catch (_: Throwable) {}
            null
        } else {
            try { reader.join(1500) } catch (_: InterruptedException) {}
            val text = synchronized(out) { out.toString() }
            if (p.exitValue() != 0 && !text.contains("MIRAGE_OK")) null else text
        }
    } catch (_: Throwable) {
        null
    }
}
