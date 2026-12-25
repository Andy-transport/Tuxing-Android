package com.andytransport.tuxing

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.hypot
import kotlin.math.min

/// 原生 Compose Canvas 矢量站网图：
/// - 3,293 站打点 + 9,884 段全国站间连线（单条静态 Path + 单次 drawPoints）；
/// - 双指缩放 / 单指拖动 / 点按选站；右侧悬浮玻璃 + − 复原钮在内容层之外；
/// - 单趟车次橙色高亮；零第三方地图 API Key；底图无外部瓦片（示意线网，非真实轨道几何）。
/// 车站坐标 © OpenStreetMap contributors（WGS-84，来自 wensimehrp/chinese-railway-gtfs 的 stops.txt）。
@Composable
fun StationMapContent(store: TuxingStore) {
    val p = LocalPalette.current
    val density = LocalDensity.current
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var showResults by remember { mutableStateOf(true) }

    // 全国缩放 1x 时的基础缩放（px / 世界坐标单位）。每次读取都从最新 canvasSize 现算，
    // 避免 pointerInput(Unit) 闭包捕获首次组合时的旧值（当时 canvasSize 还是 0）。
    fun baseScaleNow(): Float = if (canvasSize.width > 0 && canvasSize.height > 0) {
        min(canvasSize.width / RailNetwork.worldW.toFloat(), canvasSize.height / RailNetwork.worldH.toFloat()) * 0.94f
    } else 1f
    val baseScale = baseScaleNow()

    val searchResults = remember(store.mapSearchKeyword, OfflineData.loaded) {
        if (store.mapSearchKeyword.trim().isEmpty()) emptyList() else OfflineData.searchStations(store.mapSearchKeyword)
    }
    LaunchedEffect(store.mapSearchKeyword) { showResults = true }

    // 详情页「在地图查看」：消费待高亮车次并自动取景。
    LaunchedEffect(store.mapPendingTrainCode, canvasSize) {
        val code = store.mapPendingTrainCode ?: return@LaunchedEffect
        if (canvasSize.width <= 0) return@LaunchedEffect
        val train = OfflineData.train(code) ?: run { store.mapPendingTrainCode = null; return@LaunchedEffect }
        store.mapHighlightCode = train.code
        store.mapSelectedStation = null
        val pts = RailNetwork.trainWorldPoints(train)
        if (pts.isNotEmpty()) {
            var mnX = Float.MAX_VALUE; var mxX = -Float.MAX_VALUE
            var mnY = Float.MAX_VALUE; var mxY = -Float.MAX_VALUE
            for (pt in pts) {
                if (pt.x < mnX) mnX = pt.x
                if (pt.x > mxX) mxX = pt.x
                if (pt.y < mnY) mnY = pt.y
                if (pt.y > mxY) mxY = pt.y
            }
            val bw = (mxX - mnX).coerceAtLeast(0.02f)
            val bh = (mxY - mnY).coerceAtLeast(0.02f)
            val k = min(canvasSize.width * 0.82f / bw, canvasSize.height * 0.62f / bh)
            val zoom = (k / baseScale).coerceIn(1f, 40f)
            val cxWorld = (mnX + mxX) / 2f
            val cyWorld = (mnY + mxY) / 2f
            val kk = baseScale * zoom
            store.mapZoom = zoom
            store.mapOffX = -(cxWorld - RailNetwork.worldW.toFloat() / 2f) * kk
            store.mapOffY = -(cyWorld - RailNetwork.worldH.toFloat() / 2f) * kk
        } else {
            store.mapZoom = 1f; store.mapOffX = 0f; store.mapOffY = 0f
        }
        store.mapPendingTrainCode = null
    }

    // 点选最近车站
    fun selectAt(screenPos: Offset) {
        if (canvasSize.width <= 0) return
        val k = baseScaleNow() * store.mapZoom
        val c = Offset(canvasSize.width / 2f, canvasSize.height / 2f)
        val wx = (screenPos.x - c.x - store.mapOffX) / k + RailNetwork.worldW.toFloat() / 2f
        val wy = (screenPos.y - c.y - store.mapOffY) / k + RailNetwork.worldH.toFloat() / 2f
        val xs = RailNetwork.stationXs()
        val ys = RailNetwork.stationYs()
        val stations = OfflineData.allStations()
        // stationXs/Ys 跳过无坐标站，需要下标映射。
        val tolPx = with(density) { 26.dp.toPx() }
        var bestIdx = -1
        var bestDist = Float.MAX_VALUE
        var coordIdx = 0
        for (i in stations.indices) {
            if (RailNetwork.coordOf(i) == null) continue
            val dx = (xs[coordIdx] - wx) * k
            val dy = (ys[coordIdx] - wy) * k
            val d = hypot(dx.toDouble(), dy.toDouble()).toFloat()
            if (d < bestDist) { bestDist = d; bestIdx = i }
            coordIdx++
        }
        if (bestIdx >= 0 && bestDist <= tolPx) {
            store.mapSelectedStation = stations[bestIdx]
            store.mapHighlightCode = null
        }
    }

    Box(Modifier.fillMaxSize().onSizeChanged { canvasSize = it }) {
        val worldW = RailNetwork.worldW.toFloat()
        val worldH = RailNetwork.worldH.toFloat()
        val stationPoints = remember(RailNetwork.ready) {
            val xs = RailNetwork.stationXs()
            val ys = RailNetwork.stationYs()
            List(xs.size) { Offset(xs[it], ys[it]) }
        }

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTransformGestures { centroid, pan, zoom, _ ->
                        val c = Offset(canvasSize.width / 2f, canvasSize.height / 2f)
                        val bs = baseScaleNow()
                        val oldZoom = store.mapZoom
                        val newZoom = (oldZoom * zoom).coerceIn(1f, 48f)
                        val ratio = newZoom / oldZoom
                        val focal = centroid - c
                        val newOff = Offset(
                            focal.x - (focal.x - store.mapOffX) * ratio + pan.x,
                            focal.y - (focal.y - store.mapOffY) * ratio + pan.y
                        )
                        store.mapZoom = newZoom
                        if (newZoom <= 1.001f) {
                            store.mapOffX = 0f
                            store.mapOffY = 0f
                        } else {
                            // 限制平移范围，避免把线网拖出屏幕
                            val maxX = (worldW / 2f) * bs * newZoom
                            val maxY = (worldH / 2f) * bs * newZoom
                            store.mapOffX = newOff.x.coerceIn(-maxX, maxX)
                            store.mapOffY = newOff.y.coerceIn(-maxY, maxY)
                        }
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures { pos -> selectAt(pos) }
                }
        ) {
            drawRect(p.background)
            val c = Offset(size.width / 2f, size.height / 2f)
            val zoom = store.mapZoom
            val k = baseScale * zoom
            val off = Offset(store.mapOffX, store.mapOffY)

            fun toScreen(wx: Float, wy: Float): Offset =
                Offset(c.x + (wx - worldW / 2f) * k + off.x, c.y + (wy - worldH / 2f) * k + off.y)

            val network = RailNetwork.network()
            if (network != null) {
                val zoomProgress = ((zoom - 1f) / 8f).coerceIn(0f, 1f)
                val lineWidthPx = (0.9f + 0.9f * zoomProgress) * density.density
                withTransform({
                    translate(c.x + off.x, c.y + off.y)
                    scale(k, k, pivot = Offset.Zero)
                    translate(-worldW / 2f, -worldH / 2f)
                }) {
                    drawPath(
                        path = network,
                        color = p.blue.copy(alpha = 0.34f),
                        style = Stroke(width = lineWidthPx / k, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }
            }

            // 车站打点（单次 drawPoints，全部 3,293 站）
            if (stationPoints.isNotEmpty()) {
                val radiusPx = (1.15f + 0.25f * zoom).coerceAtMost(3.2f) * density.density
                withTransform({
                    translate(c.x + off.x, c.y + off.y)
                    scale(k, k, pivot = Offset.Zero)
                    translate(-worldW / 2f, -worldH / 2f)
                }) {
                    drawPoints(
                        points = stationPoints,
                        pointMode = PointMode.Points,
                        color = p.blue.copy(alpha = 0.78f),
                        strokeWidth = radiusPx * 2f / k,
                        cap = StrokeCap.Round
                    )
                }
            }

            // 单趟车次高亮
            val highlightTrain = store.mapHighlightCode?.let { OfflineData.train(it) }
            if (highlightTrain != null) {
                val pts = RailNetwork.trainWorldPoints(highlightTrain)
                if (pts.size >= 2) {
                    val path = Path()
                    pts.forEachIndexed { i, pt ->
                        if (i == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y)
                    }
                    withTransform({
                        translate(c.x + off.x, c.y + off.y)
                        scale(k, k, pivot = Offset.Zero)
                        translate(-worldW / 2f, -worldH / 2f)
                    }) {
                        drawPath(
                            path = path,
                            color = p.orange,
                            style = Stroke(width = 3.4f * density.density / k, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                    }
                    for (pt in pts) {
                        val sp = toScreen(pt.x, pt.y)
                        drawCircle(color = Color.White, radius = 3.6f * density.density, center = sp)
                        drawCircle(color = p.orange, radius = 2.4f * density.density, center = sp)
                    }
                }
            }

            // 选中车站标记与站名
            val selected = store.mapSelectedStation
            if (selected != null) {
                val coord = StationCoords.coordinate(selected.code)
                if (coord != null) {
                    val wpt = RailNetwork.worldOf(coord.lat, coord.lon)
                    val sp = toScreen(wpt.x, wpt.y)
                    drawCircle(color = p.blue.copy(alpha = 0.18f), radius = 16f * density.density, center = sp)
                    drawCircle(color = Color.White, radius = 8f * density.density, center = sp)
                    drawCircle(color = p.blue, radius = 6f * density.density, center = sp)
                }
            }
        }

        // 选中站名标注（Canvas 上层，屏幕坐标）
        val selected = store.mapSelectedStation
        if (selected != null && canvasSize.width > 0) {
            val coord = StationCoords.coordinate(selected.code)
            if (coord != null) {
                val wpt = RailNetwork.worldOf(coord.lat, coord.lon)
                val k = baseScale * store.mapZoom
                val sx = canvasSize.width / 2f + (wpt.x - worldW / 2f) * k + store.mapOffX
                val sy = canvasSize.height / 2f + (wpt.y - worldH / 2f) * k + store.mapOffY
                Canvas(Modifier.fillMaxSize()) {
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        textSize = 12.sp.toPx()
                        isFakeBoldText = true
                        color = p.textPrimary.toArgb()
                    }
                    val lp = Offset(sx + 12.dp.toPx(), sy - 10.dp.toPx())
                    // 浅色底衬 + 文字
                    drawRoundRect(
                        color = p.card.copy(alpha = 0.92f),
                        topLeft = Offset(lp.x - 4.dp.toPx(), lp.y - 12.dp.toPx()),
                        size = androidx.compose.ui.geometry.Size(
                            (selected.name.length * 12.sp.toPx() + 8.dp.toPx()),
                            17.dp.toPx()
                        ),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(4.dp.toPx(), 4.dp.toPx())
                    )
                    drawContext.canvas.nativeCanvas.drawText(selected.name, lp.x, lp.y, paint)
                }
            }
        }

        // 搜索结果列表（内容层内，实色卡片）
        if (store.mapSearchKeyword.trim().isNotEmpty() && showResults) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(start = 14.dp, end = 14.dp, top = 58.dp)
            ) {
                SolidCard(padding = 0.dp) {
                    if (searchResults.isEmpty()) {
                        BasicText(
                            "离线包无此站：${store.mapSearchKeyword.trim()}",
                            style = textStyle(p.textSecondary, 13f),
                            modifier = Modifier.padding(14.dp)
                        )
                    } else {
                        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 320.dp)) {
                            items(searchResults.take(30), key = { it.code + it.name }) { station ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            store.mapSelectedStation = station
                                            store.mapHighlightCode = null
                                            showResults = false
                                            val coord = StationCoords.coordinate(station.code)
                                            if (coord != null && canvasSize.width > 0) {
                                                val wpt = RailNetwork.worldOf(coord.lat, coord.lon)
                                                val zoom = 24f
                                                val k = baseScale * zoom
                                                store.mapZoom = zoom
                                                store.mapOffX = -(wpt.x - worldW / 2f) * k
                                                store.mapOffY = -(wpt.y - worldH / 2f) * k
                                            } else {
                                                store.mapZoom = 1f; store.mapOffX = 0f; store.mapOffY = 0f
                                            }
                                        }
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    BasicText(station.name, style = textStyle(p.textPrimary, 15f), modifier = Modifier.weight(1f))
                                    if (StationCoords.coordinate(station.code) == null) {
                                        OrangeTag("无坐标")
                                    } else {
                                        BasicText(station.code, style = textStyle(p.textSecondary, 12f, mono = true))
                                    }
                                }
                                Hairline(Modifier.padding(horizontal = 14.dp))
                            }
                        }
                    }
                }
            }
        }

        // 底部卡片（车次高亮卡 / 车站卡），位于底部导航栏上方
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 14.dp, end = 14.dp, bottom = 86.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.Start
        ) {
            val highlightTrain = store.mapHighlightCode?.let { OfflineData.train(it) }
            if (highlightTrain != null) {
                val pts = RailNetwork.trainWorldPoints(highlightTrain)
                val skipped = highlightTrain.stops.size - pts.size
                SolidCard(padding = 14.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BasicText(highlightTrain.code, style = textStyle(p.textPrimary, 16f, FontWeight.Bold))
                            BasicText(
                                "${highlightTrain.fromName} → ${highlightTrain.toName}",
                                style = textStyle(p.textSecondary, 13f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            GlassButton(onClick = { store.mapHighlightCode = null }, horizontalPadding = 10.dp, verticalPadding = 6.dp) {
                                BasicText("清除高亮", style = textStyle(p.blue, 12f, FontWeight.SemiBold))
                            }
                        }
                        BasicText(
                            "共 ${highlightTrain.stops.size} 个停站，橙线为该车次停站连线示意。" +
                                if (skipped > 0) "$skipped 个停站无坐标已跳过。" else "",
                            style = textStyle(p.textSecondary, 12f, lineHeight = 17f)
                        )
                    }
                }
            } else if (selected != null) {
                SolidCard(padding = 14.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BasicText(selected.name, style = textStyle(p.textPrimary, 16f, FontWeight.Bold))
                            BasicText(selected.code, style = textStyle(p.textSecondary, 12f, mono = true))
                            Spacer(Modifier.weight(1f))
                            if (StationCoords.coordinate(selected.code) == null) {
                                OrangeTag("离线包无此站坐标")
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            PrimaryButton(
                                "设为出发站",
                                onClick = { store.setStationFromMap(selected, true) },
                                modifier = Modifier.weight(1f),
                                compact = true
                            )
                            GlassButton(
                                onClick = { store.setStationFromMap(selected, false) },
                                tone = GlassTone.SELECTED,
                                modifier = Modifier.weight(1f),
                                horizontalPadding = 8.dp,
                                verticalPadding = 9.dp,
                                rowModifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.Center
                            ) {
                                BasicText("设为到达站", style = textStyle(p.blue, 13f, FontWeight.SemiBold))
                            }
                        }
                    }
                }
            }
            // 数据署名（© OpenStreetMap contributors）
            BasicText(
                "站间连线示意 · 车站坐标 © OpenStreetMap contributors",
                style = textStyle(p.textSecondary, 10f),
                modifier = Modifier
                    .background(p.card.copy(alpha = 0.86f), androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
    }
}
