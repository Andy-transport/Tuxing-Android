package com.andytransport.tuxing

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL

class RailException(message: String) : Exception(message)

/// 全 App 唯一联网处：交路与运用查询（api.rail.re）。
/// 车次 / 调图对比 / 站表全部离线（预置数据包，不发任何请求）。
object RailService {

    private const val UA = "Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) AppleWebKit/605.1.15"
    private const val TIMEOUT_MS = 20_000

    suspend fun sightingsByTrain(code: String): List<Sighting> =
        withContext(Dispatchers.IO) { fetch("https://api.rail.re/train/${code.uppercase()}") }

    /// 车组号精确查（如 CRH2A2001）；只给车型（如 CRH2A）时按系列模糊查，返回该系列记录
    suspend fun sightingsByEmu(emu: String): List<Sighting> =
        withContext(Dispatchers.IO) {
            val normalized = emu.uppercase().replace("-", "").replace(" ", "")
            fetch("https://api.rail.re/emu/$normalized")
        }

    private fun fetch(urlString: String): List<Sighting> {
        val conn = try {
            URL(urlString).openConnection() as HttpURLConnection
        } catch (e: Exception) {
            throw RailException("地址无效")
        }
        try {
            conn.requestMethod = "GET"
            conn.setRequestProperty("User-Agent", UA)
            conn.connectTimeout = TIMEOUT_MS
            conn.readTimeout = TIMEOUT_MS
            val code = conn.responseCode
            if (code != 200) throw RailException("服务器返回 $code")
            val text = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val arr: JSONArray = try {
                JSONArray(text)
            } catch (e: Exception) {
                throw RailException("交路数据没有返回可识别的内容")
            }
            val out = ArrayList<Sighting>(arr.length())
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val date = item.optString("date", "")
                val emu = item.optString("emu_no", "")
                val train = item.optString("train_no", "")
                if (date.isNotEmpty() && emu.isNotEmpty() && train.isNotEmpty()) {
                    out.add(Sighting(date, emu, train))
                }
            }
            out.sortByDescending { it.date }
            return out
        } catch (e: RailException) {
            throw e
        } catch (e: Exception) {
            throw RailException(e.message ?: "网络不可用")
        } finally {
            conn.disconnect()
        }
    }
}

/// 交路链工具。
object RoutingChain {

    /// G692/3 -> [G692, G693]；G693 -> [G693]
    fun expand(code: String): List<String> {
        val parts = code.uppercase().split("/").filter { it.isNotEmpty() }
        val first = parts.firstOrNull() ?: return listOf(code.uppercase())
        val result = ArrayList<String>()
        result.add(first)
        val prefix = first.takeWhile { it.isLetter() }
        val digits = first.drop(prefix.length)
        for (part in parts.drop(1)) {
            if (part.isNotEmpty() && part.all { it.isDigit() }) {
                val n = part.toIntOrNull()
                if (n != null) {
                    result.add(
                        if (digits.length > part.length) prefix + digits.dropLast(part.length) + part
                        else prefix + n.toString()
                    )
                } else {
                    result.add(part)
                }
            } else {
                result.add(part)
            }
        }
        return result
    }

    fun contains(nodeCode: String, target: String): Boolean =
        expand(nodeCode).contains(target.uppercase())

    /// 从车组运用记录里挑一天的全部担当车次（收录全部，不只挂一趟）。
    /// 有目标车次时：取最近一个包含该车次的完整日；找不到返回 null。
    /// 无目标时：取最近一个至少 2 趟的日子，没有则取最近一天。
    fun pickDay(emuSightings: List<Sighting>, target: String?): Pair<String, List<RoutingNode>>? {
        val byDay = HashMap<String, MutableList<Sighting>>()
        for (s in emuSightings) {
            byDay.getOrPut(s.date.take(10)) { ArrayList() }.add(s)
        }
        val days = byDay.keys.sortedDescending()
        fun nodesFor(day: String): List<RoutingNode> {
            val seen = HashSet<String>()
            val out = ArrayList<RoutingNode>()
            val list = byDay[day] ?: return out
            for (s in list.sortedBy { it.date }) {
                val code = s.trainNo.uppercase()
                if (code.isEmpty() || !seen.add(code + s.date)) continue
                out.add(RoutingNode(code, "${s.dateText} · ${s.emuDisplay}"))
            }
            return out
        }
        if (target != null) {
            for (day in days) {
                val dayNodes = nodesFor(day)
                if (dayNodes.any { contains(it.code, target) }) return day to dayNodes
            }
            return null
        }
        for (day in days) {
            if ((byDay[day]?.size ?: 0) >= 2) return day to nodesFor(day)
        }
        val first = days.firstOrNull() ?: return null
        return first to nodesFor(first)
    }

    /// 给链上每趟车取离线数据包经停时刻（本地，不联网），拿不到的跳过。
    fun fetchTimetables(nodes: List<RoutingNode>): Map<String, List<TrainStop>> {
        val result = HashMap<String, List<TrainStop>>()
        for (node in nodes) {
            val stops = OfflineData.timetable(node.code)
            if (!stops.isNullOrEmpty()) result[node.code] = stops
        }
        return result
    }
}
