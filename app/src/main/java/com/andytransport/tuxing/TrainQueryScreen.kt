package com.andytransport.tuxing

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.YearMonth

// MARK: - 通用小控件

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val p = LocalPalette.current
    val interaction = remember { MutableInteractionSource() }
    val scale by rememberPressScale(interaction, 0.96f)
    val shape = RoundedCornerShape(if (compact) 12.dp else 14.dp)
    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(p.blue)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = if (compact) 14.dp else 16.dp, vertical = if (compact) 9.dp else 12.dp),
        contentAlignment = Alignment.Center
    ) {
        BasicText(
            text,
            style = textStyle(Color.White, if (compact) 13f else 15f, FontWeight.SemiBold),
            maxLines = 1
        )
    }
}

/// 出发站 / 到达站选择块（卡内实色小卡）。
@Composable
fun StationField(
    title: String,
    station: Station,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalPalette.current
    InnerCard(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        corner = 12.dp,
        padding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Column {
            BasicText(title, style = textStyle(p.textSecondary, 11f))
            BasicText(
                station.name,
                style = textStyle(p.textPrimary, 18f, FontWeight.Bold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/// 交换出发 / 到达的磨砂圆钮（内容层内，不采样 backdrop）。
@Composable
fun SwapCircleButton(modifier: Modifier = Modifier, onClick: () -> Unit) {
    val p = LocalPalette.current
    GlassSurface(
        modifier = modifier.size(40.dp),
        shape = CircleShape,
        tone = GlassTone.NEUTRAL,
        onClick = onClick
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            GlyphIcon(Glyph.SWAP, p.blue, 17.dp)
        }
    }
}

/// 日期行（点击弹出日期选择）。
@Composable
fun DateRow(
    label: String,
    date: LocalDate,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalPalette.current
    InnerCard(modifier = modifier.fillMaxWidth(), corner = 12.dp, padding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            BasicText(label, style = textStyle(p.textSecondary, 14f))
            Spacer(Modifier.weight(1f))
            BasicText("${date.dayText()} ${date.weekdayText()}", style = textStyle(p.textPrimary, 14f, FontWeight.SemiBold))
            GlyphIcon(Glyph.CHEVRON_RIGHT, p.textMuted, 12.dp)
        }
    }
}

@Composable
private fun Backdrop0() = Unit // 占位，避免误用

// MARK: - 车次首页（根 Tab）

@Composable
fun TrainHomeContent(store: TuxingStore) {
    val p = LocalPalette.current
    val pack = OfflineData
    var trainCodeInput by remember { mutableStateOf("") }
    var trainCodeMessage by remember { mutableStateOf<String?>(null) }
    val dateInPack = pack.dayOffset(store.date) != null

    fun openTrain(train: OfflineTrain) {
        val result = pack.fullResult(train)
        val f = pack.station(train.fromName)
        val t = pack.station(train.toName)
        if (result == null || f == null || t == null) {
            trainCodeMessage = "离线包中 ${train.code} 的停站数据不完整，无法打开详情。"
            return
        }
        trainCodeMessage = null
        store.push(TrainRoute.Detail(result, f, t, store.date))
    }

    fun submitTrainCode() {
        val q = pack.normalizedTrainCode(trainCodeInput)
        if (q.isEmpty()) {
            trainCodeMessage = "先输入车次号，如 G21。"
            return
        }
        val exact = pack.train(q)
        if (exact != null) {
            openTrain(exact)
        } else if (pack.searchTrainCount(q) > 0) {
            trainCodeMessage = "没有正好是 $q 的车次，下面是相近候选，点一趟查看。"
        } else {
            trainCodeMessage = "离线包无此车次：$q。"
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
        // 站到站查询卡
        SolidCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StationField("出发站", store.from, onClick = {
                        store.openStationPicker("选择出发站") { store.from = it }
                    }, modifier = Modifier.weight(1f))
                    SwapCircleButton {
                        val t = store.from
                        store.from = store.to
                        store.to = t
                    }
                    StationField("到达站", store.to, onClick = {
                        store.openStationPicker("选择到达站") { store.to = it }
                    }, modifier = Modifier.weight(1f))
                }
                DateRow("出发日期", store.date, onClick = {
                    store.openDatePicker("出发日期", store.date) { store.date = it }
                })
                if (!dateInPack) {
                    BasicText(
                        "所选日期不在离线数据包覆盖期（${pack.feedStartText} 至 ${pack.feedEndText}）内，该日期无开行数据。",
                        style = textStyle(p.orange, 12f, lineHeight = 17f)
                    )
                }
                PrimaryButton(
                    text = "查询车次",
                    onClick = { store.push(TrainRoute.Results(store.from, store.to, store.date)) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // 按车次号查询卡
        SolidCard {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                BasicText("按车次号查询", style = textStyle(p.textPrimary, 15f, FontWeight.Bold))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    InnerCard(modifier = Modifier.weight(1f), corner = 12.dp, padding = PaddingValues(horizontal = 12.dp, vertical = 11.dp)) {
                        BasicTextField(
                            value = trainCodeInput,
                            onValueChange = { raw ->
                                trainCodeInput = pack.normalizedTrainCode(raw)
                                trainCodeMessage = null
                            },
                            modifier = Modifier.fillMaxWidth(),
                            textStyle = textStyle(p.textPrimary, 15f),
                            cursorBrush = SolidColor(p.blue),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Characters,
                                imeAction = ImeAction.Search
                            ),
                            keyboardActions = KeyboardActions(onSearch = { submitTrainCode() }),
                            decorationBox = { inner ->
                                Box(contentAlignment = Alignment.CenterStart) {
                                    if (trainCodeInput.isEmpty()) {
                                        BasicText("输入车次号，如 G21", style = textStyle(p.textMuted, 15f), maxLines = 1)
                                    }
                                    inner()
                                }
                            }
                        )
                    }
                    PrimaryButton("查询", onClick = { submitTrainCode() }, compact = true)
                }
                if (trainCodeMessage != null) {
                    BasicText(trainCodeMessage!!, style = textStyle(p.orange, 12f, lineHeight = 17f))
                }
                val q = pack.normalizedTrainCode(trainCodeInput)
                if (q.length >= 2) {
                    val candidates = remember(q, pack.loaded) { pack.searchTrains(q, limit = 8) }
                    val total = remember(q, pack.loaded) { pack.searchTrainCount(q) }
                    if (candidates.isEmpty()) {
                        BasicText(
                            "离线包无此车次：$q。数据包覆盖 ${pack.feedStartText} 至 ${pack.feedEndText}，共 ${pack.trainCount} 趟，查不到不等于现实中没有这趟车。",
                            style = textStyle(p.textSecondary, 12f, lineHeight = 17f)
                        )
                    } else {
                        Column {
                            candidates.forEachIndexed { i, train ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { openTrain(train) }
                                        .padding(vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    BasicText(train.code, style = textStyle(p.textPrimary, 15f, FontWeight.Bold))
                                    TypeChip(train.typeName)
                                    Spacer(Modifier.weight(1f))
                                    BasicText(
                                        "${train.fromName} → ${train.toName}",
                                        style = textStyle(p.textSecondary, 12f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (i < candidates.size - 1) Hairline()
                            }
                            if (total > candidates.size) {
                                BasicText(
                                    "共 $total 趟以 $q 开头，继续输入可缩小范围。",
                                    style = textStyle(p.textMuted, 11f),
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // 调图对比入口卡
        SolidCard(padding = 14.dp) {
            Row(
                modifier = Modifier.fillMaxWidth().clickable {
                    store.push(TrainRoute.Compare(store.from, store.to))
                },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(p.blue.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    GlyphIcon(Glyph.SWAP, p.blue, 18.dp)
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    BasicText("调图对比", style = textStyle(p.textPrimary, 15f, FontWeight.Bold))
                    BasicText("对比两个日期的车次变化（离线）", style = textStyle(p.textSecondary, 12f))
                }
                GlyphIcon(Glyph.CHEVRON_RIGHT, p.textMuted, 14.dp)
            }
        }

        // 整张卡可点，进入真正的离线车次时刻表。
        SolidCard(modifier = Modifier.clickable(role = Role.Button) { store.openOfflineTimetable() }) {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BasicText("离线时刻表", style = textStyle(p.textPrimary, 14f, FontWeight.Bold), modifier = Modifier.weight(1f))
                    BasicText("查看", style = textStyle(p.blue, 12f, FontWeight.SemiBold))
                    Spacer(Modifier.width(6.dp))
                    GlyphIcon(Glyph.CHEVRON_RIGHT, p.textMuted, 14.dp)
                }
                BasicText(
                    "数据包 ${pack.feedVersionText} · 覆盖 ${pack.feedStartText} 至 ${pack.feedEndText} · ${pack.trainCount} 趟 / ${pack.stationCount} 站。" +
                        "图定时刻，完全离线查询；临客加开、停运与晚点不在内，出行请以车站公告为准。仅查询，不售票。",
                    style = textStyle(p.textSecondary, 12f, lineHeight = 18f)
                )
                if (pack.loadError != null) {
                    BasicText(pack.loadError ?: "", style = textStyle(p.red, 12f))
                }
            }
        }
    }
}

// MARK: - 车次结果页

@Composable
fun TrainResultsContent(store: TuxingStore, route: TrainRoute.Results) {
    val p = LocalPalette.current
    val pack = OfflineData
    val filter = store.resultFilter
    var showAlternatives by remember(route) { mutableStateOf(false) }

    LaunchedEffect(route) { store.resultFilter = "全部" }

    val all by produceState<List<TrainResult>>(initialValue = emptyList(), route.from, route.to, route.date) {
        value = withContext(Dispatchers.Default) { pack.query(route.from, route.to, route.date) }
    }
    val alts by produceState<List<OfflineData.SameCityAlternative>>(initialValue = emptyList(), route.from, route.to, route.date) {
        value = withContext(Dispatchers.Default) { pack.sameCityAlternatives(route.from, route.to, route.date) }
    }
    val shown = if (filter == "全部") all else all.filter { it.train.prefix == filter }
    val shownAlts = if (filter == "全部") alts else alts.filter { it.result.train.prefix == filter }
    val inPack = pack.dayOffset(route.date) != null

    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 112.dp, bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (!inPack) {
            item {
                EmptyCard(
                    "日期超出数据包覆盖期",
                    "离线数据包覆盖 ${pack.feedStartText} 至 ${pack.feedEndText}，${route.date.dayText()} 无开行数据。"
                )
            }
        } else if (all.isEmpty()) {
            item {
                EmptyCard(
                    "当天没有直达车次",
                    "${route.from.name} → ${route.to.name} 在 ${route.date.dayText()} 的离线时刻表中没有直达车次（可能该日不开行，或需中转换乘）。"
                )
            }
        } else if (shown.isEmpty()) {
            item {
                EmptyCard(
                    "当前筛选下没有车次",
                    "当天共 ${all.size} 趟，筛选为「$filter」后为 0 趟。",
                    action = {
                        GlassButton(onClick = { store.resultFilter = "全部" }, tone = GlassTone.SELECTED) {
                            BasicText("重置筛选", style = textStyle(p.blue, 12f, FontWeight.SemiBold))
                        }
                    }
                )
            }
        } else {
            item {
                BasicText(
                    "共 ${shown.size} 趟 · 离线图定时刻",
                    style = textStyle(p.textSecondary, 12f)
                )
            }
            items(shown, key = { it.train.code + "|" + it.departMin + "|" + it.arriveMin }) { result ->
                TrainRowCard(
                    result = result,
                    fromName = route.from.name,
                    toName = route.to.name,
                    onClick = { store.push(TrainRoute.Detail(result, route.from, route.to, route.date)) }
                )
            }
        }

        if (inPack) {
            if (shownAlts.isNotEmpty()) {
                item {
                    SolidCard {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                BasicText(
                                    if (all.isEmpty()) "同城其他站有车" else "同城其他站补充",
                                    style = textStyle(p.textPrimary, 14f, FontWeight.Bold)
                                )
                                Spacer(Modifier.weight(1f))
                                BasicText("${shownAlts.size} 趟", style = textStyle(p.textSecondary, 12f))
                                if (all.isNotEmpty()) {
                                    GlassButton(onClick = { showAlternatives = !showAlternatives }, tone = GlassTone.SELECTED) {
                                        BasicText(if (showAlternatives) "收起" else "展开", style = textStyle(p.blue, 12f, FontWeight.SemiBold))
                                    }
                                }
                            }
                            BasicText(
                                "按站名城市前缀推断同城站组合（如锦州地区站 × 北京地区站），每趟实际出发/到达站见卡片，请确认车站再出行。",
                                style = textStyle(p.textMuted, 11f, lineHeight = 16f)
                            )
                            if (all.isEmpty() || showAlternatives) {
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    for (alt in shownAlts) {
                                        TrainRowCard(
                                            result = alt.result,
                                            fromName = alt.from.name,
                                            toName = alt.to.name,
                                            onClick = { store.push(TrainRoute.Detail(alt.result, alt.from, alt.to, route.date)) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else if (all.isEmpty()) {
                item {
                    BasicText(
                        "同城其他站组合在当天也没有直达车次（离线时刻表）。",
                        style = textStyle(p.textSecondary, 12f)
                    )
                }
            }
        }
    }
}

// MARK: - 车次详情页

@Composable
fun TrainDetailContent(store: TuxingStore, route: TrainRoute.Detail) {
    val p = LocalPalette.current
    val pack = OfflineData
    val result = route.result
    val train = result.train
    val from = route.from
    val to = route.to
    val date = route.date
    val inPack = pack.dayOffset(date) != null
    val runsOnDate = pack.runs(train, date)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 64.dp, bottom = 104.dp)
            .navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        SolidCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BasicText(train.code, style = textStyle(p.textPrimary, 22f, FontWeight.Bold))
                    TypeChip(train.typeName)
                    Spacer(Modifier.weight(1f))
                    BasicText(date.dayText(), style = textStyle(p.textSecondary, 12f))
                }
                BasicText(
                    "${train.fromName} → ${train.toName} · ${from.name} ${fmtMin(result.departMin)} 发，${to.name} ${fmtMin(result.arriveMin)}${dayLabel(result.arriveMin)} 到 · 历时 ${fmtDuration(result.durationMin)}",
                    style = textStyle(p.textSecondary, 14f, lineHeight = 20f)
                )
                if (!inPack) {
                    BasicText(
                        "所选日期不在离线数据包覆盖期（${pack.feedStartText} 至 ${pack.feedEndText}）内，时刻为图定时刻。",
                        style = textStyle(p.orange, 12f)
                    )
                } else if (!runsOnDate) {
                    BasicText("该车次在所选日期不开行（离线开行日历），下方为图定时刻。", style = textStyle(p.orange, 12f))
                }
                BasicText("离线图定时刻，仅查询不售票；出行请以车站公告为准。", style = textStyle(p.textMuted, 11f))
            }
        }

        // 停站时刻
        SolidCard {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                BasicText("停站时刻", style = textStyle(p.textPrimary, 16f, FontWeight.Bold))
                if (train.onlyFirstLast) {
                    BasicText(
                        "该车次在离线数据包中只有始发与终到站记录，中间站时刻缺失，不做补造；查不到中间站不等于不停靠。",
                        style = textStyle(p.orange, 12f, lineHeight = 17f)
                    )
                }
                for (stop in train.stops) {
                    val name = pack.stationName(stop.stationIdx)
                    val inSegment = stop.departMin >= result.departMin && stop.arriveMin <= result.arriveMin
                    val isEnd = name == from.name || name == to.name
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isEnd) p.blue
                                    else if (inSegment) p.blue.copy(alpha = 0.5f)
                                    else p.gray.copy(alpha = 0.4f)
                                )
                        )
                        BasicText(
                            name,
                            style = textStyle(
                                if (inSegment) p.textPrimary else p.textSecondary,
                                14f,
                                if (isEnd) FontWeight.Bold else FontWeight.Normal
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        BasicText("到 ${fmtMin(stop.arriveMin)}${dayLabel(stop.arriveMin)}", style = textStyle(p.textSecondary, 11f), maxLines = 1)
                        BasicText("发 ${fmtMin(stop.departMin)}${dayLabel(stop.departMin)}", style = textStyle(p.textSecondary, 11f), maxLines = 1)
                    }
                }
            }
        }

        // 交路与运用（联网 api.rail.re，本地缓存）
        if (!route.offlineOnly) RoutingSectionContent(trainCode = train.code)
    }
}

// MARK: - 调图对比表单

@Composable
fun CompareFormContent(store: TuxingStore, route: TrainRoute.Compare) {
    val p = LocalPalette.current
    val pack = OfflineData
    var trainCodeInput by remember { mutableStateOf("") }
    var trainCodeMessage by remember { mutableStateOf<String?>(null) }

    fun submitCompare() {
        val q = pack.normalizedTrainCode(trainCodeInput)
        if (q.isEmpty()) {
            trainCodeMessage = null
            store.push(TrainRoute.CompareResults(store.from, store.to, store.compareBefore, store.compareAfter, null))
        } else if (pack.train(q) != null) {
            trainCodeMessage = null
            store.push(TrainRoute.CompareResults(store.from, store.to, store.compareBefore, store.compareAfter, q))
        } else if (pack.searchTrainCount(q) > 0) {
            trainCodeMessage = "没有正好是 $q 的车次，点下面候选选一趟，或清空车次号按站对比。"
        } else {
            trainCodeMessage = "离线包无此车次：$q，清空车次号可按站对比。"
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 64.dp, bottom = 104.dp)
            .navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        SolidCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StationField("出发站", store.from, onClick = {
                        store.openStationPicker("选择出发站") { store.from = it }
                    }, modifier = Modifier.weight(1f))
                    SwapCircleButton {
                        val t = store.from
                        store.from = store.to
                        store.to = t
                    }
                    StationField("到达站", store.to, onClick = {
                        store.openStationPicker("选择到达站") { store.to = it }
                    }, modifier = Modifier.weight(1f))
                }
                DateRow("调图前", store.compareBefore, onClick = {
                    store.openDatePicker("调图前", store.compareBefore) { store.compareBefore = it }
                })
                DateRow("调图后", store.compareAfter, onClick = {
                    store.openDatePicker("调图后", store.compareAfter) { store.compareAfter = it }
                })
                // 可选车次号
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    InnerCard(modifier = Modifier.fillMaxWidth(), corner = 12.dp, padding = PaddingValues(horizontal = 12.dp, vertical = 9.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            BasicText("车次号（可选）", style = textStyle(p.textSecondary, 13f), maxLines = 1)
                            BasicTextField(
                                value = trainCodeInput,
                                onValueChange = { raw ->
                                    trainCodeInput = pack.normalizedTrainCode(raw)
                                    trainCodeMessage = null
                                },
                                modifier = Modifier.weight(1f),
                                textStyle = textStyle(p.textPrimary, 14f, textAlign = TextAlign.End),
                                cursorBrush = SolidColor(p.blue),
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.Characters,
                                    imeAction = ImeAction.Search
                                ),
                                keyboardActions = KeyboardActions(onSearch = { submitCompare() }),
                                decorationBox = { inner ->
                                    Box(contentAlignment = Alignment.CenterEnd) {
                                        if (trainCodeInput.isEmpty()) {
                                            BasicText("如 G21，不填按站对比", style = textStyle(p.textMuted, 14f), maxLines = 1)
                                        }
                                        inner()
                                    }
                                }
                            )
                        }
                    }
                    if (trainCodeMessage != null) {
                        BasicText(trainCodeMessage!!, style = textStyle(p.orange, 12f, lineHeight = 17f))
                    }
                    val q = pack.normalizedTrainCode(trainCodeInput)
                    if (q.length >= 2 && pack.train(q) == null) {
                        val candidates = remember(q) { pack.searchTrains(q, limit = 5) }
                        if (candidates.isEmpty()) {
                            BasicText("离线包无此车次：$q。", style = textStyle(p.textSecondary, 12f))
                        } else {
                            Column {
                                candidates.forEachIndexed { i, train ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { trainCodeInput = train.code }
                                            .padding(vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        BasicText(train.code, style = textStyle(p.textPrimary, 15f, FontWeight.Bold))
                                        TypeChip(train.typeName)
                                        Spacer(Modifier.weight(1f))
                                        BasicText(
                                            "${train.fromName} → ${train.toName}",
                                            style = textStyle(p.textSecondary, 12f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (i < candidates.size - 1) Hairline()
                                }
                            }
                        }
                    }
                }
                BasicText(
                    "离线数据包覆盖 ${pack.feedStartText} 至 ${pack.feedEndText}。同一数据包内各车次时刻不变，对比差异主要来自两个日期的开行日不同（新增/取消为该日开行与否）。填车次号则只对比这一趟，不填按出发/到达站对比。",
                    style = textStyle(p.textSecondary, 12f, lineHeight = 18f)
                )
                PrimaryButton("开始对比", onClick = { submitCompare() }, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

// MARK: - 调图对比结果

private class CompareGroups(
    val added: List<TrainResult>,
    val removed: List<TrainResult>,
    val changed: List<Pair<TrainResult, TrainResult>>,
    val renumbered: List<Pair<TrainResult, TrainResult>>,
    val unchanged: List<TrainResult>
)

private fun buildGroups(beforeList: List<TrainResult>, afterList: List<TrainResult>): CompareGroups {
    val beforeByCode = HashMap<String, TrainResult>()
    for (r in beforeList) beforeByCode[r.train.code] = r
    val afterByCode = HashMap<String, TrainResult>()
    for (r in afterList) afterByCode[r.train.code] = r
    val changed = ArrayList<Pair<TrainResult, TrainResult>>()
    val unchanged = ArrayList<TrainResult>()
    val addedPool = ArrayList<TrainResult>()
    val removedPool = ArrayList<TrainResult>()
    for (r in afterList) {
        val old = beforeByCode[r.train.code]
        if (old != null) {
            if (old.departMin != r.departMin || old.arriveMin != r.arriveMin) changed.add(old to r)
            else unchanged.add(r)
        } else {
            addedPool.add(r)
        }
    }
    for (r in beforeList) if (afterByCode[r.train.code] == null) removedPool.add(r)
    val usedAdded = HashSet<String>()
    val renumbered = ArrayList<Pair<TrainResult, TrainResult>>()
    val removed = ArrayList<TrainResult>()
    for (old in removedPool) {
        val match = addedPool
            .filter {
                !usedAdded.contains(it.train.code) &&
                    it.train.fromName == old.train.fromName &&
                    it.train.toName == old.train.toName &&
                    kotlin.math.abs(it.departMin - old.departMin) <= 30 &&
                    kotlin.math.abs(it.arriveMin - old.arriveMin) <= 30
            }
            .minByOrNull {
                kotlin.math.abs(it.departMin - old.departMin) + kotlin.math.abs(it.arriveMin - old.arriveMin)
            }
        if (match != null) {
            usedAdded.add(match.train.code)
            renumbered.add(old to match)
        } else {
            removed.add(old)
        }
    }
    val added = addedPool.filter { !usedAdded.contains(it.train.code) }
    return CompareGroups(added, removed, changed, renumbered, unchanged)
}

@Composable
fun CompareResultsContent(store: TuxingStore, route: TrainRoute.CompareResults) {
    if (route.trainCode != null) {
        SingleTrainCompareContent(store, route, route.trainCode)
    } else {
        StationCompareContent(store, route)
    }
}

@Composable
private fun SingleTrainCompareContent(store: TuxingStore, route: TrainRoute.CompareResults, code: String) {
    val p = LocalPalette.current
    val pack = OfflineData
    val train = remember(code, pack.loaded) { pack.train(code) }
    val result = remember(train) { train?.let { pack.fullResult(it) } }
    val runsBefore = remember(train, route.before) { train?.let { pack.runs(it, route.before) } ?: false }
    val runsAfter = remember(train, route.after) { train?.let { pack.runs(it, route.after) } ?: false }
    val candidates = remember(train, route.before, route.after) {
        if (train != null && !runsAfter && pack.dayOffset(route.after) != null) {
            pack.renumberCandidates(train, route.before, route.after)
        } else emptyList()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 64.dp, bottom = 104.dp)
            .navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (train != null && result != null) {
            SolidCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BasicText(train.code, style = textStyle(p.textPrimary, 20f, FontWeight.Bold))
                        TypeChip(train.typeName)
                        Spacer(Modifier.weight(1f))
                        BasicText("${train.fromName} → ${train.toName}", style = textStyle(p.textSecondary, 12f))
                    }
                    BasicText(
                        "图定时刻 ${train.fromName} ${fmtMin(result.departMin)} 发 → ${train.toName} ${fmtMin(result.arriveMin)}${dayLabel(result.arriveMin)} 到 · 历时 ${fmtDuration(result.durationMin)}。同一数据包内时刻不变，对比看两日期开行与否。",
                        style = textStyle(p.textSecondary, 12f, lineHeight = 18f)
                    )
                    Hairline()
                    SingleDayRow("调图前", route.before, train)
                    SingleDayRow("调图后", route.after, train)
                    BasicText(
                        text = when {
                            runsBefore == runsAfter && runsBefore -> "结论：两日期都开行，时刻未变。"
                            runsBefore == runsAfter -> "结论：两日期都不开行。"
                            runsAfter -> "结论：调图后新增开行（调图前不开行）。"
                            else -> "结论：调图后取消开行（调图前开行）。"
                        },
                        style = textStyle(
                            if (runsBefore == runsAfter) p.textPrimary else if (runsAfter) p.green else p.red,
                            15f,
                            FontWeight.Bold
                        )
                    )
                    if (!runsAfter && pack.dayOffset(route.after) != null) {
                        Hairline()
                        if (candidates.isEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                BasicText("未找到疑似改号", style = textStyle(p.purple, 14f, FontWeight.Bold))
                                BasicText(
                                    "调图后日期没有始发终到相同、发到时刻相近的新增车次，${train.code} 疑似直接取消开行（离线包推测）。",
                                    style = textStyle(p.textSecondary, 12f, lineHeight = 17f)
                                )
                            }
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                BasicText("调图后改成什么车次号？", style = textStyle(p.purple, 14f, FontWeight.Bold))
                                for (cand in candidates) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                val r = pack.fullResult(cand.train) ?: return@clickable
                                                val f = pack.station(cand.train.fromName) ?: return@clickable
                                                val t = pack.station(cand.train.toName) ?: return@clickable
                                                store.push(TrainRoute.Detail(r, f, t, route.after))
                                            }
                                            .padding(vertical = 4.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            BasicText("疑似改号为 ${cand.train.code}", style = textStyle(p.textPrimary, 15f, FontWeight.Bold))
                                            TypeChip(cand.train.typeName)
                                            Spacer(Modifier.weight(1f))
                                            GlyphIcon(Glyph.CHEVRON_RIGHT, p.textMuted, 12.dp)
                                        }
                                        BasicText(
                                            "依据：${cand.basisText}（仅为推测，点看详情）",
                                            style = textStyle(p.textSecondary, 12f, lineHeight = 17f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                    val f = pack.station(train.fromName)
                    val t = pack.station(train.toName)
                    if (f != null && t != null) {
                        GlassButton(
                            onClick = { store.push(TrainRoute.Detail(result, f, t, route.after)) },
                            tone = GlassTone.SELECTED
                        ) {
                            BasicText("查看全部停站时刻", style = textStyle(p.blue, 12f, FontWeight.SemiBold))
                        }
                    }
                }
            }
        } else {
            EmptyCard(
                "离线包无此车次：$code",
                "数据包覆盖 ${pack.feedStartText} 至 ${pack.feedEndText}，查不到不等于现实中没有这趟车。"
            )
        }
    }
}

@Composable
private fun SingleDayRow(title: String, date: LocalDate, train: OfflineTrain) {
    val p = LocalPalette.current
    val pack = OfflineData
    val inPack = pack.dayOffset(date) != null
    val runs = pack.runs(train, date)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        BasicText(title, style = textStyle(p.textSecondary, 14f))
        BasicText(date.dayText(), style = textStyle(p.textPrimary, 14f))
        Spacer(Modifier.weight(1f))
        BasicText(
            text = if (!inPack) "超出数据包覆盖期" else if (runs) "开行" else "不开行",
            style = textStyle(
                if (!inPack) p.orange else if (runs) p.green else p.red,
                14f,
                FontWeight.Bold
            )
        )
    }
}

@Composable
private fun StationCompareContent(store: TuxingStore, route: TrainRoute.CompareResults) {
    val p = LocalPalette.current
    val pack = OfflineData
    var showUnchanged by remember(route) { mutableStateOf(false) }

    val beforeList by produceState<List<TrainResult>>(emptyList(), route.from, route.to, route.before) {
        value = withContext(Dispatchers.Default) { pack.query(route.from, route.to, route.before) }
    }
    val afterList by produceState<List<TrainResult>>(emptyList(), route.from, route.to, route.after) {
        value = withContext(Dispatchers.Default) { pack.query(route.from, route.to, route.after) }
    }
    val groups by produceState(CompareGroups(emptyList(), emptyList(), emptyList(), emptyList(), emptyList()), beforeList, afterList) {
        value = withContext(Dispatchers.Default) { buildGroups(beforeList, afterList) }
    }
    val altsAfter by produceState<List<OfflineData.SameCityAlternative>>(emptyList(), route.from, route.to, route.after, beforeList.size, afterList.size) {
        value = if (beforeList.isEmpty() && afterList.isEmpty()) {
            withContext(Dispatchers.Default) { pack.sameCityAlternatives(route.from, route.to, route.after) }
        } else emptyList()
    }
    val altsBefore by produceState<List<OfflineData.SameCityAlternative>>(emptyList(), route.from, route.to, route.before, altsAfter.size, beforeList.size, afterList.size) {
        value = if (altsAfter.isEmpty() && beforeList.isEmpty() && afterList.isEmpty()) {
            withContext(Dispatchers.Default) { pack.sameCityAlternatives(route.from, route.to, route.before) }
        } else emptyList()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 64.dp, bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SolidCard {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    BasicText("${route.from.name} → ${route.to.name}", style = textStyle(p.textPrimary, 15f, FontWeight.Bold))
                    BasicText(
                        "调图前 ${route.before.dayText()} 共 ${beforeList.size} 趟 · 调图后 ${route.after.dayText()} 共 ${afterList.size} 趟",
                        style = textStyle(p.textSecondary, 12f)
                    )
                    BasicText(
                        "新增 ${groups.added.size} · 取消 ${groups.removed.size} · 时刻变更 ${groups.changed.size} · 疑似改号 ${groups.renumbered.size} · 未变化 ${groups.unchanged.size}",
                        style = textStyle(p.textPrimary, 12f, FontWeight.Bold)
                    )
                    BasicText("离线数据包内时刻不变，差异主要来自开行日不同。", style = textStyle(p.textMuted, 11f))
                }
            }
        }

        if (groups.added.isNotEmpty()) {
            item { CompareSectionCard("新增车次（调图后开行）", p.green) { for (r in groups.added) CompareTrainLine(r) } }
        }
        if (groups.removed.isNotEmpty()) {
            item { CompareSectionCard("取消车次（调图后不开行）", p.red) { for (r in groups.removed) CompareTrainLine(r) } }
        }
        if (groups.changed.isNotEmpty()) {
            item {
                CompareSectionCard("时刻变更", p.orange) {
                    for ((old, new) in groups.changed) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                BasicText(new.train.code, style = textStyle(p.textPrimary, 15f, FontWeight.Bold))
                                TypeChip(new.train.typeName)
                            }
                            BasicText(
                                "${fmtMin(old.departMin)}→${fmtMin(old.arriveMin)} 改为 ${fmtMin(new.departMin)}→${fmtMin(new.arriveMin)}",
                                style = textStyle(p.textSecondary, 12f)
                            )
                        }
                    }
                }
            }
        }
        if (groups.renumbered.isNotEmpty()) {
            item {
                CompareSectionCard("疑似改号", p.purple) {
                    for ((old, new) in groups.renumbered) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { store.push(TrainRoute.Detail(new, route.from, route.to, route.after)) }
                                .padding(vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                BasicText("疑似改号为 ${new.train.code}（原 ${old.train.code}）", style = textStyle(p.textPrimary, 15f, FontWeight.Bold))
                                TypeChip(new.train.typeName)
                                Spacer(Modifier.weight(1f))
                                GlyphIcon(Glyph.CHEVRON_RIGHT, p.textMuted, 12.dp)
                            }
                            BasicText(
                                "依据：始发终到相同（${new.train.fromName} → ${new.train.toName}）· 本站 ${fmtMin(old.departMin)}→${fmtMin(old.arriveMin)} 改为 ${fmtMin(new.departMin)}→${fmtMin(new.arriveMin)}（仅为推测，点看详情）",
                                style = textStyle(p.textSecondary, 12f, lineHeight = 17f)
                            )
                        }
                    }
                }
            }
        }

        if (beforeList.isEmpty() && afterList.isEmpty()) {
            item {
                val useAfter = altsAfter.isNotEmpty()
                val alts = if (useAfter) altsAfter else altsBefore
                val altDate = if (useAfter) route.after else route.before
                if (alts.isNotEmpty()) {
                    CompareSectionCard("同城其他站有车（${altDate.dayText()}）", p.blue) {
                        BasicText(
                            "${route.from.name} → ${route.to.name} 两日期都无直达。按站名城市前缀推断同城站组合，每趟实际出发/到达站见卡片，请确认车站再出行。",
                            style = textStyle(p.textMuted, 11f, lineHeight = 16f)
                        )
                        for (alt in alts) {
                            TrainRowCard(
                                result = alt.result,
                                fromName = alt.from.name,
                                toName = alt.to.name,
                                onClick = { store.push(TrainRoute.Detail(alt.result, alt.from, alt.to, altDate)) }
                            )
                        }
                    }
                } else {
                    BasicText("同城其他站组合在两日期也没有直达车次（离线时刻表）。", style = textStyle(p.textSecondary, 12f))
                }
            }
        }

        item {
            CompareSectionCard("未变化 ${groups.unchanged.size} 趟", p.textSecondary) {
                GlassButton(onClick = { showUnchanged = !showUnchanged }, tone = GlassTone.SELECTED) {
                    BasicText(if (showUnchanged) "收起" else "展开查看", style = textStyle(p.blue, 12f, FontWeight.SemiBold))
                }
                if (showUnchanged) {
                    for (r in groups.unchanged) CompareTrainLine(r)
                }
            }
        }
    }
}

