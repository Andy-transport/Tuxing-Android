package com.andytransport.tuxing

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** 独立离线时刻表浏览页。只访问预置 OfflineData，不触发交路联网查询。 */
@Composable
fun OfflineTimetableContent(store: TuxingStore) {
    val p = LocalPalette.current
    val pack = OfflineData
    val keyboard = LocalSoftwareKeyboardController.current
    val query = store.timetableSearch
    val date = store.timetableDate
    var message by remember { mutableStateOf<String?>(null) }
    val all = remember(pack.loaded) {
        pack.allTrains().sortedWith(compareBy<OfflineTrain> { it.code.length }.thenBy { it.code })
    }
    val results = remember(query, all) {
        if (query.isBlank()) all else pack.searchTrains(query, limit = pack.trainCount)
    }

    fun openTrain(train: OfflineTrain) {
        val result = pack.fullResult(train)
        val from = result?.let { pack.station(pack.stationName(it.fromStop.stationIdx)) }
        val to = result?.let { pack.station(pack.stationName(it.toStop.stationIdx)) }
        if (result == null || from == null || to == null) {
            message = "该车次的离线停站数据不完整，无法打开详情。"
            return
        }
        keyboard?.hide()
        message = null
        store.push(TrainRoute.Detail(result, from, to, date, offlineOnly = true))
    }

    fun submit() {
        keyboard?.hide()
        if (query.isBlank()) {
            message = "可输入车次号（如 G21），或直接点击下方车次查看。"
            return
        }
        val exact = pack.train(query)
        if (exact != null) openTrain(exact)
        else message = if (results.isEmpty()) "离线包无此车次：$query。" else "请选择下方匹配的车次。"
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 64.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            SolidCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    BasicText("全国列车时刻", style = textStyle(p.textPrimary, 17f, FontWeight.Bold))
                    BasicText(
                        "数据包 ${pack.feedVersionText} · ${pack.feedStartText} 至 ${pack.feedEndText} · ${pack.trainCount} 趟。图定时刻，完全离线；不含临时变更。",
                        style = textStyle(p.textSecondary, 12f, lineHeight = 18f)
                    )
                    DateRow("查看日期", date, onClick = {
                        store.openDatePicker("查看日期", date) { store.timetableDate = it }
                    })
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        InnerCard(modifier = Modifier.weight(1f), corner = 12.dp, padding = PaddingValues(horizontal = 12.dp, vertical = 11.dp)) {
                            BasicTextField(
                                value = query,
                                onValueChange = { raw ->
                                    store.timetableSearch = pack.normalizedTrainCode(raw)
                                    message = null
                                },
                                modifier = Modifier.fillMaxWidth(),
                                textStyle = textStyle(p.textPrimary, 15f),
                                cursorBrush = SolidColor(p.blue),
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = { submit() }),
                                decorationBox = { inner ->
                                    Box(contentAlignment = Alignment.CenterStart) {
                                        if (query.isEmpty()) BasicText("输入车次号，如 G21", style = textStyle(p.textMuted, 14f), maxLines = 1)
                                        inner()
                                    }
                                }
                            )
                        }
                        PrimaryButton("查询", onClick = { submit() }, compact = true)
                    }
                    message?.let { BasicText(it, style = textStyle(p.orange, 12f, lineHeight = 17f)) }
                    pack.loadError?.let { BasicText(it, style = textStyle(p.red, 12f)) }
                    BasicText("点击车次查看完整停站时刻。所选日期不开行的车次仍可浏览图定时刻。", style = textStyle(p.textMuted, 12f, lineHeight = 17f))
                }
            }
        }
        item {
            BasicText("共 ${results.size} 趟${if (query.isBlank()) "" else "匹配车次"}", style = textStyle(p.textSecondary, 13f, FontWeight.SemiBold))
        }
        if (results.isEmpty()) item {
            SolidCard {
                BasicText(if (pack.loaded) "没有匹配的车次，请尝试其他车次号。" else "离线数据暂不可用，请重新打开应用。", style = textStyle(p.textSecondary, 13f))
            }
        }
        items(results) { train ->
            SolidCard(
                modifier = Modifier.clickable(role = Role.Button) { openTrain(train) },
                padding = 12.dp
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BasicText(train.code, style = textStyle(p.textPrimary, 16f, FontWeight.Bold))
                            TypeChip(train.typeName)
                            Spacer(Modifier.weight(1f))
                            BasicText(if (pack.runs(train, date)) "开行" else "当日不开行", style = textStyle(p.textSecondary, 11f), maxLines = 1)
                        }
                        BasicText("${train.fromName} → ${train.toName}", style = textStyle(p.textSecondary, 13f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    GlyphIcon(Glyph.CHEVRON_RIGHT, p.textMuted, 14.dp)
                }
            }
        }
    }
}
