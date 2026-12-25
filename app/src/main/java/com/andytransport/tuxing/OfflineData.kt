package com.andytransport.tuxing

import android.content.Context
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.zip.GZIPInputStream

/// 离线时刻数据包（预置进包，完全离线）
/// trains.json.gz：12,127 趟 / 3,293 站，服务期 2026-12-01 至 2027-03-06
/// 来源 wensimehrp/chinese-railway-gtfs，CC BY 4.0，已做格式转换（关于页署名）
object OfflineData {

    @Volatile
    var loaded: Boolean = false
        private set

    @Volatile
    var loadError: String? = null
        private set

    @Volatile
    private var feedVersion: String = "20261216"
    private const val FEED_START_TEXT = "2026-12-01"
    private const val FEED_END_TEXT = "2027-03-06"

    private var stations: List<Station> = emptyList()

    // 同名站一对多：离线包有 25 个站名各有两个电报码下标（坐标相同、同一车站），
    // 查询须对全部同名下标取并集，只取一个会漏掉停在另一个码下的车次。
    private val stationIndicesByName = HashMap<String, MutableList<Int>>()
    private val services = HashMap<String, String>()
    private var trains: List<OfflineTrain> = emptyList()
    private val trainByCode = HashMap<String, OfflineTrain>()
    private val trainsByStation = HashMap<Int, MutableList<Int>>()

    // 日历基准 2026-12-01，共 96 天
    private val calendarBase: LocalDate = LocalDate.of(2026, 12, 1)
    private const val CALENDAR_DAYS = 96

    val feedStartText: String get() = FEED_START_TEXT
    val feedEndText: String get() = FEED_END_TEXT
    val feedVersionText: String get() = feedVersion
    val trainCount: Int get() = trains.size
    val stationCount: Int get() = stations.size
    val packDateRange: ClosedRange<LocalDate> get() = calendarBase..calendarBase.plusDays((CALENDAR_DAYS - 1).toLong())

    fun allStations(): List<Station> = stations

    fun allTrains(): List<OfflineTrain> = trains