@Composable
private fun CompareSectionCard(title: String, titleColor: Color, content: @Composable () -> Unit) {
    SolidCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            BasicText(title, style = textStyle(titleColor, 14f, FontWeight.Bold))
            content()
        }
    }
}

@Composable
private fun CompareTrainLine(r: TrainResult) {
    val p = LocalPalette.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        BasicText(r.train.code, style = textStyle(p.textPrimary, 15f, FontWeight.Bold))
        TypeChip(r.train.typeName)
        Spacer(Modifier.weight(1f))
        BasicText(
            "${fmtMin(r.departMin)} → ${fmtMin(r.arriveMin)}${dayLabel(r.arriveMin)} · ${fmtDuration(r.durationMin)}",
            style = textStyle(p.textSecondary, 12f),
            maxLines = 1
        )
    }
}

// MARK: - 选站弹层（全屏，实色背景，覆盖在整个 App 最上层）

@Composable
fun StationPickerOverlay(store: TuxingStore) {
    val p = LocalPalette.current
    val title = store.pickerTitle ?: return
    var keyword by remember { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    LaunchedEffect(Unit) {
        delay(160)
        runCatching { focusRequester.requestFocus() }
    }

    val results = remember(keyword, OfflineData.loaded) { OfflineData.searchStations(keyword) }

    Box(
        Modifier
            .fillMaxSize()
            .background(p.background)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
    ) {
        Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                BasicText(title, style = textStyle(p.textPrimary, 20f, FontWeight.Bold), modifier = Modifier.weight(1f))
                GlassButton(onClick = { store.closeStationPicker() }, tone = GlassTone.SELECTED) {
                    BasicText("关闭", style = textStyle(p.blue, 13f, FontWeight.SemiBold))
                }
            }
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(13.dp),
                    tone = GlassTone.NEUTRAL,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlyphIcon(Glyph.SEARCH, p.textMuted, 15.dp)
                        BasicTextField(
                            value = keyword,
                            onValueChange = { keyword = it },
                            modifier = Modifier.weight(1f).focusRequester(focusRequester),
                            textStyle = textStyle(p.textPrimary, 15f),
                            cursorBrush = SolidColor(p.blue),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                            decorationBox = { inner ->
                                Box(contentAlignment = Alignment.CenterStart) {
                                    if (keyword.isEmpty()) {
                                        BasicText("站名或电报码", style = textStyle(p.textMuted, 15f), maxLines = 1)
                                    }
                                    inner()
                                }
                            }
                        )
                        if (keyword.isNotEmpty()) {
                            GlassSurface(
                                modifier = Modifier.size(26.dp),
                                shape = CircleShape,
                                tone = GlassTone.NEUTRAL,
                                onClick = { keyword = "" }
                            ) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    GlyphIcon(Glyph.CLOSE, p.textSecondary, 12.dp)
                                }
                            }
                        }
                    }
                }
                BasicText(
                    "离线包站表 ${OfflineData.stationCount} 站 · 同名站查询已合并",
                    style = textStyle(p.textMuted, 11f)
                )
            }
            Spacer(Modifier.height(8.dp))
            LazyColumn(Modifier.fillMaxSize().navigationBarsPadding(), contentPadding = PaddingValues(bottom = 24.dp)) {
                items(results, key = { it.code + it.name }) { station ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                keyboard?.hide()
                                store.pickerOnPick?.invoke(station)
                                store.closeStationPicker()
                            }
                            .padding(horizontal = 16.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BasicText(station.name, style = textStyle(p.textPrimary, 15f), modifier = Modifier.weight(1f))
                        BasicText(station.code, style = textStyle(p.textSecondary, 12f, mono = true))
                    }
                    Hairline(Modifier.padding(horizontal = 16.dp))
                }
            }
        }
    }
}

