package com.devicespoof.module

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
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
    val fingerprint: String,
    /** 指纹对应的 Android 版本号，仅用于列表展示，不写入字段 */
    val release: String = "",
    /** Full browser User-Agent for this device (iPhones); empty = derived automatically. */
    val userAgent: String = "",
    /** Name shown in Settings / Bluetooth ("iPhone", "Galaxy S25 Ultra"). */
    val deviceName: String = "",
    // ---- exact hardware fingerprint (for web + app hardware reads) ----
    val socManufacturer: String = "",
    val socModel: String = "",
    /** WebGL renderer, e.g. "Adreno (TM) 830", "Apple GPU", "Mali-G925". */
    val gpu: String = "",
    /** Screen width x height in px (portrait), e.g. "1440x3200". */
    val screen: String = "",
    /** Logical density (densityDpi/160), e.g. "3.5". */
    val density: String = "",
    /** RAM in GB (navigator.deviceMemory caps at 8). */
    val ramGb: String = "",
    /** CPU cores (hardwareConcurrency). */
    val cores: String = ""
) {
    val isApple: Boolean get() = brand.equals("Apple", ignoreCase = true)

    fun toMap(): Map<String, String> = mapOf(
        "device_name" to deviceName,
        // Android models: a real Chrome UA naming this model, so the field is never left blank
        "user_agent" to userAgent.ifEmpty {
            if (model.isEmpty()) "" else Gen.androidUserAgent(release.ifEmpty { Gen.releaseOf(fingerprint) }, model)
        },
        "soc_manufacturer" to socManufacturer,
        "soc_model" to socModel,
        "gpu" to gpu,
        "screen" to screen,
        "density" to density,
        "ram_gb" to ramGb,
        "cpu_cores" to cores,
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

/**
 * 国家/地区档案：让运营商、时区、语言、号码格式保持一致。
 * timezone 即该地区默认时区，locale 即该地区默认语言。
 */
data class CountryProfile(
    val iso: String,
    val label: String,
    val mcc: String,
    val simOperator: String,
    val operatorName: String,
    val timezone: String,
    val locale: String,
    val phonePrefixes: List<String>,
    val phoneLength: Int,
    /** 首都名称（用于界面提示与 GPS 默认坐标说明） */
    val capital: String = "",
    /** 首都纬度（选国家时作为默认 GPS 纬度） */
    val lat: Double = 0.0,
    /** 首都经度（选国家时作为默认 GPS 经度） */
    val lon: Double = 0.0
) {
    /** Country name in the current UI language. */
    val name: String get() = T(label, L10n.countryEn(iso))

    /** International calling code without "+", e.g. "213" for Algeria. */
    val callingCode: String get() = Presets.callingCodes[iso] ?: "1"

    /** All operators known for this country: (MCC+MNC, name). The profile's own operator is first. */
    val operators: List<Pair<String, String>> get() {
        val extra = Presets.extraOperators[iso].orEmpty()
        val list = ArrayList<Pair<String, String>>()
        list.add(simOperator to operatorName)
        for (e in extra) if (list.none { it.first == e.first }) list.add(e)
        return list
    }
}

/** 离线地名库条目（assets/places.json）：用于地图选点对话框的关键字搜索 */
data class Place(
    val name: String,
    val en: String,
    val country: String,
    val lat: Double,
    val lon: Double
)

object Presets {

    // ------------------------------------------------------------------ 机型库（assets/models.json）

    /** 一个品牌分组（仅用于界面归类；机型 Build 字段保持指纹原值） */
    data class ModelGroup(val id: String, val name: String, val en: String, val models: List<ModelPreset>)

    @Volatile
    private var cachedGroups: List<ModelGroup>? = null

    // ------------------------------------------------------------------ 离线地名库（assets/places.json）

    @Volatile
    private var cachedPlaces: List<Place>? = null

    /** 读取离线地名库（各国首都 + 主要城市，含中文名、英文名、国家、经纬度） */
    fun places(ctx: Context): List<Place> {
        cachedPlaces?.let { return it }
        synchronized(this) {
            cachedPlaces?.let { return it }
            val out = ArrayList<Place>()
            try {
                val text = ctx.applicationContext.assets.open("places.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
                val arr = JSONObject(text).optJSONArray("places") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    out.add(Place(o.optString("n"), o.optString("e"), o.optString("c"), o.optDouble("lat", Double.NaN), o.optDouble("lon", Double.NaN)))
                }
            } catch (e: Exception) {
                android.util.Log.w("DeviceSpoof", "Failed to read place library: " + e)
            }
            cachedPlaces = out
            return out
        }
    }

    // ------------------------------------------------------------------ 机型库（assets/models.json）

    /** 读取并解析 assets/models.json（首次调用后缓存） */
    fun groups(ctx: Context): List<ModelGroup> {
        cachedGroups?.let { return it }
        synchronized(this) {
            cachedGroups?.let { return it }
            val list = loadGroups(ctx.applicationContext)
            cachedGroups = list
            return list
        }
    }

    /** 全部机型（供「随机全部」使用） */
    fun allModels(ctx: Context): List<ModelPreset> = groups(ctx).flatMap { it.models }

    private fun loadGroups(ctx: Context): List<ModelGroup> {
        val out = ArrayList<ModelGroup>()
        try {
            val text = ctx.assets.open("models.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
            val root = JSONObject(text)
            val arr = root.optJSONArray("brands") ?: return out
            for (i in 0 until arr.length()) {
                val b = arr.optJSONObject(i) ?: continue
                val marr = b.optJSONArray("models") ?: continue
                val models = ArrayList<ModelPreset>()
                for (j in 0 until marr.length()) {
                    val m = marr.optJSONObject(j) ?: continue
                    models.add(
                        ModelPreset(
                            name = m.optString("name"),
                            brand = m.optString("brand"),
                            manufacturer = m.optString("manufacturer"),
                            model = m.optString("model"),
                            device = m.optString("device"),
                            product = m.optString("product"),
                            board = m.optString("board"),
                            hardware = m.optString("hardware"),
                            display = m.optString("display"),
                            buildId = m.optString("buildId"),
                            bootloader = m.optString("bootloader"),
                            fingerprint = m.optString("fingerprint"),
                            release = m.optString("release"),
                            userAgent = m.optString("userAgent"),
                            deviceName = m.optString("deviceName"),
                            socManufacturer = m.optString("socManufacturer"),
                            socModel = m.optString("socModel"),
                            gpu = m.optString("gpu"),
                            screen = m.optString("screen"),
                            density = m.optString("density"),
                            ramGb = m.optString("ramGb"),
                            cores = m.optString("cores")
                        ).let { Gen.complete(it) }
                    )
                }
                if (models.isNotEmpty()) {
                    out.add(ModelGroup(b.optString("id"), b.optString("name"), b.optString("en"), models))
                }
            }
        } catch (e: Exception) {
            android.util.Log.w("DeviceSpoof", "Failed to read model library: " + e)
        }
        return out
    }

    /** 103 个国家/地区档案；locale 与 timezone 一一对应 */
    val countries: List<CountryProfile> = listOf(
        // ---------- 亚洲 ----------
        CountryProfile("cn", "中国", "460", "46000", "China Mobile", "Asia/Shanghai", "zh-CN", listOf("138", "139", "150", "158", "186"), 11, "北京", 39.9057, 116.3913),
        CountryProfile("hk", "中国香港", "454", "45400", "CSL", "Asia/Hong_Kong", "zh-HK", listOf("51", "56", "61", "91"), 8, "香港", 22.2766, 114.1693),
        CountryProfile("mo", "中国澳门", "455", "45501", "CTM", "Asia/Macau", "zh-MO", listOf("62", "66"), 8, "澳门", 22.1758, 113.5514),
        CountryProfile("tw", "中国台湾", "466", "46692", "Chunghwa Telecom", "Asia/Taipei", "zh-TW", listOf("09"), 10, "台北", 25.033, 121.5654),
        CountryProfile("sg", "新加坡", "525", "52501", "SingTel", "Asia/Singapore", "en-SG", listOf("81", "82", "91"), 8, "新加坡", 1.2899, 103.8519),
        CountryProfile("jp", "日本", "440", "44010", "NTT DOCOMO", "Asia/Tokyo", "ja-JP", listOf("090", "080"), 11, "东京", 35.6769, 139.7639),
        CountryProfile("kr", "韩国", "450", "45005", "SK Telecom", "Asia/Seoul", "ko-KR", listOf("010"), 11, "首尔", 37.5667, 126.9783),
        CountryProfile("my", "马来西亚", "502", "50212", "Maxis", "Asia/Kuala_Lumpur", "ms-MY", listOf("01"), 9, "吉隆坡", 3.1517, 101.6942),
        CountryProfile("th", "泰国", "520", "52001", "AIS", "Asia/Bangkok", "th-TH", listOf("08", "09"), 9, "曼谷", 13.7525, 100.4935),
        CountryProfile("vn", "越南", "452", "45201", "Mobifone", "Asia/Ho_Chi_Minh", "vi-VN", listOf("09", "03"), 9, "河内", 21.0283, 105.854),
        CountryProfile("ph", "菲律宾", "515", "51502", "Globe", "Asia/Manila", "en-PH", listOf("91", "92"), 10, "马尼拉", 14.5904, 120.9804),
        CountryProfile("id", "印度尼西亚", "510", "51001", "Telkomsel", "Asia/Jakarta", "id-ID", listOf("08"), 10, "雅加达", -6.1754, 106.8272),
        CountryProfile("in", "印度", "404", "40445", "Airtel", "Asia/Kolkata", "en-IN", listOf("70", "80", "90", "98"), 10, "新德里", 28.6139, 77.209),
        CountryProfile("pk", "巴基斯坦", "410", "41001", "Jazz", "Asia/Karachi", "en-PK", listOf("03"), 10, "伊斯兰堡", 33.6938, 73.0652),
        CountryProfile("bd", "孟加拉国", "470", "47001", "Grameenphone", "Asia/Dhaka", "bn-BD", listOf("017", "018"), 10, "达卡", 23.7644, 90.389),
        CountryProfile("lk", "斯里兰卡", "413", "41301", "Dialog", "Asia/Colombo", "si-LK", listOf("07"), 9, "科伦坡", 6.9389, 79.8542),
        CountryProfile("np", "尼泊尔", "429", "42901", "Nepal Telecom", "Asia/Kathmandu", "ne-NP", listOf("98"), 10, "加德满都", 27.7083, 85.3206),
        CountryProfile("mm", "缅甸", "414", "41401", "MPT", "Asia/Yangon", "my-MM", listOf("09"), 9, "内比都", 19.7753, 96.1033),
        CountryProfile("kh", "柬埔寨", "456", "45601", "Cellcard", "Asia/Phnom_Penh", "km-KH", listOf("01", "09"), 9, "金边", 11.5683, 104.9224),
        CountryProfile("la", "老挝", "457", "45701", "Lao Telecom", "Asia/Vientiane", "lo-LA", listOf("20"), 8, "万象", 17.9641, 102.6134),
        CountryProfile("mn", "蒙古", "428", "42800", "Mobicom", "Asia/Ulaanbaatar", "mn-MN", listOf("88", "99"), 8, "乌兰巴托", 47.9185, 106.9177),
        CountryProfile("kz", "哈萨克斯坦", "401", "40101", "Beeline", "Asia/Almaty", "kk-KZ", listOf("70", "77"), 10, "阿斯塔纳", 51.1283, 71.4305),
        CountryProfile("uz", "乌兹别克斯坦", "434", "43404", "Beeline", "Asia/Tashkent", "uz-UZ", listOf("90", "91"), 9, "塔什干", 41.3123, 69.2787),
        CountryProfile("af", "阿富汗", "412", "41201", "Roshan", "Asia/Kabul", "fa-AF", listOf("07"), 9, "喀布尔", 34.527, 69.1851),
        CountryProfile("ge", "格鲁吉亚", "282", "28201", "Magti", "Asia/Tbilisi", "ka-GE", listOf("5"), 9, "第比利斯", 41.6935, 44.8014),
        CountryProfile("am", "亚美尼亚", "283", "28301", "VivaCell", "Asia/Yerevan", "hy-AM", listOf("9"), 8, "埃里温", 40.1777, 44.5126),
        CountryProfile("az", "阿塞拜疆", "400", "40001", "Azercell", "Asia/Baku", "az-AZ", listOf("50", "51"), 9, "巴库", 40.3756, 49.8328),
        CountryProfile("ae", "阿联酋", "424", "42402", "Etisalat", "Asia/Dubai", "ar-AE", listOf("05"), 9, "阿布扎比", 24.4538, 54.3774),
        CountryProfile("sa", "沙特阿拉伯", "420", "42001", "STC", "Asia/Riyadh", "ar-SA", listOf("05"), 9, "利雅得", 24.6389, 46.716),
        CountryProfile("qa", "卡塔尔", "427", "42701", "Ooredoo", "Asia/Qatar", "ar-QA", listOf("33", "55"), 8, "多哈", 25.2856, 51.5264),
        CountryProfile("kw", "科威特", "419", "41902", "Zain", "Asia/Kuwait", "ar-KW", listOf("5", "6"), 8, "科威特城", 29.3797, 47.9734),
        CountryProfile("bh", "巴林", "426", "42601", "Batelco", "Asia/Bahrain", "ar-BH", listOf("3"), 8, "麦纳麦", 26.2235, 50.5822),
        CountryProfile("om", "阿曼", "422", "42202", "Omantel", "Asia/Muscat", "ar-OM", listOf("9"), 8, "马斯喀特", 23.6124, 58.5938),
        CountryProfile("jo", "约旦", "416", "41601", "Zain", "Asia/Amman", "ar-JO", listOf("07"), 9, "安曼", 31.9516, 35.924),
        CountryProfile("lb", "黎巴嫩", "415", "41501", "Alfa", "Asia/Beirut", "ar-LB", listOf("03", "70"), 8, "贝鲁特", 33.8959, 35.4784),
        CountryProfile("il", "以色列", "425", "42501", "Partner", "Asia/Jerusalem", "he-IL", listOf("05"), 9, "耶路撒冷", 31.7788, 35.2258),
        CountryProfile("tr", "土耳其", "286", "28601", "Turkcell", "Europe/Istanbul", "tr-TR", listOf("05"), 10, "安卡拉", 39.9208, 32.854),
        CountryProfile("ir", "伊朗", "432", "43211", "MCI", "Asia/Tehran", "fa-IR", listOf("09"), 10, "德黑兰", 35.6893, 51.3896),
        CountryProfile("iq", "伊拉克", "418", "41801", "Zain Iraq", "Asia/Baghdad", "ar-IQ", listOf("07"), 10, "巴格达", 33.3062, 44.3872),
        CountryProfile("cy", "塞浦路斯", "280", "28001", "Cyta", "Asia/Nicosia", "el-CY", listOf("99"), 8, "尼科西亚", 35.1747, 33.3639),

        // ---------- 非洲 ----------
        CountryProfile("eg", "埃及", "602", "60201", "Vodafone Egypt", "Africa/Cairo", "ar-EG", listOf("01"), 10, "开罗", 30.0444, 31.2357),
        CountryProfile("ma", "摩洛哥", "604", "60401", "IAM", "Africa/Casablanca", "ar-MA", listOf("06"), 9, "拉巴特", 34.0218, -6.8409),
        CountryProfile("dz", "阿尔及利亚", "603", "60301", "Mobilis", "Africa/Algiers", "ar-DZ", listOf("05", "06"), 9, "阿尔及尔", 36.7729, 3.0588),
        CountryProfile("tn", "突尼斯", "605", "60503", "Ooredoo TN", "Africa/Tunis", "ar-TN", listOf("2", "5", "9"), 8, "突尼斯", 36.8002, 10.1858),
        CountryProfile("ng", "尼日利亚", "621", "62130", "MTN", "Africa/Lagos", "en-NG", listOf("08"), 10, "阿布贾", 9.0643, 7.4893),
        CountryProfile("ke", "肯尼亚", "639", "63902", "Safaricom", "Africa/Nairobi", "en-KE", listOf("07"), 9, "内罗毕", -1.289, 36.8173),
        CountryProfile("za", "南非", "655", "65501", "Vodacom", "Africa/Johannesburg", "en-ZA", listOf("07", "08"), 9, "比勒陀利亚", -25.7459, 28.1879),
        CountryProfile("gh", "加纳", "620", "62001", "MTN", "Africa/Accra", "en-GH", listOf("02", "05"), 9, "阿克拉", 5.5571, -0.2012),
        CountryProfile("tz", "坦桑尼亚", "640", "64002", "Vodacom", "Africa/Dar_es_Salaam", "en-TZ", listOf("07"), 9, "多多马", -6.1791, 35.7468),
        CountryProfile("ug", "乌干达", "641", "64101", "MTN", "Africa/Kampala", "en-UG", listOf("07"), 9, "坎帕拉", 0.3177, 32.5814),
        CountryProfile("et", "埃塞俄比亚", "636", "63601", "Ethio Telecom", "Africa/Addis_Ababa", "am-ET", listOf("09"), 9, "亚的斯亚贝巴", 9.0358, 38.7524),
        CountryProfile("sn", "塞内加尔", "608", "60801", "Orange SN", "Africa/Dakar", "fr-SN", listOf("77", "78"), 9, "达喀尔", 14.6934, -17.4479),

        // ---------- 北美洲 ----------
        CountryProfile("us", "美国", "310", "310260", "T-Mobile", "America/New_York", "en-US", listOf("212", "415", "305", "646"), 10, "华盛顿", 38.8951, -77.0364),
        CountryProfile("ca", "加拿大", "302", "302220", "Telus", "America/Toronto", "en-CA", listOf("416", "604", "514"), 10, "渥太华", 45.4209, -75.6901),
        CountryProfile("mx", "墨西哥", "334", "334020", "Telcel", "America/Mexico_City", "es-MX", listOf("55", "81"), 10, "墨西哥城", 19.4326, -99.1332),

        // ---------- 南美洲 ----------
        CountryProfile("br", "巴西", "724", "72402", "TIM", "America/Sao_Paulo", "pt-BR", listOf("11", "21"), 11, "巴西利亚", -15.794, -47.8828),
        CountryProfile("ar", "阿根廷", "722", "722310", "Claro", "America/Argentina/Buenos_Aires", "es-AR", listOf("11"), 10, "布宜诺斯艾利斯", -34.6096, -58.3888),
        CountryProfile("cl", "智利", "730", "73001", "Entel", "America/Santiago", "es-CL", listOf("9"), 9, "圣地亚哥", -33.4377, -70.6511),
        CountryProfile("co", "哥伦比亚", "732", "732101", "Claro", "America/Bogota", "es-CO", listOf("3"), 10, "波哥大", 4.6534, -74.0836),
        CountryProfile("pe", "秘鲁", "716", "71606", "Movistar", "America/Lima", "es-PE", listOf("9"), 9, "利马", -12.046, -77.0306),
        CountryProfile("ve", "委内瑞拉", "734", "73404", "Movistar", "America/Caracas", "es-VE", listOf("04"), 10, "加拉加斯", 10.5061, -66.9146),
        CountryProfile("ec", "厄瓜多尔", "740", "74000", "Movistar", "America/Guayaquil", "es-EC", listOf("09"), 9, "基多", -0.2202, -78.5123),
        CountryProfile("uy", "乌拉圭", "748", "74801", "Antel", "America/Montevideo", "es-UY", listOf("09"), 8, "蒙得维的亚", -34.9059, -56.1913),
        CountryProfile("py", "巴拉圭", "744", "74401", "Tigo", "America/Asuncion", "es-PY", listOf("09"), 9, "亚松森", -25.28, -57.6344),
        CountryProfile("bo", "玻利维亚", "736", "73601", "Viva", "America/La_Paz", "es-BO", listOf("7"), 8, "苏克雷", -19.0477, -65.2594),

        // ---------- 欧洲 ----------
        CountryProfile("gb", "英国", "234", "23415", "Vodafone UK", "Europe/London", "en-GB", listOf("07"), 11, "伦敦", 51.5074, -0.1278),
        CountryProfile("ie", "爱尔兰", "272", "27201", "Vodafone IE", "Europe/Dublin", "en-IE", listOf("08"), 9, "都柏林", 53.3494, -6.2606),
        CountryProfile("fr", "法国", "208", "20801", "Orange F", "Europe/Paris", "fr-FR", listOf("06", "07"), 9, "巴黎", 48.8535, 2.3484),
        CountryProfile("de", "德国", "262", "26201", "Telekom", "Europe/Berlin", "de-DE", listOf("015", "016", "017"), 11, "柏林", 52.5174, 13.3951),
        CountryProfile("it", "意大利", "222", "22210", "TIM", "Europe/Rome", "it-IT", listOf("3"), 10, "罗马", 41.8933, 12.4829),
        CountryProfile("es", "西班牙", "214", "21407", "Movistar", "Europe/Madrid", "es-ES", listOf("6"), 9, "马德里", 40.4168, -3.7035),
        CountryProfile("pt", "葡萄牙", "268", "26801", "MEO", "Europe/Lisbon", "pt-PT", listOf("9"), 9, "里斯本", 38.7078, -9.1366),
        CountryProfile("nl", "荷兰", "204", "20408", "KPN", "Europe/Amsterdam", "nl-NL", listOf("6"), 9, "阿姆斯特丹", 52.3731, 4.8925),
        CountryProfile("be", "比利时", "206", "20601", "Proximus", "Europe/Brussels", "fr-BE", listOf("04"), 9, "布鲁塞尔", 50.8467, 4.3525),
        CountryProfile("ch", "瑞士", "228", "22801", "Swisscom", "Europe/Zurich", "de-CH", listOf("07"), 9, "伯尔尼", 46.9485, 7.4522),
        CountryProfile("at", "奥地利", "232", "23201", "A1", "Europe/Vienna", "de-AT", listOf("06"), 10, "维也纳", 48.2084, 16.3725),
        CountryProfile("se", "瑞典", "240", "24001", "Telia", "Europe/Stockholm", "sv-SE", listOf("07"), 9, "斯德哥尔摩", 59.3251, 18.0711),
        CountryProfile("no", "挪威", "242", "24201", "Telenor", "Europe/Oslo", "nb-NO", listOf("4", "9"), 8, "奥斯陆", 59.9133, 10.739),
        CountryProfile("dk", "丹麦", "238", "23801", "TDC", "Europe/Copenhagen", "da-DK", listOf("2", "3"), 8, "哥本哈根", 55.6867, 12.5701),
        CountryProfile("fi", "芬兰", "244", "24491", "Telia", "Europe/Helsinki", "fi-FI", listOf("04"), 9, "赫尔辛基", 60.1666, 24.9435),
        CountryProfile("pl", "波兰", "260", "26001", "Plus", "Europe/Warsaw", "pl-PL", listOf("5", "6"), 9, "华沙", 52.232, 21.0067),
        CountryProfile("cz", "捷克", "230", "23001", "T-Mobile CZ", "Europe/Prague", "cs-CZ", listOf("6", "7"), 9, "布拉格", 50.0875, 14.4213),
        CountryProfile("sk", "斯洛伐克", "231", "23101", "Orange SK", "Europe/Bratislava", "sk-SK", listOf("09"), 9, "布拉迪斯拉发", 48.1435, 17.1083),
        CountryProfile("hu", "匈牙利", "216", "21601", "Telekom HU", "Europe/Budapest", "hu-HU", listOf("20", "30"), 9, "布达佩斯", 47.4979, 19.0402),
        CountryProfile("ro", "罗马尼亚", "226", "22601", "Orange RO", "Europe/Bucharest", "ro-RO", listOf("07"), 9, "布加勒斯特", 44.4361, 26.1027),
        CountryProfile("bg", "保加利亚", "284", "28401", "A1 BG", "Europe/Sofia", "bg-BG", listOf("08"), 9, "索非亚", 42.6977, 23.3217),
        CountryProfile("gr", "希腊", "202", "20201", "Cosmote", "Europe/Athens", "el-GR", listOf("69"), 10, "雅典", 37.9756, 23.7348),
        CountryProfile("hr", "克罗地亚", "219", "21901", "T-Mobile HR", "Europe/Zagreb", "hr-HR", listOf("09"), 9, "萨格勒布", 45.8426, 15.9622),
        CountryProfile("rs", "塞尔维亚", "220", "22001", "MTS", "Europe/Belgrade", "sr-RS", listOf("06"), 9, "贝尔格莱德", 44.8178, 20.4569),
        CountryProfile("ua", "乌克兰", "255", "25501", "Kyivstar", "Europe/Kiev", "uk-UA", listOf("05", "06"), 9, "基辅", 50.45, 30.5241),
        CountryProfile("ru", "俄罗斯", "250", "25001", "MTS", "Europe/Moscow", "ru-RU", listOf("9"), 10, "莫斯科", 55.7505, 37.6175),
        CountryProfile("by", "白俄罗斯", "257", "25701", "A1", "Europe/Minsk", "be-BY", listOf("29", "33"), 9, "明斯克", 53.9025, 27.5618),
        CountryProfile("lt", "立陶宛", "246", "24601", "Telia", "Europe/Vilnius", "lt-LT", listOf("6"), 8, "维尔纽斯", 54.687, 25.2829),
        CountryProfile("lv", "拉脱维亚", "247", "24701", "LMT", "Europe/Riga", "lv-LV", listOf("2"), 8, "里加", 56.9494, 24.1052),
        CountryProfile("ee", "爱沙尼亚", "248", "24801", "Telia EE", "Europe/Tallinn", "et-EE", listOf("5"), 8, "塔林", 59.4372, 24.7573),
        CountryProfile("si", "斯洛文尼亚", "293", "29340", "A1 SI", "Europe/Ljubljana", "sl-SI", listOf("03", "04"), 9, "卢布尔雅那", 46.05, 14.5069),
        CountryProfile("is", "冰岛", "274", "27401", "Siminn", "Atlantic/Reykjavik", "is-IS", listOf("6", "7"), 7, "雷克雅未克", 64.146, -21.9422),
        CountryProfile("lu", "卢森堡", "270", "27001", "POST", "Europe/Luxembourg", "fr-LU", listOf("6"), 9, "卢森堡", 49.6113, 6.1298),
        CountryProfile("mt", "马耳他", "278", "27801", "Vodafone MT", "Europe/Malta", "mt-MT", listOf("7", "9"), 8, "瓦莱塔", 35.899, 14.5137),

        // ---------- 大洋洲 ----------
        CountryProfile("au", "澳大利亚", "505", "50501", "Telstra", "Australia/Sydney", "en-AU", listOf("04"), 9, "堪培拉", -35.2976, 149.1013),
        CountryProfile("nz", "新西兰", "530", "53001", "Vodafone NZ", "Pacific/Auckland", "en-NZ", listOf("02"), 9, "惠灵顿", -41.2888, 174.7772),
        CountryProfile("fj", "斐济", "542", "54201", "Vodafone Fiji", "Pacific/Fiji", "en-FJ", listOf("7", "9"), 7, "苏瓦", -18.1416, 178.4422),
        CountryProfile("pg", "巴布亚新几内亚", "537", "53701", "Digicel", "Pacific/Port_Moresby", "en-PG", listOf("7"), 8, "莫尔兹比港", -9.4743, 147.16)
    )

    /** International calling codes (used for ICCID and phone numbers). */
    val callingCodes: Map<String, String> = mapOf(
        "cn" to "86",
        "hk" to "852",
        "mo" to "853",
        "tw" to "886",
        "sg" to "65",
        "jp" to "81",
        "kr" to "82",
        "my" to "60",
        "th" to "66",
        "vn" to "84",
        "ph" to "63",
        "id" to "62",
        "in" to "91",
        "pk" to "92",
        "bd" to "880",
        "lk" to "94",
        "np" to "977",
        "mm" to "95",
        "kh" to "855",
        "la" to "856",
        "mn" to "976",
        "kz" to "7",
        "uz" to "998",
        "af" to "93",
        "ge" to "995",
        "am" to "374",
        "az" to "994",
        "ae" to "971",
        "sa" to "966",
        "qa" to "974",
        "kw" to "965",
        "bh" to "973",
        "om" to "968",
        "jo" to "962",
        "lb" to "961",
        "il" to "972",
        "tr" to "90",
        "ir" to "98",
        "iq" to "964",
        "cy" to "357",
        "eg" to "20",
        "ma" to "212",
        "dz" to "213",
        "tn" to "216",
        "ng" to "234",
        "ke" to "254",
        "za" to "27",
        "gh" to "233",
        "tz" to "255",
        "ug" to "256",
        "et" to "251",
        "sn" to "221",
        "us" to "1",
        "ca" to "1",
        "mx" to "52",
        "br" to "55",
        "ar" to "54",
        "cl" to "56",
        "co" to "57",
        "pe" to "51",
        "ve" to "58",
        "ec" to "593",
        "uy" to "598",
        "py" to "595",
        "bo" to "591",
        "gb" to "44",
        "ie" to "353",
        "fr" to "33",
        "de" to "49",
        "it" to "39",
        "es" to "34",
        "pt" to "351",
        "nl" to "31",
        "be" to "32",
        "ch" to "41",
        "at" to "43",
        "se" to "46",
        "no" to "47",
        "dk" to "45",
        "fi" to "358",
        "pl" to "48",
        "cz" to "420",
        "sk" to "421",
        "hu" to "36",
        "ro" to "40",
        "bg" to "359",
        "gr" to "30",
        "hr" to "385",
        "rs" to "381",
        "ua" to "380",
        "ru" to "7",
        "by" to "375",
        "lt" to "370",
        "lv" to "371",
        "ee" to "372",
        "si" to "386",
        "is" to "354",
        "lu" to "352",
        "mt" to "356",
        "au" to "61",
        "nz" to "64",
        "fj" to "679",
        "pg" to "675"
    )

    /** More operators for countries with several big carriers: iso -> [(MCC+MNC, name)]. */
    val extraOperators: Map<String, List<Pair<String, String>>> = mapOf(
        "cn" to listOf("46000" to "China Mobile", "46001" to "China Unicom", "46011" to "China Telecom"),
        "dz" to listOf("60301" to "Mobilis", "60302" to "Djezzy", "60303" to "Ooredoo DZ"),
        "tn" to listOf("60503" to "Ooredoo TN", "60502" to "Tunisie Telecom", "60501" to "Orange TN"),
        "ma" to listOf("60401" to "IAM", "60400" to "Orange MA", "60402" to "inwi"),
        "eg" to listOf("60201" to "Vodafone Egypt", "60202" to "Orange EG", "60203" to "Etisalat EG", "60204" to "WE"),
        "sa" to listOf("42001" to "STC", "42003" to "Mobily", "42004" to "Zain SA"),
        "ae" to listOf("42402" to "Etisalat", "42403" to "du"),
        "fr" to listOf("20801" to "Orange F", "20810" to "SFR", "20820" to "Bouygues", "20815" to "Free"),
        "gb" to listOf("23415" to "Vodafone UK", "23410" to "O2 UK", "23430" to "EE", "23420" to "Three"),
        "de" to listOf("26201" to "Telekom", "26202" to "Vodafone DE", "26203" to "O2 DE"),
        "es" to listOf("21407" to "Movistar", "21401" to "Vodafone ES", "21403" to "Orange ES"),
        "it" to listOf("22210" to "TIM", "22201" to "Vodafone IT", "22288" to "WINDTRE"),
        "us" to listOf("310260" to "T-Mobile", "310410" to "AT&T", "311480" to "Verizon"),
        "ca" to listOf("302220" to "Telus", "302720" to "Rogers", "302610" to "Bell"),
        "tr" to listOf("28601" to "Turkcell", "28602" to "Vodafone TR", "28603" to "Turk Telekom"),
        "jp" to listOf("44010" to "NTT DOCOMO", "44020" to "SoftBank", "44051" to "au"),
        "kr" to listOf("45005" to "SK Telecom", "45008" to "KT", "45006" to "LG U+"),
        "in" to listOf("40445" to "Airtel", "405857" to "Jio", "40420" to "Vi"),
        "ru" to listOf("25001" to "MTS", "25002" to "MegaFon", "25099" to "Beeline"),
        "hk" to listOf("45400" to "CSL", "45403" to "3 HK", "45412" to "CMHK"),
        "tw" to listOf("46692" to "Chunghwa Telecom", "46697" to "Taiwan Mobile", "46601" to "FarEasTone"),
        "ng" to listOf("62130" to "MTN", "62120" to "Airtel NG", "62150" to "Glo"),
        "br" to listOf("72402" to "TIM", "72405" to "Claro BR", "72406" to "Vivo")
    )

    /** 按语言地区标签找国家档案（用于自动匹配时区） */
    fun byLocale(tag: String): CountryProfile? =
        countries.firstOrNull { it.locale.equals(tag.trim(), ignoreCase = true) }

    /** 按国家码找国家档案 */
    fun byIso(iso: String): CountryProfile? =
        countries.firstOrNull { it.iso.equals(iso.trim(), ignoreCase = true) }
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

    /** IMEI on a random real TAC prefix "86" (Chinese allocations), or on a given 8-digit TAC. */
    fun imei(tac: String? = null): String {
        val t = if (tac != null && tac.length == 8 && tac.all { it.isDigit() }) tac else "86" + digits(6)
        return luhnComplete(t + digits(6))
    }

    /** ICCID = 89 + country calling code + issuer/account digits, 19 digits incl. Luhn check digit. */
    fun iccid(callingCode: String = "86", mnc: String = ""): String {
        val head = "89" + callingCode + mnc.takeLast(2).padStart(2, '0')
        return luhnComplete(head + digits((18 - head.length).coerceAtLeast(4)))
    }

    /** IMSI = the full MCC+MNC of the operator + MSIN, 15 digits total. */
    fun imsi(simOperator: String): String = simOperator + digits((15 - simOperator.length).coerceAtLeast(9))

    fun meid(): String = "A00000" + hex(8).uppercase()

    /**
     * eUICC ID: 32 digits, "89" + GSMA prefix, last two digits are an ISO 7064 mod 97-10 check
     * (the whole number mod 97 == 1), like real eSIM chips.
     */
    fun eid(): String {
        val body = "8904903200" + digits(20)
        val r = java.math.BigInteger(body + "00").mod(java.math.BigInteger.valueOf(97)).toInt()
        return body + String.format(java.util.Locale.US, "%02d", 98 - r)
    }

    fun serial(): String = alnum(10)

    fun mac(): String = "02" + (1..5).joinToString("") { ":" + hex(2) }

    fun ssid(): String = pick(SSID_PREFIX) + hex(4).uppercase()

    fun androidId(): String = hex(16)

    /** E.164 phone number: +callingCode + national number (prefix's leading 0 dropped). */
    fun phone(c: CountryProfile): String {
        val prefix = pick(c.phonePrefixes)
        val national = (prefix + digits(c.phoneLength)).take(c.phoneLength).trimStart('0')
        return "+" + c.callingCode + national
    }

    fun intIn(from: Int, to: Int): Int = from + rnd.nextInt(to - from + 1)

    fun longIn(from: Long, to: Long): Long = from + (rnd.nextDouble() * (to - from)).toLong()
}