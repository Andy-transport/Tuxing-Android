package com.andytransport.tuxing

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// MARK: - 交路与运用区（车次详情页 / 交路 Tab 共用）

@Composable
fun RoutingSectionContent(trainCode: String) {
    val p = LocalPalette.current
    var sightings by remember(trainCode) { mutableStateOf<List<Sighting>>(emptyList()) }
    var chain by remember(trainCode) { mutableStateOf<List<RoutingNode>>(emptyList()) }
    var chainDay by remember(trainCode) { mutableStateOf<String?>(null) }
    var timetables by remember(trainCode) { mutableStateOf<Map<String, List<TrainStop>>>(emptyMap()) }
    var loading by remember(trainCode) { mutableStateOf(true) }
    var errorText by remember(trainCode) { mutableStateOf<String?>(null) }
    var cachedAt by remember(trainCode) { mutableStateOf<Long?>(null) }

    LaunchedEffect(trainCode) {
        val key = "train-${trainCode.uppercase()}"
        loading = true
        errorText = null
        cachedAt = null
        val cache = withContext(Dispatchers.IO) { OfflineCache.loadRouting(key) }
        if (cache != null && cache.sightings.isNotEmpty()) {
            sightings = cache.sightings
            chain = cache.chain
            timetables = cache.timetables
            cachedAt = cache.savedAt
        }
        try {
            val fresh = RailService.sightingsByTrain(trainCode)
            sightings = fresh
            chain = emptyList()
            chainDay = null
            timetables = emptyMap()
            cachedAt = null
            val latest = fresh.firstOrNull()
            if (latest != null) {
                val emuSightings = try {
                    RailService.sightingsByEmu(latest.emuNo)
                } catch (_: Exception) {
                    null
                }
                if (emuSightings != null) {
                    val picked = withContext(Dispatchers.Default) { RoutingChain.pickDay(emuSightings, trainCode) }
                    if (picked != null) {
                        chain = picked.second
                        chainDay = picked.first
                        timetables = withContext(Dispatchers.Default) { RoutingChain.fetchTimetables(chain) }
                    }
                }
            }
            withContext(Dispatchers.IO) { OfflineCache.saveRouting(key, sightings, chain, timetables) }
        } catch (e: Exception) {
            if (cache == null) {
                errorText = "交路查询失败：${e.message ?: "网络不可用"}（还没有离线缓存，在线查过一次后断网也能看）"
            }
        }
        loading = false
    }

    SolidCard {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BasicText("交路与运用", style = textStyle(p.textPrimary, 16f, FontWeight.Bold), modifier = Modifier.weight(1f))
                if (loading) RingSpinner(p.blue, 16.dp)
            }
            if (cachedAt != null) {
                BasicText(
                    "离线缓存 · ${updatedText(cachedAt!!)} · 交路仅供参考",
                    style = textStyle(p.orange, 12f, FontWeight.Bold)
                )
            }
            when {
                loading && sightings.isEmpty() -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    RingSpinner(p.blue, 16.dp)
                    BasicText("正在查询交路…", style = textStyle(p.textSecondary, 13f))
                }
                errorText != null && sightings.isEmpty() -> BasicText(errorText ?: "", style = textStyle(p.textSecondary, 13f, lineHeight = 18f))
                else -> {
                    val latest = sightings.firstOrNull()
                    if (latest != null) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            EmuIconView(model = latest.modelName, width = 56.dp)
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                BasicText("车型：${latest.modelName}", style = textStyle(p.textPrimary, 15f, FontWeight.Bold))
                                BasicText(
                                    "最近担当车组：${latest.emuDisplay}（${latest.dateText}）",
                                    style = textStyle(p.textSecondary, 13f)
                                )
                            }
                        }
                    } else {
                        BasicText("暂未收录该车次的运用记录", style = textStyle(p.textSecondary, 13f))
                    }

                    if (chain.isEmpty()) {
                        if (sightings.isNotEmpty()) {
                            BasicText(
                                "运用记录里没找到包含 $trainCode 的完整一天担当顺序，不硬凑链图。",
                                style = textStyle(p.textSecondary, 12f, lineHeight = 17f)
                            )
                        }
                    } else {
                        Hairline()
                        Row(verticalAlignment = Alignment.Bottom) {
                            BasicText("交路图", style = textStyle(p.textPrimary, 14f, FontWeight.Bold))
                            Spacer(Modifier.weight(1f))
                            BasicText("共 ${chain.size} 趟", style = textStyle(p.textSecondary, 12f))
                        }
                        BasicText(
                            "数据：运用记录（联网）+ 离线时刻表；图为本机原生绘制，横轴时间、纵轴车站。",
                            style = textStyle(p.textMuted, 11f, lineHeight = 16f)
                        )
                        InnerCard(modifier = Modifier.fillMaxWidth(), corner = 12.dp, padding = PaddingValues(10.dp)) {
                            TimeSpaceDiagram(nodes = chain, timetables = timetables, highlight = trainCode)
                        }
                        Hairline()
                        BasicText(
                            "同一交路全部车次${chainDay?.let { "（$it）" } ?: ""}",
                            style = textStyle(p.textPrimary, 14f, FontWeight.Bold)
                        )
                        InnerCard(modifier = Modifier.fillMaxWidth(), corner = 12.dp, padding = PaddingValues(12.dp)) {
                            RoutingDiagramView(nodes = chain, highlight = trainCode)
                        }
                        BasicText(
                            "顺序来自运用记录，原生绘制；完整交路以上方交路图为准。",
                            style = textStyle(p.textMuted, 11f, lineHeight = 16f)
                        )
                    }

                    if (sightings.size > 1) {
                        Hairline()
                        BasicText("近期担当记录", style = textStyle(p.textPrimary, 14f, FontWeight.Bold))
                        for (s in sightings.take(10)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                BasicText(s.dateText, style = textStyle(p.textSecondary, 12f))
                                Spacer(Modifier.weight(1f))
                                BasicText(s.emuDisplay, style = textStyle(p.textPrimary, 13f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmuSectionContent(emuRaw: String) {
    val p = LocalPalette.current
    var sightings by remember(emuRaw) { mutableStateOf<List<Sighting>>(emptyList()) }
    var chain by remember(emuRaw) { mutableStateOf<List<RoutingNode>>(emptyList()) }
    var chainDay by remember(emuRaw) { mutableStateOf<String?>(null) }
    var timetables by remember(emuRaw) { mutableStateOf<Map<String, List<TrainStop>>>(emptyMap()) }
    var loading by remember(emuRaw) { mutableStateOf(true) }
    var errorText by remember(emuRaw) { mutableStateOf<String?>(null) }
    var cachedAt by remember(emuRaw) { mutableStateOf<Long?>(null) }

    LaunchedEffect(emuRaw) {
        val key = "emu-" + emuRaw.replace("-", "").replace(" ", "")
        loading = true
        errorText = null
        cachedAt = null
        val cache = withContext(Dispatchers.IO) { OfflineCache.loadRouting(key) }
        if (cache != null && cache.sightings.isNotEmpty()) {
            sightings = cache.sightings
            chain = cache.chain
            timetables = cache.timetables
            cachedAt = cache.savedAt
        }
        try {
            val result = RailService.sightingsByEmu(emuRaw)
            sightings = result
            chain = emptyList()
            chainDay = null
            timetables = emptyMap()
            if (result.isEmpty()) {
                errorText = "暂未收录该车组，检查车组号是否完整（如 CRH2A2001）"
            } else {
                cachedAt = null
                val picked = withContext(Dispatchers.Default) { RoutingChain.pickDay(result, null) }
                if (picked != null) {
                    chain = picked.second
                    chainDay = picked.first
                    timetables = withContext(Dispatchers.Default) { RoutingChain.fetchTimetables(chain) }
                }
                withContext(Dispatchers.IO) { OfflineCache.saveRouting(key, sightings, chain, timetables) }
            }
        } catch (e: Exception) {
            if (cache == null) {
                errorText = "查询失败：${e.message ?: "网络不可用"}（还没有离线缓存，在线查过一次后断网也能看）"
            }
        }
        loading = false
    }

    when {
        loading && sightings.isEmpty() -> SolidCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RingSpinner(p.blue, 16.dp)
                BasicText("正在查询车组运用…", style = textStyle(p.textSecondary, 13f))
            }
        }
        errorText != null && sightings.isEmpty() -> SolidCard {
            BasicText(errorText ?: "", style = textStyle(p.textSecondary, 13f, lineHeight = 18f))
        }
        sightings.isNotEmpty() -> SolidCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (cachedAt != null) {
                    BasicText(
                        "离线缓存 · ${updatedText(cachedAt!!)} · 运用仅供参考",
                        style = textStyle(p.orange, 12f, FontWeight.Bold)
                    )
                }
                val first = sightings.first()
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    EmuIconView(model = first.modelName, width = 72.dp)
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        BasicText(first.emuDisplay, style = textStyle(p.textPrimary, 20f, FontWeight.Bold))
                        BasicText("车型：${first.modelName}", style = textStyle(p.textSecondary, 13f))
                    }
                }
                val seriesEmus = sightings.map { it.emuDisplay }.toSet().sorted()
                if (seriesEmus.size > 1) {
                    BasicText(
                        "该系列共 ${seriesEmus.size} 组有记录：${seriesEmus.take(12).joinToString("、")}${if (seriesEmus.size > 12) " 等" else ""}",
                        style = textStyle(p.textSecondary, 12f, lineHeight = 17f)
                    )
                }
                if (chain.isNotEmpty()) {
                    Hairline()
                    Row(verticalAlignment = Alignment.Bottom) {
                        BasicText("交路图", style = textStyle(p.textPrimary, 14f, FontWeight.Bold))
                        Spacer(Modifier.weight(1f))
                        BasicText("共 ${chain.size} 趟", style = textStyle(p.textSecondary, 12f))
                    }
                    BasicText(
                        "数据：运用记录（联网）+ 离线时刻表；图为本机原生绘制，横轴时间、纵轴车站。",
                        style = textStyle(p.textMuted, 11f, lineHeight = 16f)
                    )
                    InnerCard(modifier = Modifier.fillMaxWidth(), corner = 12.dp, padding = PaddingValues(10.dp)) {
                        TimeSpaceDiagram(nodes = chain, timetables = timetables, highlight = "")
                    }
                    BasicText(
                        "同一交路全部车次${chainDay?.let { "（$it）" } ?: ""}",
                        style = textStyle(p.textPrimary, 14f, FontWeight.Bold)
                    )
                    InnerCard(modifier = Modifier.fillMaxWidth(), corner = 12.dp, padding = PaddingValues(12.dp)) {
                        RoutingDiagramView(nodes = chain, highlight = "")
                    }
                    BasicText("顺序来自运用记录，原生绘制；完整交路以上方交路图为准。", style = textStyle(p.textMuted, 11f, lineHeight = 16f))
                }
                Hairline()
                BasicText("近期担当车次", style = textStyle(p.textPrimary, 14f, FontWeight.Bold))
                for (s in sightings.take(15)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BasicText(s.dateText, style = textStyle(p.textSecondary, 12f))
                        Spacer(Modifier.weight(1f))
                        BasicText(s.trainNo, style = textStyle(p.textPrimary, 13f))
                    }
                }
            }
        }
    }
}

