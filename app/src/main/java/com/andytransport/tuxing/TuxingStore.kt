package com.andytransport.tuxing

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.time.LocalDate

enum class Tab(val title: String, val glyph: Glyph) {
    TRAIN("车次", Glyph.TRAIN),
    ROUTING("交路", Glyph.BRANCH),
    PLAN("规划图", Glyph.IMAGE),
    MAP("地图", Glyph.MAP),
    ABOUT("关于", Glyph.INFO)
}

/// 日期选择弹层请求。
data class DatePickerRequest(
    val id: Int,
    val title: String,
    val initial: LocalDate,
    val range: ClosedRange<LocalDate>,
    val onPick: (LocalDate) -> Unit
)

/// 全 App 共享状态（跨 Tab 的查询条件、页面栈、弹层请求、地图高亮）。
class TuxingStore(context: Context) {
    private val appContext = context.applicationContext

    var appearance by mutableStateOf(OfflineCache.appearance())
        private set

    fun updateAppearance(mode: AppearanceMode) {
        appearance = mode
        OfflineCache.setAppearance(mode)
    }

    // MARK: - 底部导航 / 车次页面栈

    var selectedTab by mutableStateOf(Tab.TRAIN)

    val trainStack = mutableStateListOf<TrainRoute>()

    fun push(route: TrainRoute) {
        trainStack.add(route)
    }

    fun pop() {
        if (trainStack.isEmpty()) return
        val route = trainStack.removeAt(trainStack.size - 1)
        if (route is TrainRoute.Timetable) selectedTab = route.returnTo
    }

    /// 结果页类型筛选（悬浮玻璃胶囊条与内容列表共用）。
    var resultFilter by mutableStateOf("全部")

    fun switchTab(tab: Tab) {
        selectedTab = tab
    }

    // 离线时刻表：查询条件随详情返回保留。
    var timetableSearch by mutableStateOf("")
    var timetableDate by mutableStateOf(todayShanghai().coerceToPack())

    fun openOfflineTimetable() {
        val returnTo = selectedTab
        timetableSearch = ""
        timetableDate = date
        push(TrainRoute.Timetable(returnTo))
        selectedTab = Tab.TRAIN
    }

    // MARK: - 车次查询表单

    var from by mutableStateOf(Station("北京南", "VNP"))
    var to by mutableStateOf(Station("上海虹桥", "AOH"))
    var date by mutableStateOf(todayShanghai().coerceToPack())

    var compareBefore by mutableStateOf(todayShanghai().coerceToPack())
    var compareAfter by mutableStateOf(todayShanghai().coerceToPack().plusDays(7).coerceToPack())

    private fun LocalDate.coerceToPack(): LocalDate {
        val r = OfflineData.packDateRange
        return when {
            this < r.start -> r.start
            this > r.endInclusive -> r.endInclusive
            else -> this
        }
    }

    // MARK: - 选择站 / 选择日期弹层

    var pickerTitle by mutableStateOf<String?>(null)
        private set
    var pickerOnPick by mutableStateOf<((Station) -> Unit)?>(null)
        private set

    fun openStationPicker(title: String, onPick: (Station) -> Unit) {
        pickerTitle = title
        pickerOnPick = onPick
    }

    fun closeStationPicker() {
        pickerTitle = null
        pickerOnPick = null
    }

    private var datePickerSeq = 0
    var datePicker by mutableStateOf<DatePickerRequest?>(null)
        private set

    fun openDatePicker(
        title: String,
        initial: LocalDate,
        range: ClosedRange<LocalDate> = OfflineData.packDateRange,
        onPick: (LocalDate) -> Unit
    ) {
        datePickerSeq += 1
        datePicker = DatePickerRequest(datePickerSeq, title, initial, range, onPick)
    }

    fun closeDatePicker() {
        datePicker = null
    }

    // MARK: - 地图

    /// 详情页「在地图查看」发起的待高亮车次。
    var mapPendingTrainCode by mutableStateOf<String?>(null)

    /// 地图页当前高亮车次。
    var mapHighlightCode by mutableStateOf<String?>(null)

    /// 地图相机（跨 Tab 切换保留）：缩放倍率与平移（相对全国适配视图的像素偏移）。
    var mapZoom by mutableFloatStateOf(1f)
    var mapOffX by mutableFloatStateOf(0f)
    var mapOffY by mutableFloatStateOf(0f)
    var mapSearchKeyword by mutableStateOf("")
    var mapSelectedStation by mutableStateOf<Station?>(null)

    fun showTrainOnMap(code: String) {
        mapPendingTrainCode = code
        selectedTab = Tab.MAP
    }

    fun setStationFromMap(station: Station, isFrom: Boolean) {
        if (isFrom) from = station else to = station
        trainStack.clear()
        selectedTab = Tab.TRAIN
    }

    // MARK: - 交路

    var routingInput by mutableStateOf("")
    var routingFavorites by mutableStateOf(OfflineCache.favorites())
        private set

    /// 点击「查询」时递增，触发交路页查询（车次走 RoutingSection，车组走 emu 查询）。
    var routingQuerySeq by mutableIntStateOf(0)
    var routingQueryRaw by mutableStateOf("")
    /// 车次号查询结果（跨 Tab 切换保留）。
    var routingQueriedTrain by mutableStateOf<String?>(null)
    /// 车组号 / 车型查询（跨 Tab 切换保留）。
    var routingQueriedEmu by mutableStateOf<String?>(null)
    /// 从「车次详情」指到交路 Tab 查某趟车。
    var routingFocusTrain by mutableStateOf<String?>(null)

    fun queryRouting(raw: String) {
        routingInput = raw
        routingQueryRaw = raw
        routingQuerySeq += 1
    }

    fun toggleRoutingFavorite(code: String) {
        OfflineCache.toggleFavorite(code)
        routingFavorites = OfflineCache.favorites()
    }

    // MARK: - 规划图

    /// 悬浮「添加图片」胶囊点击时递增，由规划图内容层里的 Photo Picker launcher 响应。
    var planAddTrigger by mutableIntStateOf(0)
    /// 全屏看图浮层（在 Root 最外层渲染，盖过底部导航栏）。
    var planViewerId by mutableStateOf<String?>(null)

    // MARK: - 崩溃安全模式

    val safeMode: Boolean get() = CrashGuard.safeMode

    val contextRef: Context get() = appContext
}
