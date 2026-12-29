package com.andytransport.tuxing

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/// 车站（来自离线数据包站表：电报码 + 站名）。
data class Station(val name: String, val code: String) {
    val id: String get() = code + name
}

/// 列车类型（2026-11-25 普速重排后口径：原 T 改 N、原 K 及无字头改 V；无 K/T/纯数字）。
object TrainType {
    fun nameFor(codeOrPrefix: String): String = when (codeOrPrefix.firstOrNull()) {
        'G' -> "高速动车组"
        'D' -> "动车组"
        'C' -> "城际动车组"
        'S' -> "市域列车"
        'Z' -> "直达特快"
        'N' -> "特快"
        'V' -> "快速"
        'Y' -> "旅游列车"
        else -> "旅客列车"
    }

    val filterPrefixes = listOf("G", "D", "C", "S", "Z", "N", "V", "Y")
}

/// 车组运用记录（api.rail.re 联网查询结果）。
data class Sighting(
    val date: String,
    val emuNo: String,
    val trainNo: String
) {
    val id: String get() = date + emuNo + trainNo

    val emuDisplay: String get() {
        val s = emuNo.replace("-", "")
        if (s.length <= 4) return emuNo
        val idx = s.length - 4
        val tail = s.substring(idx)
        return if (tail.all { it.isDigit() }) s.substring(0, idx) + "-" + tail else emuNo
    }

    val modelName: String get() {
        var s = emuNo.replace("-", "")
        while (s.isNotEmpty() && s.last().isDigit()) s = s.dropLast(1)
        return s
    }

    val dateText: String get() = date.take(16)
}

/// 离线数据包经停站时刻（原生交路时空图用，本地取，不联网）。
data class TrainStop(
    val stationName: String,
    val arrive: String,   // HH:mm 或 "--"
    val depart: String,   // HH:mm 或 "--"
    val stationNo: Int
)

/// 交路链节点。
data class RoutingNode(val code: String, val subtitle: String) {
    val id: String get() = code + subtitle
}

/// 离线数据包经停记录（分钟为开行日 00:00 起算，可 >= 1440 表示次日）。
data class OfflineStop(val stationIdx: Int, val arriveMin: Int, val departMin: Int)

/// 离线数据包车次。
class OfflineTrain(
    val code: String,
    val fromName: String,
    val toName: String,
    val service: String,
    val stops: List<OfflineStop>
) {
    val prefix: String get() = code.take(1)
    val typeName: String get() = TrainType.nameFor(code)
    val onlyFirstLast: Boolean get() = stops.size <= 2
}

/// 站到站查询结果（某趟车在本站上、下车的时刻）。
data class TrainResult(
    val train: OfflineTrain,
    val fromStop: OfflineStop,
    val toStop: OfflineStop
) {
    val departMin: Int get() = fromStop.departMin
    val arriveMin: Int get() = toStop.arriveMin
    val durationMin: Int get() = maxOf(0, arriveMin - departMin)
}

/// 车次查询 Tab 的页面栈路由。
sealed interface TrainRoute {
    data class Timetable(val returnTo: Tab) : TrainRoute
    data class Results(val from: Station, val to: Station, val date: LocalDate) : TrainRoute
    data class Detail(
        val result: TrainResult,
        val from: Station,
        val to: Station,
        val date: LocalDate,
        val offlineOnly: Boolean = false
    ) : TrainRoute
    data class Compare(val from: Station, val to: Station) : TrainRoute
    data class CompareResults(
        val from: Station,
        val to: Station,
        val before: LocalDate,
        val after: LocalDate,
        val trainCode: String?
    ) : TrainRoute
}

// MARK: - 时间格式工具

fun fmtMin(m: Int): String {
    val v = ((m % 1440) + 1440) % 1440
    return String.format(Locale.US, "%02d:%02d", v / 60, v % 60)
}

fun dayLabel(m: Int): String = when (m / 1440) {
    0 -> ""
    1 -> "次日"
    2 -> "第三日"
    else -> "第${m / 1440 + 1}日"
}

fun fmtDuration(min: Int): String =
    if (min >= 60) "${min / 60}时${String.format(Locale.US, "%02d", min % 60)}分" else "${min}分"

private val zoneShanghai: ZoneId = ZoneId.of("Asia/Shanghai")
private val dateFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.US)
private val monthDayFmt = DateTimeFormatter.ofPattern("MM-dd HH:mm", Locale.US)
private val timeFmt = DateTimeFormatter.ofPattern("HH:mm", Locale.US)
private val weekdayNames = arrayOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

fun LocalDate.dayText(): String = dateFmt.format(this)

fun LocalDate.weekdayText(): String = weekdayNames[dayOfWeek.value - 1]

fun LocalDate.longText(): String = "${dayText()} ${weekdayText()}"

fun todayShanghai(): LocalDate = LocalDate.now(zoneShanghai)

fun updatedText(savedAtMillis: Long): String {
    val dt = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(savedAtMillis), zoneShanghai)
    val today = LocalDate.now(zoneShanghai)
    return if (dt.toLocalDate() == today) {
        "更新于 ${timeFmt.format(dt)}"
    } else {
        "更新于 ${monthDayFmt.format(dt)}"
    }
}

fun clockText(millis: Long): String {
    val dt = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(millis), zoneShanghai)
    return timeFmt.format(dt)
}
