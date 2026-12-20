package com.devicespoof.module

import java.security.SecureRandom

/** 机型预设：选中后自动填充 Build 相关字段 */
data class ModelPreset(
    val name: String,
    val brand: String,
    val manufacturer: String,
    val model: String,
    val device: String,
    val product: String,
    val board: String,
    val hardware: String,
    val display: String,
    val buildId: String,
    val bootloader: String,
    val fingerprint: String
) {
    fun toMap(): Map<String, String> = mapOf(
        "brand" to brand,
        "manufacturer" to manufacturer,
        "model" to model,
        "device" to device,
        "product" to product,
        "board" to board,
        "hardware" to hardware,
        "display" to display,
        "build_id" to buildId,
        "bootloader" to bootloader,
        "fingerprint" to fingerprint
    )
}

/** 国家/地区档案：让运营商、时区、语言、号码格式保持一致 */
data class CountryProfile(
    val iso: String,
    val label: String,
    val mcc: String,
    val simOperator: String,
    val operatorName: String,
    val timezone: String,
    val locale: String,
    val phonePrefixes: List<String>,
    val phoneLength: Int
)

object Presets {

    val models: List<ModelPreset> = listOf(
        ModelPreset(
            "小米 14", "Xiaomi", "Xiaomi", "23127PN0CC", "houji", "houji", "kalama", "qcom",
            "UKQ1.230804.001", "UKQ1.230804.001", "unknown",
            "Xiaomi/houji/houji:14/UKQ1.230804.001/OS2.0.2.0.VNCCNXM:user/release-keys"
        ),
        ModelPreset(
            "小米 13", "Xiaomi", "Xiaomi", "2211133C", "fuxi", "fuxi", "kalama", "qcom",
            "UKQ1.230804.001", "UKQ1.230804.001", "unknown",
            "Xiaomi/fuxi/fuxi:14/UKQ1.230804.001/OS2.0.1.0.UMCCNXM:user/release-keys"
        ),
        ModelPreset(
            "红米 K70", "Redmi", "Xiaomi", "23113RKC6C", "manet", "manet", "kalama", "qcom",
            "UKQ1.230804.001", "UKQ1.230804.001", "unknown",
            "Redmi/manet/manet:14/UKQ1.230804.001/OS2.0.3.0.VMKCNXM:user/release-keys"
        ),
        ModelPreset(
            "红米 Note 13 Pro", "Redmi", "Xiaomi", "2312DRAABC", "garnet", "garnet", "crow", "mt6897",
            "UKQ1.230804.001", "UKQ1.230804.001", "unknown",
            "Redmi/garnet/garnet:14/UKQ1.230804.001/OS2.0.2.0.VNRCNXM:user/release-keys"
        ),
        ModelPreset(
            "华为 Mate 60 Pro", "HUAWEI", "HUAWEI", "ALN-AL00", "ALN-AL00", "ALN-AL00", "ALN-AL00", "kirin",
            "ALN-AL00 5.0.0.155(SP3C00E150R4P3)", "HUAWEIALN-AL00", "unknown",
            "HUAWEI/ALN-AL00/HWALN:12/HUAWEIALN-AL00/5.0.0.155C00:user/release-keys"
        ),
        ModelPreset(
            "华为 Pura 70", "HUAWEI", "HUAWEI", "HBN-AL00", "HBN-AL00", "HBN-AL00", "HBN-AL00", "kirin",
            "HBN-AL00 5.0.0.120(SP2C00E120R3P2)", "HUAHBN-AL00", "unknown",
            "HUAWEI/HBN-AL00/HWHBN:12/HUAHBN-AL00/5.0.0.120C00:user/release-keys"
        ),
        ModelPreset(
            "荣耀 Magic6 Pro", "HONOR", "HONOR", "BVL-AN00", "BVL-AN00", "BVL-AN00", "BVL-AN00", "qcom",
            "HONORBVL-AN00 8.0.0.130(CHNC00E130R110P3)", "HONORBVL-AN00", "unknown",
            "HONOR/BVL-AN00/HNBVL:14/HONORBVL-AN00/8.0.0.130C00:user/release-keys"
        ),
        ModelPreset(
            "OPPO Find X7", "OPPO", "OPPO", "PHZ110", "PHZ110", "PHZ110", "mt6989", "mt6989",
            "UKQ1.230924.001", "UKQ1.230924.001", "unknown",
            "OPPO/PHZ110/PHZ110:14/UKQ1.230924.001/1730000000:user/release-keys"
        ),
        ModelPreset(
            "vivo X100", "vivo", "vivo", "V2309A", "V2309A", "V2309A", "mt6989", "mt6989",
            "UP1A.231005.007", "UP1A.231005.007", "unknown",
            "vivo/V2309A/V2309A:14/UP1A.231005.007/1731000000:user/release-keys"
        ),
        ModelPreset(
            "一加 12", "OnePlus", "OnePlus", "PJD110", "OP5D3D", "OP5D3D", "kalama", "qcom",
            "UKQ1.230924.001", "UKQ1.230924.001", "unknown",
            "OnePlus/PJD110/OP5D3D:14/UKQ1.230924.001/1732000000:user/release-keys"
        ),
        ModelPreset(
            "三星 Galaxy S24 Ultra", "samsung", "samsung", "SM-S9280", "e3qx", "e3qzh", "kalama", "qcom",
            "UP1A.231005.007", "UP1A.231005.007", "unknown",
            "samsung/e3qzh/e3qx:14/UP1A.231005.007/S9280ZHU2AXBA:user/release-keys"
        ),
        ModelPreset(
            "三星 Galaxy S23", "samsung", "samsung", "SM-S9110", "dm1q", "dm1qzh", "kalama", "qcom",
            "UP1A.231005.007", "UP1A.231005.007", "unknown",
            "samsung/dm1qzh/dm1q:14/UP1A.231005.007/S9110ZHU3CXH1:user/release-keys"
        ),
        ModelPreset(
            "Google Pixel 8", "google", "Google", "GPJ41", "shiba", "shiba", "zuma", "zuma",
            "AP2A.240805.005", "AP2A.240805.005", "unknown",
            "google/shiba/shiba:14/AP2A.240805.005/12025142:user/release-keys"
        ),
        ModelPreset(
            "Google Pixel 7", "google", "Google", "GVU6C", "panther", "panther", "pantah", "tensor",
            "AP2A.240805.005", "AP2A.240805.005", "unknown",
            "google/panther/panther:14/AP2A.240805.005/12025142:user/release-keys"
        ),
        ModelPreset(
            "真我 GT5", "realme", "realme", "RMX3820", "RMX3820", "RMX3820", "kalama", "qcom",
            "UKQ1.230924.001", "UKQ1.230924.001", "unknown",
            "realme/RMX3820/RMX3820:14/UKQ1.230924.001/1733000000:user/release-keys"
        )
    )

