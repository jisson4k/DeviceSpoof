package com.devicespoof.module

/**
 * Storage slots for pinned app profiles (Mirage 6.0.0, item E.9).
 *
 * Each app profile owns one slot folder:
 *
 *     /data/adb/mirage/sbx/<pkg>/<id>/{ce,de,ext,obb,media}
 *
 * Switching = stop only that app (loop until `pidof` is empty), unmount the old slot, bind-mount the
 * new slot onto the app's live paths, fix owner / SELinux label, write and check the profile stamp,
 * then launch. The mount is made in the root (global) mount namespace, so the app sees it.
 *
 * The rename-swap from 5.5.0 stays as the fallback: if a mount cannot be made or the stamp cannot be
 * verified, [Profiles.switchNow] runs the old script and reports mode `rename`.
 *
 * Every script here is a pure function (unit-tested), so no root is needed to test the paths.
 */
object Slots {
    /** Slot root. Kept next to the old sandbox folder so existing data can be migrated once. */
    const val ROOT = "/data/adb/mirage/sbx"

    /** Slot parts, in the order they are handled. */
    val PARTS = listOf("ce", "de", "ext", "obb", "media")

    /** The stamp file inside the live data dir (also written by the rename-swap script). */
    const val STAMP = Profiles.STAMP

    private val SAFE_PKG = Regex("^[A-Za-z0-9._]{2,200}$")
    private val SAFE_ID = Regex("^p[0-9]{1,4}$")

    /** Pure (unit-tested): `/data/adb/mirage/sbx/<pkg>/<id>`. */
    fun dir(pkg: String, id: String): String = "$ROOT/$pkg/$id"

    /** Pure (unit-tested): one part of a slot, e.g. `/data/adb/mirage/sbx/tiktok/p1/ce`. */
    fun part(pkg: String, id: String, part: String): String = "${dir(pkg, id)}/$part"

    /** Pure (unit-tested): where a part lives while the app is running. */
    fun live(pkg: String, part: String): String = when (part) {
        "ce" -> "/data/user/0/$pkg"
        "de" -> "/data/user_de/0/$pkg"
        "ext" -> "/data/media/0/Android/data/$pkg"
        "obb" -> "/data/media/0/Android/obb/$pkg"
        "media" -> "/data/media/0/Android/media/$pkg"
        else -> "/data/user/0/$pkg"
    }

    /** Pure (unit-tested): the SELinux label a part must have. */
    fun label(part: String): String = when (part) {
        "de" -> "u:object_r:de_data_file:s0"
        "ce" -> "u:object_r:app_data_file:s0"
        else -> "u:object_r:media_rw_data_file:s0"
    }

    fun safe(pkg: String, vararg ids: String): Boolean =
        SAFE_PKG.matches(pkg) && ids.all { SAFE_ID.matches(it) }

    /** Pure (unit-tested): the boot script path that re-binds every pinned slot after a reboot. */
    const val BOOT_DIR = "/data/adb/service.d"
    const val BOOT_SCRIPT = "$BOOT_DIR/mirage_slots.sh"

    // ---------------------------------------------------------------- scripts

    /** Stops one app only, and waits until no process of it is left. Shared by the mount scripts. */
    private fun stopBlock(pkg: String) = """
i=0
while [ ${'$'}i -lt 20 ]; do
  am force-stop '$pkg' >/dev/null 2>&1
  sleep 0.2
  pidof '$pkg' >/dev/null 2>&1 || break
  i=${'$'}((i+1))
done
if pidof '$pkg' >/dev/null 2>&1; then echo "MIRAGE_ERR app still running"; exit 1; fi
"""