// MARK: - 日期选择弹层

@Composable
fun DatePickerOverlay(store: TuxingStore, req: DatePickerRequest) {
    val p = LocalPalette.current
    var month by remember(req.id) { mutableStateOf(YearMonth.from(req.initial)) }
    val range = req.range

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.42f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                store.closeDatePicker()
            }
            .padding(horizontal = 22.dp),
        contentAlignment = Alignment.Center
    ) {
        SolidCard(
            modifier = Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
            corner = 18.dp,
            padding = 16.dp
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // 月份切换
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val prevMonth = month.minusMonths(1)
                    val canPrev = prevMonth.atEndOfMonth() >= range.start
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .clickable(enabled = canPrev) { month = prevMonth },
                        contentAlignment = Alignment.Center
                    ) {
                        GlyphIcon(Glyph.BACK, if (canPrev) p.textPrimary else p.textMuted.copy(alpha = 0.4f), 16.dp)
                    }
                    BasicText(
                        "${month.year}年${month.monthValue}月",
                        style = textStyle(p.textPrimary, 17f, FontWeight.Bold, textAlign = TextAlign.Center),
                        modifier = Modifier.weight(1f)
                    )
                    val nextMonth = month.plusMonths(1)
                    val canNext = nextMonth.atDay(1) <= range.endInclusive
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .clickable(enabled = canNext) { month = nextMonth },
                        contentAlignment = Alignment.Center
                    ) {
                        GlyphIcon(Glyph.CHEVRON_RIGHT, if (canNext) p.textPrimary else p.textMuted.copy(alpha = 0.4f), 16.dp)
                    }
                }
                BasicText(req.title, style = textStyle(p.textSecondary, 12f, textAlign = TextAlign.Center), modifier = Modifier.fillMaxWidth())
                // 星期头
                Row(Modifier.fillMaxWidth()) {
                    for (w in listOf("一", "二", "三", "四", "五", "六", "日")) {
                        BasicText(
                            w,
                            style = textStyle(p.textMuted, 12f, FontWeight.SemiBold, textAlign = TextAlign.Center),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                // 日期网格
                val firstOffset = month.atDay(1).dayOfWeek.value - 1
                val daysInMonth = month.lengthOfMonth()
                val totalCells = firstOffset + daysInMonth
                val rows = (totalCells + 6) / 7
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    for (r in 0 until rows) {
                        Row(Modifier.fillMaxWidth()) {
                            for (c in 0 until 7) {
                                val idx = r * 7 + c
                                val day = idx - firstOffset + 1
                                Box(
                                    modifier = Modifier.weight(1f).height(40.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (day in 1..daysInMonth) {
                                        val d = month.atDay(day)
                                        val enabled = d >= range.start && d <= range.endInclusive
                                        val selected = d == req.initial
                                        val today = d == todayShanghai()
                                        Box(
                                            modifier = Modifier
                                                .size(36.dp)
                                                .clip(CircleShape)
                                                .background(if (selected) p.blue else Color.Transparent)
                                                .then(
                                                    if (today && !selected) Modifier.border(1.dp, p.blue.copy(alpha = 0.6f), CircleShape)
                                                    else Modifier
                                                )
                                                .clickable(enabled = enabled) {
                                                    req.onPick(d)
                                                    store.closeDatePicker()
                                                },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            BasicText(
                                                day.toString(),
                                                style = textStyle(
                                                    when {
                                                        selected -> Color.White
                                                        enabled -> p.textPrimary
                                                        else -> p.textMuted.copy(alpha = 0.4f)
                                                    },
                                                    14f,
                                                    if (selected || today) FontWeight.Bold else FontWeight.Normal,
                                                    textAlign = TextAlign.Center
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                BasicText(
                    "数据包覆盖 ${range.start.dayText()} 至 ${range.endInclusive.dayText()}",
                    style = textStyle(p.textMuted, 11f, textAlign = TextAlign.Center),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    val todayOk = todayShanghai() in range
                    if (todayOk) {
                        GlassButton(
                            onClick = {
                                req.onPick(todayShanghai())
                                store.closeDatePicker()
                            },
                            tone = GlassTone.SELECTED
                        ) { BasicText("今天", style = textStyle(p.blue, 13f, FontWeight.SemiBold)) }
                    }
                    Spacer(Modifier.width(8.dp))
                    GlassButton(onClick = { store.closeDatePicker() }) {
                        BasicText("取消", style = textStyle(p.textSecondary, 13f, FontWeight.SemiBold))
                    }
                }
            }
        }
    }
}