    val countries: List<CountryProfile> = listOf(
        CountryProfile("cn", "中国", "460", "46000", "China Mobile", "Asia/Shanghai", "zh-CN", listOf("138", "139", "150", "158", "186"), 11),
        CountryProfile("hk", "中国香港", "454", "45400", "CSL", "Asia/Hong_Kong", "zh-HK", listOf("51", "56", "61", "91"), 8),
        CountryProfile("tw", "中国台湾", "466", "46692", "Chunghwa Telecom", "Asia/Taipei", "zh-TW", listOf("09"), 10),
        CountryProfile("sg", "新加坡", "525", "52501", "SingTel", "Asia/Singapore", "en-SG", listOf("81", "82", "91"), 8),
        CountryProfile("jp", "日本", "440", "44010", "NTT DOCOMO", "Asia/Tokyo", "ja-JP", listOf("090", "080"), 11),
        CountryProfile("kr", "韩国", "450", "45005", "SK Telecom", "Asia/Seoul", "ko-KR", listOf("010"), 11),
        CountryProfile("us", "美国", "310", "310260", "T-Mobile", "America/New_York", "en-US", listOf("212", "415", "305", "646"), 10),
        CountryProfile("gb", "英国", "234", "23415", "Vodafone UK", "Europe/London", "en-GB", listOf("07"), 11),
        CountryProfile("de", "德国", "262", "26201", "Telekom", "Europe/Berlin", "de-DE", listOf("015", "016", "017"), 11),
        CountryProfile("au", "澳大利亚", "505", "50501", "Telstra", "Australia/Sydney", "en-AU", listOf("04"), 10),
        CountryProfile("in", "印度", "404", "40445", "Airtel", "Asia/Kolkata", "en-IN", listOf("70", "80", "90", "98"), 10)
    )
}

/** 随机值生成器：IMEI / ICCID 带 Luhn 校验位 */
object Rand {
    private val rnd = SecureRandom()
    private const val HEX = "0123456789abcdef"
    private const val ALNUM = "ABCDEFGHJKLMNPQRSTUVWXYZ0123456789"
    private val SSID_PREFIX = listOf("CMCC-", "ChinaNet-", "TP-LINK_", "Xiaomi_", "Redmi_", "HUAWEI-", "vivo_", "OPPO_", "HONOR-")

    fun digits(n: Int): String = buildString { repeat(n) { append(rnd.nextInt(10)) } }

    fun hex(n: Int): String = buildString { repeat(n) { append(HEX[rnd.nextInt(HEX.length)]) } }

    fun alnum(n: Int): String = buildString { repeat(n) { append(ALNUM[rnd.nextInt(ALNUM.length)]) } }

    fun pick(list: List<String>): String = list[rnd.nextInt(list.size)]

    /** 在 body 末尾追加 Luhn 校验位 */
    fun luhnComplete(body: String): String {
        var sum = 0
        var double = true // 从右往左，校验位占第一位，所以 body 最右位需要乘 2
        for (i in body.length - 1 downTo 0) {
            var d = body[i] - '0'
            if (double) {
                d *= 2
                if (d > 9) d -= 9
            }
            sum += d
            double = !double
        }
        val check = (10 - sum % 10) % 10
        return body + check
    }

    fun imei(): String = luhnComplete("86" + digits(6) + digits(6))

    fun iccid(): String = luhnComplete("8986" + digits(15))

    fun imsi(mcc: String): String = mcc + digits(12)

    fun meid(): String = "A00000" + hex(8).uppercase()

    fun serial(): String = alnum(10)

    fun mac(): String = "02" + (1..5).joinToString("") { ":" + hex(2) }

    fun ssid(): String = pick(SSID_PREFIX) + hex(4).uppercase()

    fun androidId(): String = hex(16)

    fun phone(c: CountryProfile): String = pick(c.phonePrefixes) + digits(c.phoneLength).take(c.phoneLength)
}