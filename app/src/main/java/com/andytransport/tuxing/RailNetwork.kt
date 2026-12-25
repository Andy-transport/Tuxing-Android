package com.andytransport.tuxing

import android.content.Context
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path

/// 车站坐标（WGS-84）。上游 GTFS stops.txt（wensimehrp/chinese-railway-gtfs，OSM 来源，CC BY 4.0）。
/// 3,293 站与离线包站表按电报码逐字核对全部对齐：© OpenStreetMap contributors。
data class LatLon(val lat: Double, val lon: Double)

object StationCoords {
    private val table = HashMap<String, LatLon>()

    val count: Int get() = table.size

    fun load(context: Context) {
        if (table.isNotEmpty()) return
        synchronized(this) {
            if (table.isNotEmpty()) return
            try {
                context.assets.open("station_coords.txt").bufferedReader(Charsets.UTF_8).use { reader ->
                    while (true) {
                        val line = reader.readLine() ?: break
                        val p = line.trim().split(" ")
                        if (p.size != 3) continue
                        val lat = p[1].toDoubleOrNull() ?: continue
                        val lon = p[2].toDoubleOrNull() ?: continue
                        table[p[0]] = LatLon(lat, lon)
                    }
                }
            } catch (_: Throwable) {
            }
        }
    }

    fun coordinate(code: String): LatLon? = table[code]
}

/// 全国线网：离线包全部车次相邻停站段去重（运行时生成，不额外塞数据），站间连线示意、非真实轨道几何。
/// 另预计算 Web 等距投影世界坐标（x = 经度 × cos(中纬度)，y = -纬度），画布只做线性变换，零第三方地图 API Key。
object RailNetwork {

    @Volatile
    var ready: Boolean = false
        private set

    private var coordsByIdx: Array<LatLon?> = emptyArray()

    /// 去重后的站间线段（station idx 对，规范下标）
    private var segA: IntArray = IntArray(0)
    private var segB: IntArray = IntArray(0)

    var minLat = 18.0; private set
    var maxLat = 53.0; private set
    var minLon = 76.0; private set
    var maxLon = 134.0; private set
    private var cosMid = 0.8

    /// 世界坐标宽度（经度跨度 × cos 中纬）与高度（纬度跨度）。
    var worldW = 1.0; private set
    var worldH = 1.0; private set

    private var networkPath: Path? = null
    private var stationX: FloatArray = FloatArray(0)
    private var stationY: FloatArray = FloatArray(0)

    val segmentCount: Int get() = segA.size
    val stationPointCount: Int get() = stationX.size

    fun ensure() {
        if (ready) return
        synchronized(this) {
            if (ready) return
            val stations = OfflineData.allStations()
            coordsByIdx = Array(stations.size) { i -> StationCoords.coordinate(stations[i].code) }
            var mnLat = Double.MAX_VALUE
            var mxLat = -Double.MAX_VALUE
            var mnLon = Double.MAX_VALUE
            var mxLon = -Double.MAX_VALUE
            for (c in coordsByIdx) {
                if (c == null) continue
                if (c.lat < mnLat) mnLat = c.lat
                if (c.lat > mxLat) mxLat = c.lat
                if (c.lon < mnLon) mnLon = c.lon
                if (c.lon > mxLon) mxLon = c.lon
            }
            if (mnLat < mxLat && mnLon < mxLon) {
                minLat = mnLat; maxLat = mxLat; minLon = mnLon; maxLon = mxLon
            }
            cosMid = Math.cos(Math.toRadians((minLat + maxLat) / 2.0))
            worldW = (maxLon - minLon) * cosMid
            worldH = maxLat - minLat

            // 站间线段去重（同名站归一到规范下标）
            val seen = HashSet<Long>()
            val aList = ArrayList<Int>()
            val bList = ArrayList<Int>()
            val trains = OfflineData.allTrains()
            for (train in trains) {
                val idx = train.stops.map { OfflineData.canonicalStationIdx(it.stationIdx) }
                for (k in 0 until idx.size - 1) {
                    val a = idx[k]
                    val b = idx[k + 1]
                    if (a == b) continue
                    val lo = minOf(a, b)
                    val hi = maxOf(a, b)
                    val key = lo.toLong() * 100000L + hi
                    if (seen.add(key)) {
                        aList.add(lo); bList.add(hi)
                    }
                }
            }
            segA = aList.toIntArray()
            segB = bList.toIntArray()

            // 世界坐标（float）与静态 Path
            val path = Path()
            for (k in segA.indices) {
                val ca = coordsByIdx.getOrNull(segA[k]) ?: continue
                val cb = coordsByIdx.getOrNull(segB[k]) ?: continue
                path.moveTo(worldX(ca).toFloat(), worldY(ca).toFloat())
                path.lineTo(worldX(cb).toFloat(), worldY(cb).toFloat())
            }
            networkPath = path

            val sx = ArrayList<Float>(stations.size)
            val sy = ArrayList<Float>(stations.size)
            for (c in coordsByIdx) {
                if (c == null) continue
                sx.add(worldX(c).toFloat()); sy.add(worldY(c).toFloat())
            }
            stationX = sx.toFloatArray()
            stationY = sy.toFloatArray()
            ready = true
        }
    }

    private fun worldX(c: LatLon): Double = (c.lon - minLon) * cosMid
    private fun worldY(c: LatLon): Double = maxLat - c.lat

    fun coordOf(idx: Int): LatLon? = coordsByIdx.getOrNull(idx)

    fun worldOf(lat: Double, lon: Double): Offset =
        Offset(((lon - minLon) * cosMid).toFloat(), (maxLat - lat).toFloat())

    fun worldOfCoord(idx: Int): Offset? {
        val c = coordsByIdx.getOrNull(idx) ?: return null
        return Offset(worldX(c).toFloat(), worldY(c).toFloat())
    }

    fun network(): Path? = networkPath
    fun stationXs(): FloatArray = stationX
    fun stationYs(): FloatArray = stationY

    /// 某趟车次的停站世界坐标序列（无坐标的站跳过）。
    fun trainWorldPoints(train: OfflineTrain): List<Offset> =
        train.stops.mapNotNull { worldOfCoord(it.stationIdx) }
}
