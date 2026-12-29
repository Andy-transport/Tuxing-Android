package com.andytransport.tuxing

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun AboutContent(store: TuxingStore) {
    val p = LocalPalette.current
    val pack = OfflineData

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
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                BasicText("途行 TrackGo", style = textStyle(p.textPrimary, 17f, FontWeight.Bold))
                BasicText(
                    "离线列车时刻查询、调图对比，动车组交路与运用查询。",
                    style = textStyle(p.textPrimary, 14f, lineHeight = 20f)
                )
                BasicText(
                    "仅查询，不售票；购票请前往12306官方渠道。",
                    style = textStyle(p.textSecondary, 13f, lineHeight = 19f)
                )
            }
        }

        // 外观：跟随系统 / 深色 / 浅色
        SolidCard {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                BasicText("外观", style = textStyle(p.textPrimary, 15f, FontWeight.Bold))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    for (mode in AppearanceMode.entries) {
                        val selected = store.appearance == mode
                        GlassSurface(
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(50),
                            tone = if (selected) GlassTone.SELECTED else GlassTone.NEUTRAL,
                            onClick = { store.updateAppearance(mode) },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 9.dp)
                        ) {
                            androidx.compose.foundation.layout.Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.Center
                            ) {
                                BasicText(
                                    mode.label,
                                    style = textStyle(if (selected) p.blue else p.textPrimary, 13f, FontWeight.SemiBold),
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
                BasicText(store.appearance.footnote, style = textStyle(p.textSecondary, 12f, lineHeight = 17f))
            }
        }

        // 离线时刻表与 CC BY 4.0 署名：整张卡可点。
        SolidCard(modifier = Modifier.clickable(role = Role.Button) { store.openOfflineTimetable() }) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BasicText("离线时刻表", style = textStyle(p.textPrimary, 15f, FontWeight.Bold), modifier = Modifier.weight(1f))
                    BasicText("查看", style = textStyle(p.blue, 12f, FontWeight.SemiBold))
                    GlyphIcon(Glyph.CHEVRON_RIGHT, p.textMuted, 14.dp)
                }
                BasicText(
                    "车次与调图对比完全离线，使用预置数据包 ${pack.feedVersionText}，覆盖 ${pack.feedStartText} 至 ${pack.feedEndText}，" +
                        "共 ${pack.trainCount} 趟、${pack.stationCount} 站。图定时刻，临客加开、停运与晚点不在内。",
                    style = textStyle(p.textSecondary, 13f, lineHeight = 19f)
                )
                Hairline(Modifier.padding(vertical = 4.dp))
                BasicText(
                    "离线时刻数据：wensimehrp/chinese-railway-gtfs，CC BY 4.0，已做格式转换（剔除 shapes、字段重排）。",
                    style = textStyle(p.textPrimary, 13f, lineHeight = 19f)
                )
                BasicText(
                    "来源与许可原文：https://github.com/wensimehrp/chinese-railway-gtfs （LICENSE.upstream.txt 随仓库 offline-pack/ 收录）",
                    style = textStyle(p.textSecondary, 12f, lineHeight = 18f)
                )
                BasicText(
                    "车站坐标：© OpenStreetMap contributors（WGS-84，来自上游 GTFS stops.txt）。",
                    style = textStyle(p.textSecondary, 12f, lineHeight = 18f)
                )
            }
        }

        // 交路
        SolidCard {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                BasicText("交路", style = textStyle(p.textPrimary, 15f, FontWeight.Bold))
                BasicText(
                    "交路与运用为联网查询（api.rail.re），结果会存到本机，断网时显示上次缓存并标注更新时间。交路数据为车迷社区整理，权利归原站所有，请勿滥用调用。",
                    style = textStyle(p.textSecondary, 13f, lineHeight = 19f)
                )
            }
        }

        // 地图
        SolidCard {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                BasicText("地图", style = textStyle(p.textPrimary, 15f, FontWeight.Bold))
                BasicText(
                    "原生 Compose Canvas 矢量站网图：全国站间连线示意（非真实轨道几何），不接任何第三方地图 SDK、无需 API Key。车站坐标 © OpenStreetMap contributors。",
                    style = textStyle(p.textSecondary, 13f, lineHeight = 19f)
                )
            }
        }

        // 声明
        SolidCard {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                BasicText("声明", style = textStyle(p.textPrimary, 15f, FontWeight.Bold))
                BasicText(
                    "本应用为非官方工具，与中国国家铁路集团及12306无隶属关系。查询结果仅供参考，出行请以车站公告和12306为准。",
                    style = textStyle(p.textSecondary, 13f, lineHeight = 19f)
                )
            }
        }

        // 版本
        SolidCard {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BasicText("版本", style = textStyle(p.textSecondary, 14f), modifier = Modifier.weight(1f))
                    BasicText("1.0.3 (4)", style = textStyle(p.textSecondary, 14f))
                }
                if (store.safeMode) {
                    BasicText(
                        "安全模式已开启（上次运行检测到崩溃，已关闭实时折射特效，退回磨砂材质；下次启动自动恢复）。",
                        style = textStyle(p.orange, 12f, lineHeight = 17f)
                    )
                }
                BasicText(
                    "代码以 MIT 许可开源；离线数据 CC BY 4.0；图标与「途行 TrackGo」名称不在 MIT 授权范围内。",
                    style = textStyle(p.textMuted, 11f, lineHeight = 16f)
                )
            }
        }
    }
}