    fun load(context: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            try {
                val raw = readPackJson(context)
                parse(raw)
            } catch (t: Throwable) {
                loadError = "离线数据包解析失败：${t.message ?: t.javaClass.simpleName}"
            }
        }
    }

    /// 读取预置离线包。仓库里是 assets/trains.json.gz（750 KB）；
    /// Android 打包（aapt）会把 .gz 资源自动解压并去掉 .gz 后缀（APK 内为 assets/trains.json），
    /// 所以这里两种形态都兼容：先试 GZIP 流，再试已解压的明文 JSON。
    private fun readPackJson(context: Context): String {
        try {
            val bytes = context.assets.open("trains.json.gz").use { it.readBytes() }
            if (bytes.size >= 2 && bytes[0] == 0x1f.toByte() && bytes[1] == 0x8b.toByte()) {
                val out = ByteArrayOutputStream(3_000_000)
                GZIPInputStream(bytes.inputStream()).use { gzip ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        val n = gzip.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                    }
                }
                return String(out.toByteArray(), Charsets.UTF_8)
            }
            return String(bytes, Charsets.UTF_8)
        } catch (_: Exception) {
        }
        return context.assets.open("trains.json").use { String(it.readBytes(), Charsets.UTF_8) }
    }

    private fun parse(raw: String) {
        val obj = JSONObject(raw)
        val meta = obj.optJSONObject("meta")
        feedVersion = meta?.optString("feed_version", "20261216") ?: "20261216"

        val stArr = obj.optJSONArray("stations")
        val stList = ArrayList<Station>(stArr?.length() ?: 3293)
        if (stArr != null) {
            for (i in 0 until stArr.length()) {
                val a = stArr.optJSONArray(i) ?: continue
                val code = a.optString(0, "")
                val name = a.optString(1, "")
                stList.add(Station(name, code))
            }
        }
        stations = stList
        stationIndicesByName.clear()
        for (i in stList.indices) {
            stationIndicesByName.getOrPut(stList[i].name) { ArrayList() }.add(i)
        }

        services.clear()
        val svcObj = obj.optJSONObject("services")
        if (svcObj != null) {
            val keys = svcObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                services[k] = svcObj.optString(k, "")
            }
        }

        val trArr = obj.optJSONArray("trains")
        val trList = ArrayList<OfflineTrain>(trArr?.length() ?: 12127)
        trainByCode.clear()
        trainsByStation.clear()
        if (trArr != null) {
            for (i in 0 until trArr.length()) {
                val d = trArr.optJSONObject(i) ?: continue
                val code = d.optString("c", "")
                if (code.isEmpty()) continue
                val stopsRaw = d.optJSONArray("stops")
                val stops = ArrayList<OfflineStop>(stopsRaw?.length() ?: 8)
                if (stopsRaw != null) {
                    for (j in 0 until stopsRaw.length()) {
                        val a = stopsRaw.optJSONArray(j) ?: continue
                        if (a.length() >= 3) {
                            stops.add(OfflineStop(a.optInt(0), a.optInt(1), a.optInt(2)))
                        }
                    }
                }
                trList.add(
                    OfflineTrain(
                        code = code,
                        fromName = d.optString("from", ""),
                        toName = d.optString("to", ""),
                        service = d.optString("svc", ""),
                        stops = stops
                    )
                )
            }
        }
        trains = trList
        for (i in trList.indices) {
            val t = trList[i]
            trainByCode[t.code] = t
            for (s in t.stops) {
                trainsByStation.getOrPut(s.stationIdx) { ArrayList() }.add(i)
            }
        }
        if (trList.isEmpty()) {
            loadError = "离线数据包为空"
        } else {
            loadError = null
            loaded = true
        }
    }

    // MARK: - 开行日历

    fun dayOffset(date: LocalDate): Int? {
        val off = ChronoUnit.DAYS.between(calendarBase, date).toInt()
        return if (off in 0 until CALENDAR_DAYS) off else null
    }

    fun runs(train: OfflineTrain, date: LocalDate): Boolean {
        val off = dayOffset(date) ?: return false
        val days = services[train.service] ?: return false
        return off < days.length && days[off] == '1'
    }

    // MARK: - 站到站查询

    /// 离线查询：出发站到到达站、按开行日历过滤。
    /// 同名站（两个电报码）全部下标取并集、按车次去重，避免漏车。
    fun query(from: Station, to: Station, date: LocalDate): List<TrainResult> {
        val fis = stationIndicesByName[from.name] ?: return emptyList()
        val tis = stationIndicesByName[to.name] ?: return emptyList()
        val fiSet = fis.toHashSet()
        val tiSet = tis.toHashSet()
        val candidateIdx = HashSet<Int>()
        for (fi in fis) candidateIdx.addAll(trainsByStation[fi] ?: emptyList())
        val out = ArrayList<TrainResult>()
        for (idx in candidateIdx) {
            val t = trains[idx]
            if (!runs(t, date)) continue
            var fPos = -1
            var tPos = -1
            for (k in t.stops.indices) {
                if (fPos < 0 && fiSet.contains(t.stops[k].stationIdx)) fPos = k
                if (tPos < 0 && tiSet.contains(t.stops[k].stationIdx)) tPos = k
            }
            if (fPos < 0 || tPos < 0 || fPos >= tPos) continue
            val fs = t.stops[fPos]
            val ts = t.stops[tPos]
            out.add(TrainResult(t, fs, ts))
        }
        out.sortBy { it.departMin }
        return out
    }

    /// 同名站的规范下标（第一个），供地图线网去重用
    fun canonicalStationIdx(idx: Int): Int {
        if (idx !in stations.indices) return idx
        return stationIndicesByName[stations[idx].name]?.firstOrNull() ?: idx
    }

    fun stationName(idx: Int): String = if (idx in stations.indices) stations[idx].name else ""

    fun searchStations(keyword: String): List<Station> {
        val k = keyword.trim()
        fun dedupByName(list: List<Station>): List<Station> {
            val seen = HashSet<String>()
            return list.filter { seen.add(it.name) }
        }
        if (k.isEmpty()) return dedupByName(stations).take(80)
        val up = k.uppercase()
        val matched = stations.filter { it.name.contains(k) || it.code == up || it.code.startsWith(up) }
            .sortedBy { if (it.name == k) 0 else 1 }
        return dedupByName(matched).take(120)
    }

    /// 交路时空图用：按车次号取离线停站时刻（本地，不联网）
    fun timetable(code: String): List<TrainStop>? {
        val c = code.uppercase()
        var train = trainByCode[c]
        if (train == null) {
            // G692/3 -> G692 或 G693
            val parts = c.split("/")
            val head = c.takeWhile { it.isLetter() }
            val digits = c.drop(head.length).takeWhile { it.isDigit() }
            for ((pi, part) in parts.withIndex()) {
                if (pi == 0) {
                    trainByCode[head + digits]?.let { train = it; break }
                } else {
                    val base = if (digits.length > part.length) digits.dropLast(part.length) else ""
                    trainByCode[head + base + part]?.let { train = it; break }
                }
            }
        }
        val t = train ?: return null
        return t.stops.mapIndexed { i, s ->
            TrainStop(
                stationName = stationName(s.stationIdx),
                arrive = fmtMin(s.arriveMin),
                depart = fmtMin(s.departMin),
                stationNo = i + 1
            )
        }
    }

    // MARK: - 按车次号查询（离线包，不联网）

    /// 车次号规范化：去空格、转大写（如 g21 -> G21）
    fun normalizedTrainCode(raw: String): String =
        raw.uppercase().filter { !it.isWhitespace() }

    /// 精确按车次号查（不分大小写）；查不到返回 null，不编造
    fun train(code: String): OfflineTrain? = trainByCode[normalizedTrainCode(code)]

    /// 部分车次号候选：精确命中排第一，其余按车次号前缀匹配（如 G2 -> G2、G21、G200…）
    fun searchTrains(raw: String, limit: Int = 50): List<OfflineTrain> {
        val q = normalizedTrainCode(raw)
        if (q.isEmpty()) return emptyList()
        val out = ArrayList<OfflineTrain>()
        trainByCode[q]?.let { out.add(it) }
        val rest = trains.filter { it.code != q && it.code.startsWith(q) }
            .sortedWith { a, b ->
                if (a.code.length != b.code.length) a.code.length.compareTo(b.code.length)
                else a.code.compareTo(b.code)
            }
        out.addAll(rest)
        return out.take(limit)
    }

    fun searchTrainCount(raw: String): Int {
        val q = normalizedTrainCode(raw)
        if (q.isEmpty()) return 0
        var n = 0
        for (t in trains) if (t.code.startsWith(q)) n++
        return n
    }

    fun station(named: String): Station? = stationIndicesByName[named]?.firstOrNull()?.let { stations[it] }

    /// 整趟车的结果（始发站 -> 终到站），供车次号查询进详情
    fun fullResult(train: OfflineTrain): TrainResult? {
        val first = train.stops.firstOrNull() ?: return null
        val last = train.stops.lastOrNull() ?: return null
        return TrainResult(train, first, last)
    }

    // MARK: - 同城替代站（离线包站名推断，缺数据不编造组合）

    private val manualCityExtras: Map<String, List<String>> = mapOf(
        "北京" to listOf("清河", "大兴机场", "亦庄"),
        "武汉" to listOf("汉口", "武昌", "天河机场"),
        "深圳" to listOf("福田", "光明城"),
        "成都" to listOf("天府机场", "双流机场", "犀浦"),
        "重庆" to listOf("沙坪坝", "江北机场"),
        "南京" to listOf("仙林", "江宁"),
        "天津" to listOf("滨海", "滨海北", "军粮城北"),
        "上海" to listOf("南翔北", "安亭北"),
        "杭州" to listOf("临平南"),
        "郑州" to listOf("新郑机场"),
        "青岛" to listOf("红岛"),
        "福州" to listOf("长乐东"),
        "济南" to listOf("大明湖"),
        "石家庄" to listOf("正定机场"),
        "广州" to listOf("白云机场北", "白云机场东"),
        "三亚" to listOf("凤凰机场"),
        "徐州" to listOf("观音机场"),
        "银川" to listOf("河东机场"),
        "南宁" to listOf("吴圩机场"),
        "兰州" to listOf("中川机场东")
    )

    private val stationNamesSet: HashSet<String> by lazy { HashSet(stations.map { it.name }) }

    /// 该站所属城市名（推断不到返回站名本身）
    fun cityName(forStationName: String): String {
        for ((city, extras) in manualCityExtras) {
            if (extras.contains(forStationName)) return city
        }
        var best: String? = null
        for (st in stations) {
            if (st.name != forStationName && forStationName.startsWith(st.name) && st.name.length >= 2) {
                if (best == null || st.name.length > best!!.length) best = st.name
            }
        }
        if (best != null) return best!!
        for (suffix in listOf("北", "南", "东", "西")) {
            if (forStationName.endsWith(suffix) && forStationName.length > 2) {
                val base = forStationName.dropLast(1)
                if (stations.any { it.name.startsWith(base) && it.name != forStationName }) {
                    return base
                }
            }
        }
        return forStationName
    }

    /// 同城站列表（含本站，去重；推断不到同城站时只有本站）
    fun sameCityStations(station: Station): List<Station> {
        val city = cityName(station.name)
        val seen = HashSet<String>()
        val out = ArrayList<Station>()
        fun add(st: Station) {
            if (seen.add(st.name)) out.add(st)
        }
        station(named = city)?.let { add(it) }
        for (st in stations) {
            if (st.name.startsWith(city)) add(st)
        }
        for (extra in manualCityExtras[city] ?: emptyList()) {
            station(named = extra)?.let { add(it) }
        }
        if (out.isEmpty()) add(station)
        if (!seen.contains(station.name)) add(station)
        return out
    }

    data class SameCityAlternative(
        val from: Station,
        val to: Station,
        val result: TrainResult
    ) {
        val id: String get() = result.train.code + "|" + from.name + "|" + to.name
    }

    /// 同城其他站组合查询：出发城市站 × 到达城市站，排除原组合，按发车时刻排序
    fun sameCityAlternatives(
        from: Station,
        to: Station,
        date: LocalDate,
        limit: Int = 60
    ): List<SameCityAlternative> {
        val fromCity = sameCityStations(from)
        val toCity = sameCityStations(to)
        if (fromCity.size <= 1 && toCity.size <= 1) return emptyList()
        val out = ArrayList<SameCityAlternative>()
        for (f in fromCity) {
            for (t in toCity) {
                if (f.name == from.name && t.name == to.name) continue
                if (f.name == t.name) continue
                for (r in query(f, t, date)) {
                    out.add(SameCityAlternative(f, t, r))
                }
            }
        }
        out.sortBy { it.result.departMin }
        return out.take(limit)
    }

    // MARK: - 疑似改号候选（调图对比，离线包推测，不写死）

    data class RenumberCandidate(
        val train: OfflineTrain,
        val departDiffMin: Int,
        val arriveDiffMin: Int,
        val commonStops: Int,
        val oldStopCount: Int,
        val newStopCount: Int
    ) {
        val basisText: String get() {
            val dep = if (departDiffMin == 0) "始发时刻相同" else "始发时刻差 $departDiffMin 分钟"
            val arr = if (arriveDiffMin == 0) "终到时刻相同" else "终到时刻差 $arriveDiffMin 分钟"
            return "始发终到相同（${train.fromName} → ${train.toName}）· $dep · $arr · 共同停站 $commonStops/${maxOf(oldStopCount, newStopCount)} 站"
        }
    }

    fun renumberCandidates(
        old: OfflineTrain,
        before: LocalDate,
        after: LocalDate,
        limit: Int = 3
    ): List<RenumberCandidate> {
        val oldFirst = old.stops.firstOrNull() ?: return emptyList()
        val oldLast = old.stops.lastOrNull() ?: return emptyList()
        val oldStopSet = old.stops.map { stationName(it.stationIdx) }.toHashSet()
        val scored = ArrayList<Pair<Double, RenumberCandidate>>()
        for (t in trains) {
            if (t.code == old.code) continue
            if (t.fromName != old.fromName || t.toName != old.toName) continue
            if (!runs(t, after) || runs(t, before)) continue
            val f = t.stops.firstOrNull() ?: continue
            val l = t.stops.lastOrNull() ?: continue
            val depDiff = kotlin.math.abs(f.departMin - oldFirst.departMin)
            val arrDiff = kotlin.math.abs(l.arriveMin - oldLast.arriveMin)
            if (depDiff > 60 || arrDiff > 60) continue
            val common = oldStopSet.intersect(t.stops.map { stationName(it.stationIdx) }.toHashSet()).size
            val sim = common.toDouble() / maxOf(old.stops.size, t.stops.size, 1).toDouble()
            val score = (depDiff + arrDiff).toDouble() + (1 - sim) * 120
            if (score > 110) continue
            scored.add(score to RenumberCandidate(t, depDiff, arrDiff, common, old.stops.size, t.stops.size))
        }
        return scored.sortedBy { it.first }.take(limit).map { it.second }
    }
}