// MARK: - 顺序链图（原生绘制）

@Composable
fun RoutingDiagramView(nodes: List<RoutingNode>, highlight: String) {
    val p = LocalPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
        nodes.forEachIndexed { index, node ->
            val isCurrent = highlight.isNotEmpty() && RoutingChain.contains(node.code, highlight)
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(22.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Box(
                            modifier = Modifier
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(if (isCurrent) p.blue else p.card)
                                .then(Modifier)
                        )
                        Box(
                            modifier = Modifier
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(Color.Transparent)
                        )
                        Canvas(Modifier.size(18.dp)) {
                            drawCircle(color = p.blue, radius = size.minDimension / 2f - 1.2.dp.toPx(), style = Stroke(2.5.dp.toPx()))
                        }
                    }
                    if (index < nodes.size - 1) {
                        Box(Modifier.width(2.5.dp).height(30.dp).background(p.blue.copy(alpha = 0.45f)))
                        Canvas(Modifier.size(width = 10.dp, height = 10.dp)) {
                            val path = Path().apply {
                                moveTo(size.width * 0.5f, size.height * 0.86f)
                                lineTo(size.width * 0.12f, size.height * 0.16f)
                                lineTo(size.width * 0.88f, size.height * 0.16f)
                                close()
                            }
                            drawPath(path, p.blue.copy(alpha = 0.6f))
                        }
                    }
                }
                Column(
                    modifier = Modifier.padding(bottom = if (index < nodes.size - 1) 14.dp else 0.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BasicText(
                            node.code,
                            style = textStyle(if (isCurrent) p.blue else p.textPrimary, 16f, FontWeight.Bold)
                        )
                        TypeChip(TrainType.nameFor(node.code))
                        if (isCurrent) BasicText("当前车次", style = textStyle(p.blue, 11f))
                    }
                    if (node.subtitle.isNotEmpty()) {
                        BasicText(node.subtitle, style = textStyle(p.textSecondary, 12f))
                    }
                }
                Spacer(Modifier.weight(1f))
            }
        }
    }
}