    /**
     * Pure (unit-tested): switch [pkg] from profile [from] to profile [to] by bind mount.
     *
     *  - the app's own data is moved into the [from] slot the first time (nothing is lost, no copy);
     *  - the old mount is unmounted first, so the paths are never stacked;
     *  - the [to] slot is mounted in init's namespace, which every app inherits;
     *  - owner and label are fixed, the stamp is written and read back;
     *  - prints `MIRAGE_MODE=bind` and `MIRAGE_PROFILE=<to>` on success.
     */
    fun bindScript(pkg: String, from: String, to: String, uid: Int = -1): String {
        require(safe(pkg, from, to))
        val id = to
        return buildString {
            append("P='$pkg'; F='$from'; T='$to'; S='${dir(pkg, to)}'; U='$uid'\n")
            append("if [ \"\${U:-}\" -le 0 ] 2>/dev/null || [ -z \"\$U\" ]; then\n")
            append("  U=\$(stat -c %u '/data/user/0/'\$P 2>/dev/null)\n")
            append("  [ -z \"\$U\" ] && U=\$(dumpsys package \"\$P\" 2>/dev/null | grep -o 'userId=[0-9]*' | head -n 1 | cut -d= -f2)\n")
            append("fi\n")
            append("[ -z \"\$U\" ] && { echo MIRAGE_ERR app not installed; exit 1; }\n")
            append("G=\$(stat -c %g '/data/user/0/'\$P 2>/dev/null); [ -z \"\$G\" ] && G=\"\$U\"\n")
            append(stopBlock(pkg))
            append("mkdir -p \"\$S\" || { echo MIRAGE_ERR no slot; exit 1; }\n")
            append("chmod 700 /data/adb/mirage '${ROOT}' 2>/dev/null\n")
            for (part in PARTS) {
                val live = live(pkg, part)
                val slot = part(pkg, id, part)
                val fromSlot = part(pkg, from, part)
                val lab = label(part)
                append("L='$live'; K='$slot'; OLD='$fromSlot'\n")
                // never stack mounts: unmount whatever is on the live path now
                append("umount -l \"\$L\" 2>/dev/null\n")
                append("mkdir -p \"\$K\"\n")
                // first use: the data on the live path becomes its own slot (one move, no copy).
                // OLD is the FROM slot; when FROM = TO it is the TO slot itself, so the same
                // block covers "first bind of the profile that is already active".
                append("if [ -e \"\$L\" ] && [ ! -e \"\$OLD/.filled\" ]; then\n")
                append("  mkdir -p \"\$OLD\"\n")
                append("  for f in \"\$L\"/* \"\$L\"/.[!.]* \"\$L\"/..?*; do [ -e \"\$f\" ] && mv \"\$f\" \"\$OLD\"/ 2>/dev/null; done\n")
                append("  touch \"\$OLD/.filled\"\n")
                append("fi\n")
                append("if [ \"\$F\" != \"\$T\" ]; then rm -rf \"\$L\"; fi\n")
                append("[ -d \"\$L\" ] || mkdir -p \"\$L\"\n")
                // the mount itself, in init's mount namespace = the one apps inherit
                append("nsenter -t 1 -m -- mount --bind \"\$K\" \"\$L\" 2>/dev/null || mount --bind \"\$K\" \"\$L\" 2>/dev/null\n")
                append("if ! mountpoint -q \"\$L\" 2>/dev/null; then echo \"MIRAGE_ERR bind failed: $part\"; exit 1; fi\n")
                append("chown -R \"\$U:\$G\" \"\$K\" 2>/dev/null\n")
                append("chmod 771 \"\$K\" 2>/dev/null\n")
                append("chcon -R '$lab' \"\$K\" 2>/dev/null || restorecon -R \"\$K\" 2>/dev/null\n")
            }
            // stamp inside the mounted data: the on-disk proof of which profile the app sees
            append("D='/data/user/0/'\$P\n")
            append("printf '%s' '$id' > \"\$D/$STAMP\" 2>/dev/null || { echo MIRAGE_ERR stamp failed; exit 1; }\n")
            append("chown \"\$U:\$G\" \"\$D/$STAMP\" 2>/dev/null\n")
            append("chmod 600 \"\$D/$STAMP\" 2>/dev/null\n")
            append("[ \"\$(cat \"\$D/$STAMP\" 2>/dev/null)\" = '$id' ] || { echo MIRAGE_ERR verify stamp; exit 1; }\n")
            append("[ \"\$(stat -c %u \"\$D\")\" = \"\$U\" ] || { echo MIRAGE_ERR verify owner; exit 1; }\n")
            append("echo MIRAGE_MODE=bind\n")
            append("echo MIRAGE_PROFILE=$id\n")
            append("echo MIRAGE_OK\n")
        }
    }

    /** Pure (unit-tested): unmount [pkg]'s live paths, leaving the slot data in place. */
    fun unbindScript(pkg: String): String = buildString {
        require(SAFE_PKG.matches(pkg))
        for (part in PARTS) append("umount -l '${live(pkg, part)}' 2>/dev/null\n")
        append("echo MIRAGE_OK\n")
    }

