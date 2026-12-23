package com.devicespoof.module

/**
 * Bridge to the mirage_km kernel module's control node /proc/mirage_km (root only).
 *
 * The module serves uname(2), /proc/version and /proc/sys/kernel/{ostype,hostname,osrelease,version}
 * from init_uts_ns, and holds model/serial/fingerprint for userspace reads. Android properties are
 * NOT served by the kernel, so the LSPosed engine (HookEngine, RootProps, MirageController) stays in
 * charge of getprop, IMEI, Wi-Fi, GPS and the rest. This bridge only mirrors the same identity into
 * the kernel layer, so the two layers never disagree.
 *
 * Control-line contract (one write, `;`-separated key=value pairs, bare `on`/`off`):
 *   model=... serial=... fingerprint=... osrelease=... nodename=... ostype=... on
 *   off
 * Any field left out keeps its current value in the module. Reading the node returns the current
 * values plus on/off, for the status card.
 *
 * Safety: every call fails closed. No node, no root, a refused write or any error leaves the module
 * out of the picture and the LSPosed spoofing untouched. The module refuses an osrelease without the
 * 5.10.240-DragonHeart prefix; so does this bridge, so a bad value is never written.
 */
object KmBridge {
    const val CTL = "/proc/mirage_km"

    /** The phone's real kernel release prefix. The module refuses anything else. */
    const val KREL_PREFIX = "5.10.240-DragonHeart"

    /** What the kernel layer shows as the release: same kernel, marked as served by Mirage. */
    const val OSRELEASE = "5.10.240-DragonHeart-mirage"

    const val NODENAME = "localhost"
    const val OSTYPE = "Linux"

    data class KernelStatus(
        val present: Boolean = false,
        val enabled: Boolean = false,
        val model: String = "",
        val serial: String = "",
        val fingerprint: String = "",
        val osrelease: String = "",
        val nodename: String = "",
        val version: String = "",
        val ostype: String = "",
        val writeOk: Boolean = true
    )

    /** True when [v] is a release the module will accept. */
    fun osreleaseOk(v: String): Boolean = v.startsWith(KREL_PREFIX)

    /** A value must never break the line format: no CR/LF, no ';' separator. */
    fun clean(v: String): String = v.replace('\n', ' ').replace('\r', ' ').replace(';', ' ').trim()

    /**
     * One control line. Pure function (unit-tested).
     * [values] may hold model, serial, fingerprint, osrelease, nodename, ostype; empty ones are left
     * out so the module keeps its current value. An osrelease without the prefix is replaced by the
     * safe default, never written as given.
     */
    fun controlLine(values: Map<String, String>, on: Boolean): String {
        if (!on) return "off"
        val parts = ArrayList<String>()

        fun add(key: String, raw: String?) {
            val v = clean(raw.orEmpty())
            if (v.isNotEmpty()) parts.add("$key=$v")
        }

        add("model", values["model"])
        add("serial", values["serial"])
        add("fingerprint", values["fingerprint"])
        val rel = clean(values["osrelease"].orEmpty())
        add("osrelease", if (osreleaseOk(rel)) rel else OSRELEASE)
        add("nodename", values["nodename"].orEmpty().ifBlank { NODENAME })
        add("ostype", values["ostype"].orEmpty().ifBlank { OSTYPE })
        parts.add("on")
        return parts.joinToString("; ")
    }

    /** Pure function (unit-tested): current node text -> status. Unknown lines are ignored. */
    fun parse(text: String?): KernelStatus {
        if (text == null) return KernelStatus()
        var st = KernelStatus(present = true)
        for (line in text.lineSequence()) {
            val t = line.trim()
            if (t.isEmpty() || t.startsWith("MIRAGE_KM")) continue
            if (t.equals("on", true)) { st = st.copy(enabled = true); continue }
            if (t.equals("off", true)) { st = st.copy(enabled = false); continue }
            val i = t.indexOfFirst { it == '=' || it == ':' }
            if (i <= 0) continue
            val key = t.substring(0, i).trim().lowercase()
            val v = t.substring(i + 1).trim()
            st = when (key) {
                "state" -> st.copy(enabled = v.equals("on", true) || v == "1" || v.equals("true", true))
                "enabled" -> st.copy(enabled = v == "1" || v.equals("on", true) || v.equals("true", true))
                "model" -> st.copy(model = v)
                "serial" -> st.copy(serial = v)
                "fingerprint" -> st.copy(fingerprint = v)
                "osrelease", "release" -> st.copy(osrelease = v)
                "nodename" -> st.copy(nodename = v)
                "version" -> st.copy(version = v)
                "ostype", "sysname" -> st.copy(ostype = v)
                else -> st
            }
        }
        return st
    }

    private fun q(s: String): String = "'" + s.replace("'", "'\\''") + "'"

    private fun script(body: String): String = buildString {
        append("if [ ! -e $CTL ]; then echo MIRAGE_KM_ABSENT; exit 0; fi\n")
        append(body)
        append("echo MIRAGE_KM_END\n")
    }

    /** Reads the node through root. Absent node, no root or any error -> present = false. */
    fun read(): KernelStatus = try {
        val out = RootProps.runSu(script("cat $CTL 2>/dev/null\n"))
        when {
            out == null -> KernelStatus(present = false, writeOk = false)
            out.contains("MIRAGE_KM_ABSENT") || !out.contains("MIRAGE_KM_END") -> KernelStatus()
            else -> parse(out.substringBefore("MIRAGE_KM_END"))
        }
    } catch (_: Throwable) {
        KernelStatus()
    }

    /**
     * Writes the identity to the node and reads it back. [values] null means `off`.
     * The same model/serial/fingerprint map goes to RootProps and to this node, so the kernel
     * layer and the Java property layer show one device. Never throws.
     */
    fun sync(values: Map<String, String>?): KernelStatus = try {
        val line = if (values == null) "off" else controlLine(values, on = true)
        val out = RootProps.runSu(
            script(
                "printf '%s\\n' ${q(line)} > $CTL 2>/dev/null && echo MIRAGE_KM_OK || echo MIRAGE_KM_FAIL\n" +
                    "cat $CTL 2>/dev/null\n"
            )
        )
        when {
            out == null -> KernelStatus(present = false, writeOk = false)
            out.contains("MIRAGE_KM_ABSENT") -> KernelStatus()
            !out.contains("MIRAGE_KM_END") -> KernelStatus(present = false, writeOk = false)
            else -> parse(out.substringBefore("MIRAGE_KM_END"))
                .copy(writeOk = out.contains("MIRAGE_KM_OK"))
        }
    } catch (_: Throwable) {
        KernelStatus(present = false, writeOk = false)
    }
}