// MARK: - 原生时空交路图（横轴时间、纵轴车站、斜线车次）

private data class DiagramPoint(val minutes: Int, val station: String, val label: String)
private data class DiagramLine(val code: String, val points: List<DiagramPoint>, val isCurrent: Boolean)

private fun parseMinutes(text: String): Int? {
    val parts = text.split(":")
    if (parts.size != 2) return null
    val h = parts[0].toIntOrNull() ?: return null
    val m = parts[1].toIntOrNull() ?: return null
    return h * 60 + m
}

private fun buildDiagramLines(nodes: List<RoutingNode>, timetables: Map<String, List<TrainStop>>, highlight: String): List<DiagramLine> {
    val out = ArrayList<DiagramLine>()
    for (node in nodes) {
        val stops = timetables[node.code] ?: continue
        if (stops.size < 2) continue
        val points = ArrayList<DiagramPoint>()
        var dayOffset = 0
        var last = -1
        for (stop in stops) {
            val timeText = if (stop.depart != "--") stop.depart else stop.arrive
            val m = parseMinutes(timeText) ?: continue
            var value = m + dayOffset
            if (value < last - 360) {
                dayOffset += 1440
                value = m + dayOffset
            }
            last = value
            points.add(DiagramPoint(value, stop.stationName, timeText))
        }
        if (points.size < 2) continue
        out.add(
            DiagramLine(
                code = node.code,
                points = points,
                isCurrent = highlight.isNotEmpty() && RoutingChain.contains(node.code, highlight)
            )
        )
    }
    return out
}

