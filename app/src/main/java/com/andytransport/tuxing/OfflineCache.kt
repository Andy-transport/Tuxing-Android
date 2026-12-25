package com.andytransport.tuxing

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/// 交路本地缓存与收藏（车次 / 调图对比 / 站表为离线预置数据包，不联网）。
/// 交路联网查到后落本地，断网时显示上次缓存并标注更新时间。
data class RoutingCache(
    val key: String,
    val savedAt: Long,
    val sightings: List<Sighting>,
    val chain: List<RoutingNode>,
    val timetables: Map<String, List<TrainStop>>
)

object OfflineCache {

    private const val PREFS = "tuxing_prefs"
    private const val KEY_FAVORITES = "routing_favorites"
    private const val KEY_APPEARANCE = "appearance"

    private var appContext: Context? = null

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    private fun prefs(): SharedPreferences? =
        appContext?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun routingDir(): File {
        val base = appContext?.filesDir ?: File(System.getProperty("java.io.tmpdir") ?: "/tmp")
        val d = File(base, "TietongCache")
        if (!d.exists()) d.mkdirs()
        return d
    }

    private fun routingFile(key: String): File = File(routingDir(), "routing-$key.json")

    // MARK: - 外观

    fun appearance(): AppearanceMode =
        AppearanceMode.from(prefs()?.getString(KEY_APPEARANCE, null))

    fun setAppearance(mode: AppearanceMode) {
        prefs()?.edit()?.putString(KEY_APPEARANCE, mode.raw)?.apply()
    }

    // MARK: - 交路缓存

    fun saveRouting(
        key: String,
        sightings: List<Sighting>,
        chain: List<RoutingNode>,
        timetables: Map<String, List<TrainStop>>
    ) {
        try {
            val root = JSONObject()
            root.put("key", key)
            root.put("savedAt", System.currentTimeMillis())
            root.put("sightings", JSONArray().apply {
                for (s in sightings) {
                    put(JSONArray().put(s.date).put(s.emuNo).put(s.trainNo))
                }
            })
            root.put("chain", JSONArray().apply {
                for (n in chain) put(JSONArray().put(n.code).put(n.subtitle))
            })
            val tt = JSONObject()
            for ((code, stops) in timetables) {
                tt.put(code, JSONArray().apply {
                    for (st in stops) {
                        put(JSONArray().put(st.stationName).put(st.arrive).put(st.depart).put(st.stationNo))
                    }
                })
            }
            root.put("timetables", tt)
            routingFile(key).writeText(root.toString(), Charsets.UTF_8)
        } catch (_: Throwable) {
        }
    }

    fun loadRouting(key: String): RoutingCache? {
        return try {
            val f = routingFile(key)
            if (!f.exists()) return null
            val root = JSONObject(f.readText(Charsets.UTF_8))
            val sightings = ArrayList<Sighting>()
            val sa = root.optJSONArray("sightings")
            if (sa != null) for (i in 0 until sa.length()) {
                val a = sa.optJSONArray(i) ?: continue
                sightings.add(Sighting(a.optString(0), a.optString(1), a.optString(2)))
            }
            val chain = ArrayList<RoutingNode>()
            val ca = root.optJSONArray("chain")
            if (ca != null) for (i in 0 until ca.length()) {
                val a = ca.optJSONArray(i) ?: continue
                chain.add(RoutingNode(a.optString(0), a.optString(1)))
            }
            val timetables = HashMap<String, List<TrainStop>>()
            val tt = root.optJSONObject("timetables")
            if (tt != null) {
                val keys = tt.keys()
                while (keys.hasNext()) {
                    val code = keys.next()
                    val arr = tt.optJSONArray(code) ?: continue
                    val stops = ArrayList<TrainStop>()
                    for (i in 0 until arr.length()) {
                        val a = arr.optJSONArray(i) ?: continue
                        stops.add(TrainStop(a.optString(0), a.optString(1), a.optString(2), a.optInt(3, i + 1)))
                    }
                    timetables[code] = stops
                }
            }
            RoutingCache(
                key = root.optString("key", key),
                savedAt = root.optLong("savedAt", 0L),
                sightings = sightings,
                chain = chain,
                timetables = timetables
            )
        } catch (_: Throwable) {
            null
        }
    }

    // MARK: - 交路收藏（车次号 / 车组号，存本机）

    fun favorites(): List<String> {
        val raw = prefs()?.getString(KEY_FAVORITES, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotEmpty() }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun isFavorite(code: String): Boolean = favorites().contains(code.uppercase())

    /// 返回切换后是否已收藏。
    fun toggleFavorite(code: String): Boolean {
        val c = code.uppercase()
        val list = favorites().toMutableList()
        val removed = list.remove(c)
        val result = if (removed) {
            false
        } else {
            list.add(0, c)
            true
        }
        while (list.size > 30) list.removeAt(list.size - 1)
        prefs()?.edit()?.putString(KEY_FAVORITES, JSONArray(list).toString())?.apply()
        return result
    }
}
