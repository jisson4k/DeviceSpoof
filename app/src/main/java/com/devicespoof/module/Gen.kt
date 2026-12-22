package com.devicespoof.module

/**
 * Generators that keep a profile self-consistent:
 *  - fill board / hardware / display / bootloader when the model library lacks them
 *  - build a browser User-Agent that matches the fake model
 *  - make cell-tower numbers that fit the chosen operator
 */
object Gen {

    private val MEDIATEK_BRANDS = setOf("infinix", "tecno", "itel", "gionee", "coolpad", "tcl")

    /** Release from "brand/product/device:REL/ID/INC:type/tags". */
    fun releaseOf(fp: String): String =
        fp.substringAfter(':', "").substringBefore('/', "")

    /** Incremental from "brand/product/device:REL/ID/INC:type/tags". */
    fun incrementalOf(fp: String): String {
        val afterColon = fp.substringAfter(':', "")
        val parts = afterColon.split('/')
        return if (parts.size >= 3) parts[2].substringBefore(':') else ""
    }

    private fun qcomBoard(release: String): String {
        val major = release.substringBefore('.').toIntOrNull() ?: 0
        return when {
            major >= 16 -> "sun"
            major == 15 -> "pineapple"
            major == 14 -> "kalama"
            major == 13 -> "taro"
            major == 12 -> "lahaina"
            major == 11 -> "kona"
            major == 10 -> "msmnile"
            else -> "sdm845"
        }
    }

    private fun mtkChip(release: String): String {
        val major = release.substringBefore('.').toIntOrNull() ?: 0
        return when {
            major >= 15 -> "mt6897"
            major == 14 -> "mt6789"
            major == 13 -> "mt6781"
            major == 12 -> "mt6769"
            else -> "mt6765"
        }
    }

    /** Fill the Build fields the library left empty, so nothing shows the real phone's value. */
    fun complete(p: ModelPreset): ModelPreset {
        if (p.isApple) return p
        val rel = p.release.ifEmpty { releaseOf(p.fingerprint) }
        val inc = incrementalOf(p.fingerprint)
        val brand = p.brand.lowercase()
        val isGoogle = brand == "google"
        val isSamsung = brand == "samsung"
        val isMtk = brand in MEDIATEK_BRANDS

        val hardware = p.hardware.ifEmpty {
            when {
                isGoogle -> p.device
                isMtk -> mtkChip(rel)
                else -> "qcom"
            }
        }
        val board = p.board.ifEmpty {
            when {
                isGoogle -> p.device
                isMtk -> hardware
                else -> qcomBoard(rel)
            }
        }
        val display = p.display.ifEmpty {
            when {
                isSamsung && inc.isNotEmpty() -> "${p.buildId}.${inc.substringBefore('_')}"
                else -> p.buildId
            }
        }
        val bootloader = p.bootloader.ifEmpty {
            when {
                isSamsung && inc.isNotEmpty() -> inc.substringBefore('_')
                isGoogle -> "${p.device}-${rel.substringBefore('.')}.0-${inc.ifEmpty { Rand.digits(8) }}"
                else -> "unknown"
            }
        }
        val deviceName = p.deviceName.ifEmpty { p.name }
        return p.copy(
            hardware = hardware, board = board, display = display,
            bootloader = bootloader, release = rel, deviceName = deviceName
        )
    }

    /** Chrome-style UA for an Android model (Chrome sends the real model in its UA). */
    fun androidUserAgent(release: String, model: String): String {
        val r = release.substringBefore('.').ifEmpty { "14" }
        return "Mozilla/5.0 (Linux; Android $r; $model) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/143.0.0.0 Mobile Safari/537.36"
    }