@Composable
fun TimeSpaceDiagram(
    nodes: List<RoutingNode>,
    timetables: Map<String, List<TrainStop>>,
    highlight: String,
    modifier: Modifier = Modifier
) {
    val p = LocalPalette.current
    val density = LocalDensity.current
    val lines = remember(nodes, timetables, highlight) { buildDiagramLines(nodes, timetables, highlight) }
    val stations = remember(lines) {
        val result = ArrayList<String>()
        for (line in lines) for (pt in line.points) if (!result.contains(pt.station)) result.add(pt.station)
        result
    }
    if (lines.isEmpty() || stations.isEmpty()) {
        BasicText(
            "时刻数据没拿到，暂显示下方顺序链图。",
            style = textStyle(p.textSecondary, 12f),
            modifier = modifier
        )
        return
    }

    val allMinutes = lines.flatMap { line -> line.points.map { it.minutes } }
    val minMinute = max(0, (allMinutes.minOrNull() ?: 0) - 30)
    val maxMinute = (allMinutes.maxOrNull() ?: 1440) + 30
    val rowHeight: Dp = 30.dp
    val topPad: Dp = 26.dp
    val chartHeight: Dp = topPad + rowHeight * stations.size + 8.dp

    BoxWithConstraintsCompat(modifier) { maxWidthPx ->
        val span = (maxMinute - minMinute).coerceAtLeast(1)
        val labelColPx = with(density) { 68.dp.toPx() }
        val availablePx = max(0f, maxWidthPx - labelColPx)
        val pxPerMinute = min(with(density) { 4.dp.toPx() }, max(with(density) { 1.6.dp.toPx() }, availablePx / span))
        val chartWidthPx = max(with(density) { 560.dp.toPx() }, span * pxPerMinute)
        val chartWidth = with(density) { chartWidthPx.toDp() }

        Row(Modifier.height(chartHeight)) {
            // 纵轴车站名（固定列）
            Column(Modifier.width(68.dp)) {
                Spacer(Modifier.height(topPad))
                for (station in stations) {
                    Box(Modifier.height(rowHeight), contentAlignment = Alignment.CenterEnd) {
                        BasicText(
                            station,
                            style = textStyle(p.textPrimary, 10f, textAlign = TextAlign.End),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            Box(Modifier.horizontalScroll(rememberScrollState())) {
                Canvas(Modifier.width(chartWidth).height(chartHeight)) {
                    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        textSize = 10.sp.toPx()
                        color = p.textSecondary.toArgb()
                    }
                    val boldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        textSize = 10.sp.toPx()
                        isFakeBoldText = true
                    }
                    val rowPx = rowHeight.toPx()
                    val topPadPx = topPad.toPx()
                    val chartH = size.height
                    val chartW = size.width
                    fun xOf(minutes: Int): Float = (minutes - minMinute) * pxPerMinute
                    fun yOf(station: String): Float = topPadPx + stations.indexOf(station) * rowPx + rowPx / 2f

                    // 横轴小时格线
                    var hour = (minMinute / 60) * 60
                    while (hour <= maxMinute) {
                        val x = xOf(hour)
                        drawLine(p.gray.copy(alpha = 0.20f), Offset(x, topPadPx), Offset(x, chartH - 4.dp.toPx()), 1.dp.toPx())
                        drawLabel("${(hour / 60) % 24}:00", x + 4.dp.toPx(), 11.dp.toPx(), textPaint)
                        hour += 60
                    }
                    // 纵轴站线
                    for (station in stations) {
                        val y = yOf(station)
                        drawLine(p.gray.copy(alpha = 0.20f), Offset(0f, y), Offset(chartW, y), 1.dp.toPx())
                    }
                    // 车次斜线
                    for (line in lines) {
                        val path = Path()
                        line.points.forEachIndexed { i, pt ->
                            val px = xOf(pt.minutes)
                            val py = yOf(pt.station)
                            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                        }
                        drawPath(
                            path,
                            color = if (line.isCurrent) p.blue else p.gray,
                            style = Stroke(
                                width = (if (line.isCurrent) 3.dp else 1.6.dp).toPx(),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round
                            )
                        )
                        val first = line.points.first()
                        val last = line.points.last()
                        boldPaint.color = (if (line.isCurrent) p.blue else p.textPrimary).toArgb()
                        drawLabel("${line.code} ${first.label}", xOf(first.minutes) + 34.dp.toPx(), yOf(first.station) - 10.dp.toPx(), boldPaint)
                        textPaint.color = (if (line.isCurrent) p.blue else p.textSecondary).toArgb()
                        drawLabel(last.label, xOf(last.minutes) + 16.dp.toPx(), yOf(last.station) - 10.dp.toPx(), textPaint)
                    }
                }
            }
        }
    }

    val missing = nodes.filter { timetables[it.code].isNullOrEmpty() }.map { it.code }
    if (missing.isNotEmpty()) {
        BasicText(
            "没拿到时刻、未画进时空图：${missing.joinToString("、")}（链图里仍收录）",
            style = textStyle(p.textMuted, 11f, lineHeight = 16f),
            modifier = Modifier.padding(top = 6.dp)
        )
    }
}

/// 量出可用最大宽度（px）并交给内容 lambda。
@Composable
private fun BoxWithConstraintsCompat(modifier: Modifier = Modifier, content: @Composable (Float) -> Unit) {
    androidx.compose.foundation.layout.BoxWithConstraints(modifier) {
        content(constraints.maxWidth.toFloat())
    }
}

// MARK: - 交路 Tab（根页面）

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RoutingContent(store: TuxingStore) {
    val p = LocalPalette.current
    val focusRequester = remember { androidx.compose.ui.focus.FocusRequester() }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current

    fun submit() {
        val raw = store.routingInput.trim().uppercase()
        if (raw.isEmpty()) return
        keyboard?.hide()
        val isTrain = Regex("^[A-Z][0-9]{1,4}$").matches(raw) || Regex("^[0-9]{3,5}$").matches(raw)
        if (isTrain) {
            store.routingQueriedEmu = null
            store.routingQueriedTrain = raw
            store.routingQuerySeq += 1
        } else {
            store.routingQueriedTrain = null
            store.routingQueriedEmu = raw
            store.routingQuerySeq += 1
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 64.dp, bottom = 104.dp)
            .navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SolidCard {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                BasicText(
                    "输入车次号查交路，或车组号查运用",
                    style = textStyle(p.textSecondary, 14f)
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    InnerCard(modifier = Modifier.weight(1f), corner = 12.dp, padding = PaddingValues(horizontal = 12.dp, vertical = 11.dp)) {
                        BasicTextField(
                            value = store.routingInput,
                            onValueChange = { store.routingInput = it.uppercase() },
                            modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                            textStyle = textStyle(p.textPrimary, 15f),
                            cursorBrush = SolidColor(p.blue),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Characters,
                                imeAction = ImeAction.Search
                            ),
                            keyboardActions = KeyboardActions(onSearch = { submit() }),
                            decorationBox = { inner ->
                                Box(contentAlignment = Alignment.CenterStart) {
                                    if (store.routingInput.isEmpty()) {
                                        BasicText("如 G1 或 CRH2A2001", style = textStyle(p.textMuted, 15f), maxLines = 1)
                                    }
                                    inner()
                                }
                            }
                        )
                    }
                    val code = store.routingInput.trim().uppercase()
                    val fav = code.isNotEmpty() && store.routingFavorites.contains(code)
                    GlassSurface(
                        modifier = Modifier.size(40.dp),
                        shape = CircleShape,
                        tone = if (fav) GlassTone.SELECTED else GlassTone.NEUTRAL,
                        onClick = { if (code.isNotEmpty()) store.toggleRoutingFavorite(code) }
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            GlyphIcon(if (fav) Glyph.STAR_FILL else Glyph.STAR, if (fav) p.blue else p.textSecondary, 17.dp)
                        }
                    }
                }
                PrimaryButton(
                    "查询",
                    onClick = { submit() },
                    modifier = Modifier.fillMaxWidth()
                )
                BasicText(
                    "车组号可精确查（如 CRH2A2001），也可只输车型模糊查系列（如 CRH2A）。",
                    style = textStyle(p.textMuted, 11f, lineHeight = 16f)
                )
                if (store.routingFavorites.isNotEmpty()) {
                    HorizScrollRow {
                        for (fav in store.routingFavorites) {
                            val shape = RoundedCornerShape(50)
                            Box(
                                modifier = Modifier
                                    .clip(shape)
                                    .background(p.blue.copy(alpha = 0.12f))
                                    .combinedClickable(
                                        onClick = {
                                            store.routingInput = fav
                                            submit()
                                        },
                                        onLongClick = { store.toggleRoutingFavorite(fav) }
                                    )
                                    .padding(horizontal = 11.dp, vertical = 7.dp)
                            ) {
                                BasicText("★ $fav", style = textStyle(p.blue, 12f, FontWeight.SemiBold), maxLines = 1)
                            }
                        }
                    }
                    BasicText("点收藏项直接查询，长按取消收藏。", style = textStyle(p.textMuted, 11f))
                }
            }
        }

        val train = store.routingQueriedTrain
        if (train != null) {
            RoutingSectionContent(train)
        }
        val emu = store.routingQueriedEmu
        if (emu != null) {
            EmuSectionContent(emu)
        }
    }
}