    /**
     * Pure (unit-tested): the boot script. Runs from /data/adb/service.d at boot, before the user can
     * open an app, and re-binds every pinned slot. The pinned list comes from Mirage's own prefs and is
     * passed in as `pkg id uid` lines, so the script has no JSON parser on a fresh boot.
     */
    fun bootScript(pins: List<Triple<String, String, Int>>): String = buildString {
        append("#!/system/bin/sh\n")
        append("# Mirage 6.0.0: re-bind every pinned app profile at boot. Written by the Mirage app.\n")
        append("until [ \"\$(getprop sys.boot_completed)\" = \"1\" ]; do sleep 1; done\n")
        for ((pkg, id, uid) in pins) {
            if (!safe(pkg, id)) continue
            append("P='$pkg'; S='${dir(pkg, id)}'; U='$uid'\n")
            append("[ -d \"\$S\" ] || continue\n")
            for (part in PARTS) {
                val live = live(pkg, part)
                val slot = part(pkg, id, part)
                append("[ -d '$slot' ] || continue\n")
                append("umount -l '$live' 2>/dev/null\n")
                append("[ -d '$live' ] || mkdir -p '$live'\n")
                append("mount --bind '$slot' '$live' 2>/dev/null\n")
            }
            append("chown -R \"\$U:\$U\" \"\$S\" 2>/dev/null\n")
            append("chcon -R 'u:object_r:app_data_file:s0' \"\$S/ce\" 2>/dev/null\n")
            append("chcon -R 'u:object_r:de_data_file:s0' \"\$S/de\" 2>/dev/null\n")
            append("printf '%s' '$id' > '/data/user/0/'\$P/$STAMP 2>/dev/null\n")
            append("log -t Mirage \"rebound \$P/$id\" 2>/dev/null\n")
        }
        append("echo \"\$(date) mirage slots bound\" >> /data/adb/mirage/slots.log\n")
        append("exit 0\n")
    }

    /** Writes (or clears) the boot script through root. Blocking. */
    fun writeBootScript(pins: List<Triple<String, String, Int>>): Boolean {
        val script = bootScript(pins)
        val b64 = android.util.Base64.encodeToString(script.toByteArray(), android.util.Base64.NO_WRAP)
        val cmd = if (pins.isEmpty()) {
            "rm -f '$BOOT_SCRIPT'\necho MIRAGE_OK\n"
        } else {
            "mkdir -p '$BOOT_DIR'\nprintf '%s' '$b64' | base64 -d > '$BOOT_SCRIPT'\n" +
                "chmod 755 '$BOOT_SCRIPT'\nchown 0:0 '$BOOT_SCRIPT'\necho MIRAGE_OK\n"
        }
        val out = RootProps.runSu(cmd)
        return out?.contains("MIRAGE_OK") == true
    }

    /**
     * Migrates the old rename-swap park folders (/data/adb/mirage/sandbox/<pkg>/<id>) into the new slot
     * layout, once. The old folders are left in place until the copy succeeded.
     */
    fun migrateScript(): String = buildString {
        append("OLD='${Profiles.SANDBOX}'; NEW='${ROOT}'\n")
        append("[ -d \"\$OLD\" ] || { echo MIRAGE_OK; exit 0; }\n")
        append("for d in \"\$OLD\"/*/*; do\n")
        append("  [ -d \"\$d\" ] || continue\n")
        append("  p=\$(dirname \"\$d\"); i=\$(basename \"\$d\")\n")
        append("  pk=\$(basename \"\$p\")\n")
        append("  t=\"\$NEW/\$pk/\$i\"\n")
        append("  [ -e \"\$t/ce\" ] && continue\n")
        append("  mkdir -p \"\$t\"\n")
        append("  [ -d \"\$d/data\" ] && mv \"\$d/data\" \"\$t/ce\" 2>/dev/null\n")
        append("  [ -d \"\$d/de\" ] && mv \"\$d/de\" \"\$t/de\" 2>/dev/null\n")
        append("  [ -d \"\$d/ext\" ] && mv \"\$d/ext\" \"\$t/ext\" 2>/dev/null\n")
        append("  [ -d \"\$d/obb\" ] && mv \"\$d/obb\" \"\$t/obb\" 2>/dev/null\n")
        append("  [ -d \"\$d/media\" ] && mv \"\$d/media\" \"\$t/media\" 2>/dev/null\n")
        append("done\n")
        append("chmod 700 \"\$NEW\" 2>/dev/null\necho MIRAGE_OK\n")
    }
}