    /** Rewrite the "(Linux; Android x; MODEL ...)" part of a real UA so it names the fake model. */
    fun patchUserAgent(real: String, release: String?, model: String?): String {
        if (model.isNullOrEmpty()) return real
        val re = Regex("\\(Linux; Android [^;)]*;[^)]*\\)")
        val rel = release?.substringBefore('.')?.ifEmpty { null }
        return if (re.containsMatchIn(real)) {
            re.replace(real) { m ->
                val r = rel ?: Regex("Android ([^;)]*)").find(m.value)?.groupValues?.get(1) ?: "14"
                "(Linux; Android $r; $model)"
            }
        } else real
    }

    // ------------------------------------------------------------------ cell towers

    /** Values for the cell-tower fields that fit the operator (5G-era LTE numbers). */
    /** Tower fields for SIM [slot] (1 or 2): keys cell_* or cell2_*. */
    fun cellFields(slot: Int = 1): Map<String, String> {
        val p = if (slot == 2) "cell2_" else "cell_"
        return cellFieldsRaw().mapKeys { p + it.key.removePrefix("cell_") }
    }

    private fun cellFieldsRaw(): Map<String, String> {
        val tac = Rand.intIn(1000, 65000)
        val enb = Rand.intIn(10000, 900000)
        val sector = Rand.intIn(1, 3)
        val ci = enb * 256 + sector
        val earfcn = listOf(100, 300, 1300, 1450, 1575, 1849, 3050, 3350, 6300, 38950, 40936).random()
        return mapOf(
            "cell_tac" to tac.toString(),
            "cell_ci" to ci.toString(),
            "cell_pci" to Rand.intIn(0, 503).toString(),
            "cell_earfcn" to earfcn.toString()
        )
    }

    /**
     * Slot (0-based) whose real carrier set contains [plmn]. -1 when [plmn] is empty, unknown, or
     * shared by two SIMs (both on one carrier: the caller then keeps the current slot).
     */
    fun slotForPlmn(plmn: String?, real: List<Pair<Int, Set<String>>>): Int {
        if (plmn.isNullOrEmpty()) return -1
        val hits = real.filter { plmn in it.second }.map { it.first }.distinct()
        return if (hits.size == 1) hits[0].coerceAtLeast(0) else -1
    }

    // ------------------------------------------------------------------ identifiers that match the brand

    /** IMEI whose TAC looks right for the brand (Apple 35xxxxxx, Samsung 35xxxxxx, Chinese brands 86xxxxxx). */
    fun imeiFor(brand: String?): String {
        val b = brand?.lowercase().orEmpty()
        val tac = when (b) {
            "apple", "samsung", "google", "sony", "motorola", "nokia" -> "35" + Rand.digits(6)
            else -> "86" + Rand.digits(6)
        }
        return Rand.imei(tac)
    }

    /** Serial in the brand's usual style. */
    fun serialFor(brand: String?): String = when (brand?.lowercase()) {
        "apple" -> Rand.alnum(10)
        "samsung" -> "R5C" + Rand.alnum(8)
        "google" -> Rand.digits(2) + Rand.alnum(12)
        else -> Rand.alnum(10)
    }

    /** Processes whose telephony reads drive mobile data; they always see the real network. */
    val DATA_PROCS = listOf(
        "system_server", "com.android.networkstack", "com.google.android.networkstack",
        "com.android.networkstack.process", "com.android.carrierconfig", "com.android.providers.telephony",
        "com.android.networkstack.tethering", "com.google.android.networkstack.tethering"
    )

    /**
     * Pure (unit-tested): is a binder caller part of the data plumbing (gets REAL carrier/towers)?
     * [appsOnly] = data guard tripped: then every non-app caller is treated as plumbing.
     */
    fun isDataPlumbing(uid: Int, proc: String, appsOnly: Boolean): Boolean {
        if (uid == 1073 /* network_stack */) return true
        if (DATA_PROCS.any { proc == it || proc.startsWith("$it:") }) return true
        if (appsOnly) return uid < 10000 && proc != "com.android.settings" && !proc.startsWith("com.android.systemui")
        return false
    }
}
