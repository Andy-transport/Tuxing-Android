package com.andytransport.tuxing

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

private fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun TuxingApp(store: TuxingStore) {
    val systemDark = isSystemInDarkThemeCompat()
    val isDark = when (store.appearance) {
        AppearanceMode.SYSTEM -> systemDark
        AppearanceMode.DARK -> true
        AppearanceMode.LIGHT -> false
    }
    val palette = if (isDark) DarkPalette else LightPalette

    val view = LocalView.current
    SideEffect {
        val window = view.context.findActivity()?.window ?: return@SideEffect
        val controller = WindowCompat.getInsetsController(window, view)
        controller.isAppearanceLightStatusBars = !isDark
        controller.isAppearanceLightNavigationBars = !isDark
    }

    // 冷启动：后台加载离线数据包 / 坐标表 / 全国线网，最短开屏约 0.6 秒后淡出。
    val app = LocalContext.current.applicationContext
    var dataReady by remember { mutableStateOf(OfflineData.loaded && RailNetwork.ready) }
    val splashAlpha = remember { Animatable(1f) }
    var splashVisible by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        val start = System.currentTimeMillis()
        withContext(Dispatchers.Default) {
            OfflineData.load(app)
            StationCoords.load(app)
            RailNetwork.ensure()
        }
        val elapsed = System.currentTimeMillis() - start
        if (elapsed < 600) delay(600 - elapsed)
        dataReady = true
        delay(80)
        splashAlpha.animateTo(0f, tween(260, easing = FastOutSlowInEasing))
        splashVisible = false
    }

    BackHandler(enabled = canHandleBack(store)) {
        handleBack(store)
    }

    CompositionLocalProvider(LocalPalette provides palette) {
        Box(Modifier.fillMaxSize().background(palette.background)) {
            if (dataReady) {
                // 内容层：整屏内容录进 backdrop 图层，仅供记录层**之外**的悬浮控制层采样。
                // ⚠️ 记录层子树内部不得有任何 drawBackdrop（内容里的卡片 / 按钮全部是实色或 GlassSurface 磨砂材质），
                // 否则记录层会采样正在录制的自身图层，形成循环并在 RenderThread 触发 SIGSEGV 冷启动闪退。
                val backdrop = rememberLayerBackdrop()
                val sampleBackdrop = canSampleBackdrop()
                Box(
                    Modifier
                        .fillMaxSize()
                        .then(if (sampleBackdrop) Modifier.layerBackdrop(backdrop) else Modifier)
                        .background(palette.background)
                ) {
                    ActiveContent(store)
                }

                // 悬浮控制层：位于记录层外的兄弟节点，统一用 Backdrop 2.0.2 液态玻璃（API 26–32 / 安全模式自动降级磨砂）。
                AppOverlays(store, backdrop = if (sampleBackdrop) backdrop else null)

                // 全屏看图浮层（规划图）。
                if (store.planViewerId != null) {
                    PlanMapViewerOverlay(store)
                }
                // 选站 / 选日期弹层。
                if (store.pickerTitle != null) {
                    StationPickerOverlay(store)
                }
                store.datePicker?.let { req ->
                    DatePickerOverlay(store, req)
                }
            }

            if (splashVisible) {
                SplashScreen(palette, splashAlpha)
            }
        }
    }
}

@Composable
private fun isSystemInDarkThemeCompat(): Boolean =
    androidx.compose.foundation.isSystemInDarkTheme()

private fun canHandleBack(store: TuxingStore): Boolean =
    store.planViewerId != null || store.datePicker != null || store.pickerTitle != null ||
        store.trainStack.isNotEmpty() || store.selectedTab != Tab.TRAIN

private fun handleBack(store: TuxingStore) {
    when {
        store.planViewerId != null -> store.planViewerId = null
        store.datePicker != null -> store.closeDatePicker()
        store.pickerTitle != null -> store.closeStationPicker()
        store.selectedTab == Tab.TRAIN && store.trainStack.isNotEmpty() -> store.pop()
        else -> store.selectedTab = Tab.TRAIN
    }
}

@Composable
private fun SplashScreen(palette: Palette, alpha: Animatable<Float, *>) {
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                val a = alpha.value
                this.alpha = if (a.isFinite()) a.coerceIn(0f, 1f) else 0f
            }
            .background(palette.background)
    ) {
        val w = maxWidth
        val h = maxHeight
        // 与 iOS 开屏一致：图标中心 = 全屏中心 y-36（96dp），TrackGo 文字中心 = 全屏中心 y+45。
        Image(
            painter = painterResource(id = R.drawable.splash_icon),
            contentDescription = "途行",
            modifier = Modifier
                .size(96.dp)
                .offsetPercent(w, h, 0.5f, 0f, yShift = -36.dp)
        )
        BasicText(
            "TrackGo",
            style = textStyle(palette.textPrimary, 28f, FontWeight.SemiBold),
            modifier = Modifier.offsetPercent(w, h, 0.5f, 0f, yShift = 45.dp)
        )
    }
}

/// 把组件中心定位到 (w*fx, h*fy + yShift)（通过 layout 位移实现）。
private fun Modifier.offsetPercent(
    w: androidx.compose.ui.unit.Dp,
    h: androidx.compose.ui.unit.Dp,
    fx: Float,
    fy: Float,
    yShift: androidx.compose.ui.unit.Dp
): Modifier = this.layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
    val cx = (w.toPx() * fx).roundToInt() - placeable.width / 2
    val cy = (h.toPx() * fy).roundToInt() + yShift.roundToPx() - placeable.height / 2
    layout(constraints.maxWidth, constraints.maxHeight) {
        placeable.place(cx, cy)
    }
}

@Composable
private fun ActiveContent(store: TuxingStore) {
    when (store.selectedTab) {
        Tab.TRAIN -> when (val route = store.trainStack.lastOrNull()) {
            null -> TrainHomeContent(store)
            is TrainRoute.Results -> TrainResultsContent(store, route)
            is TrainRoute.Detail -> TrainDetailContent(store, route)
            is TrainRoute.Compare -> CompareFormContent(store, route)
            is TrainRoute.CompareResults -> CompareResultsContent(store, route)
        }
        Tab.ROUTING -> RoutingContent(store)
        Tab.PLAN -> PlanMapContent(store)
        Tab.MAP -> StationMapContent(store)
        Tab.ABOUT -> AboutContent(store)
    }
}

// MARK: - 悬浮控制层（记录层之外的兄弟节点）

@Composable
private fun BoxScope.AppOverlays(store: TuxingStore, backdrop: Backdrop?) {
    val inSubPage = store.selectedTab == Tab.TRAIN && store.trainStack.isNotEmpty()

    // 顶部悬浮栏 / 顶部胶囊
    when {
        inSubPage -> {
            val route = store.trainStack.lastOrNull()
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(top = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FloatingBackButton(onClick = { store.pop() }, backdrop = backdrop)
                    val title = when (route) {
                        is TrainRoute.Results -> "${route.from.name} → ${route.to.name}"
                        is TrainRoute.Detail -> route.result.train.code
                        is TrainRoute.Compare -> "调图对比"
                        is TrainRoute.CompareResults -> "对比结果"
                        null -> ""
                    }
                    FloatingTitleCapsule(backdrop, title, Modifier.weight(1f, fill = false))
                }
                if (route is TrainRoute.Results) {
                    ResultFilterStrip(store, backdrop)
                }
            }
        }
        store.selectedTab == Tab.TRAIN -> TopFloatingBar(backdrop, "车次", trailing = {
            LiquidGlassButton(
                backdrop = backdrop,
                onClick = { store.push(TrainRoute.Compare(store.from, store.to)) },
                tone = GlassTone.SELECTED,
                horizontalPadding = 13.dp,
                verticalPadding = 8.dp
            ) {
                GlyphIcon(Glyph.SWAP, Color.White, 13.dp)
                BasicText("调图对比", style = textStyle(Color.White, 12f, FontWeight.SemiBold), maxLines = 1)
            }
        })
        store.selectedTab == Tab.ROUTING -> TopFloatingBar(backdrop, "交路", trailing = {
            val code = store.routingInput.trim().uppercase()
            val fav = code.isNotEmpty() && store.routingFavorites.contains(code)
            LiquidGlassCircleButton(
                backdrop = backdrop,
                onClick = { if (code.isNotEmpty()) store.toggleRoutingFavorite(code) },
                modifier = Modifier.size(44.dp),
                tone = if (fav) GlassTone.SELECTED else GlassTone.NEUTRAL
            ) {
                GlyphIcon(if (fav) Glyph.STAR_FILL else Glyph.STAR, if (fav) Color.White else LocalPalette.current.textPrimary, 18.dp)
            }
        })
        store.selectedTab == Tab.PLAN -> TopFloatingBar(backdrop, "规划图", trailing = {
            LiquidGlassButton(
                backdrop = backdrop,
                onClick = { store.planAddTrigger += 1 },
                tone = GlassTone.PRIMARY,
                horizontalPadding = 13.dp,
                verticalPadding = 8.dp
            ) {
                GlyphIcon(Glyph.PLUS, Color.White, 13.dp)
                BasicText("添加图片", style = textStyle(Color.White, 12f, FontWeight.SemiBold), maxLines = 1)
            }
        })
        store.selectedTab == Tab.MAP -> MapSearchOverlay(store, backdrop)
        store.selectedTab == Tab.ABOUT -> TopFloatingBar(backdrop, "关于", trailing = null)
    }

    // 地图右侧悬浮缩放钮
    if (!inSubPage && store.selectedTab == Tab.MAP) {
        MapSideButtons(store, backdrop)
    }

    // 车次详情页底部悬浮操作胶囊「在地图查看」
    if (inSubPage) {
        val route = store.trainStack.lastOrNull()
        if (route is TrainRoute.Detail) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                contentAlignment = Alignment.CenterEnd
            ) {
                LiquidGlassButton(
                    backdrop = backdrop,
                    onClick = { store.showTrainOnMap(route.result.train.code) },
                    tone = GlassTone.PRIMARY,
                    horizontalPadding = 16.dp,
                    verticalPadding = 11.dp,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    GlyphIcon(Glyph.PIN, Color.White, 15.dp)
                    BasicText("在地图查看", style = textStyle(Color.White, 13f, FontWeight.SemiBold), maxLines = 1)
                }
            }
        }
    }

    // 底部悬浮液态玻璃导航栏（仅根页面显示）。
    if (!inSubPage) {
        BottomGlassNav(
            store = store,
            backdrop = backdrop,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp)
        )
    }
}

@Composable
private fun TopFloatingBar(
    backdrop: Backdrop?,
    title: String,
    trailing: (@Composable RowScope.() -> Unit)?
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        FloatingTitleCapsule(backdrop, title)
        Spacer(Modifier.weight(1f))
        if (trailing != null) trailing()
    }
}

@Composable
fun FloatingTitleCapsule(backdrop: Backdrop?, title: String, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    LiquidGlassSurface(
        backdrop = backdrop,
        modifier = modifier.height(44.dp),
        shape = RoundedCornerShape(50),
        tone = GlassTone.NEUTRAL,
        contentPadding = PaddingValues(horizontal = 18.dp),
        lensHeight = 10.dp,
        lensAmount = 14.dp
    ) {
        Box(Modifier.fillMaxHeight(), contentAlignment = Alignment.CenterStart) {
            BasicText(
                title,
                style = textStyle(p.textPrimary, 17f, FontWeight.Bold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun FloatingBackButton(onClick: () -> Unit, backdrop: Backdrop? = null) {
    val p = LocalPalette.current
    LiquidGlassCircleButton(
        backdrop = backdrop,
        onClick = onClick,
        modifier = Modifier.size(44.dp)
    ) {
        GlyphIcon(Glyph.BACK, p.textPrimary, 20.dp, strokeWidth = 2.dp)
    }
}

/// 车次结果页顶部悬浮玻璃筛选胶囊条（单个采样表面：内部横向滚动 9 个筛选胶囊）。
@Composable
private fun ResultFilterStrip(store: TuxingStore, backdrop: Backdrop?) {
    val p = LocalPalette.current
    val filters = remember { listOf("全部") + TrainType.filterPrefixes }
    LiquidGlassSurface(
        backdrop = backdrop,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .height(42.dp),
        shape = RoundedCornerShape(50),
        tone = GlassTone.NEUTRAL,
        contentPadding = PaddingValues(horizontal = 4.dp),
        lensHeight = 8.dp,
        lensAmount = 12.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            for (f in filters) {
                val selected = store.resultFilter == f
                val label = if (f == "全部") "全部" else "$f ${TrainType.nameFor(f + "1")}"
                val shape = RoundedCornerShape(50)
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .clip(shape)
                        .background(if (selected) p.blue.copy(alpha = 0.92f) else Color.Transparent)
                        .clickable { store.resultFilter = f }
                        .padding(horizontal = 11.dp),
                    contentAlignment = Alignment.Center
                ) {
                    BasicText(
                        label,
                        style = textStyle(if (selected) Color.White else p.textPrimary, 12f, FontWeight.SemiBold),
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun MapSearchOverlay(store: TuxingStore, backdrop: Backdrop?) {
    val p = LocalPalette.current
    LiquidGlassSurface(
        backdrop = backdrop,
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 14.dp, vertical = 6.dp)
            .height(46.dp),
        shape = RoundedCornerShape(50),
        tone = GlassTone.NEUTRAL,
        contentPadding = PaddingValues(horizontal = 14.dp),
        lensHeight = 10.dp,
        lensAmount = 14.dp
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GlyphIcon(Glyph.SEARCH, p.textSecondary, 16.dp)
            BasicTextField(
                value = store.mapSearchKeyword,
                onValueChange = { store.mapSearchKeyword = it },
                modifier = Modifier.weight(1f),
                textStyle = textStyle(p.textPrimary, 15f),
                cursorBrush = SolidColor(p.blue),
                singleLine = true,
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (store.mapSearchKeyword.isEmpty()) {
                            BasicText("搜索站名 / 电报码", style = textStyle(p.textMuted, 15f), maxLines = 1)
                        }
                        inner()
                    }
                }
            )
            if (store.mapSearchKeyword.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(50))
                        .clickable { store.mapSearchKeyword = "" },
                    contentAlignment = Alignment.Center
                ) {
                    GlyphIcon(Glyph.CLOSE, p.textSecondary, 13.dp)
                }
            }
        }
    }
}

@Composable
private fun BoxScope.MapSideButtons(store: TuxingStore, backdrop: Backdrop?) {
    val p = LocalPalette.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .padding(end = 12.dp, bottom = 104.dp),
        contentAlignment = Alignment.CenterEnd
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            // 单次采样的纵向缩放胶囊：上半放大 / 下半缩小
            LiquidGlassSurface(
                backdrop = backdrop,
                modifier = Modifier.width(44.dp).height(88.dp),
                shape = RoundedCornerShape(22.dp),
                tone = GlassTone.NEUTRAL,
                lensHeight = 10.dp,
                lensAmount = 14.dp,
                pressScale = 1f
            ) {
                Column(Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .clickable(role = Role.Button) {
                                store.mapZoom = (store.mapZoom * 1.6f).coerceIn(1f, 48f)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        GlyphIcon(Glyph.PLUS, p.textPrimary, 17.dp, strokeWidth = 1.8.dp)
                    }
                    Box(Modifier.fillMaxWidth().height(0.7.dp).padding(horizontal = 10.dp).background(p.separator.copy(alpha = 0.5f)))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .clickable(role = Role.Button) {
                                store.mapZoom = (store.mapZoom / 1.6f).coerceIn(1f, 48f)
                                if (store.mapZoom <= 1.001f) {
                                    store.mapOffX = 0f; store.mapOffY = 0f
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        GlyphIcon(Glyph.MINUS, p.textPrimary, 17.dp, strokeWidth = 1.8.dp)
                    }
                }
            }
            LiquidGlassCircleButton(
                backdrop = backdrop,
                onClick = {
                    store.mapZoom = 1f
                    store.mapOffX = 0f
                    store.mapOffY = 0f
                    store.mapHighlightCode = null
                    store.mapSelectedStation = null
                },
                modifier = Modifier.size(44.dp)
            ) {
                GlyphIcon(Glyph.RESET, p.textPrimary, 18.dp)
            }
        }
    }
}

// MARK: - 底部悬浮液态玻璃导航栏（5 Tab）

/**
 * 底部悬浮液态玻璃导航栏（全应用悬浮控制层里最大的采样容器）：
 * - 外层胶囊只做 **1 次** 轻量固定折射：vibrancy + blur(6dp) + lens(8dp, 12dp, 单次采样) + 高光 + 双层细描边；
 *   半径是固定常量，按压/拖动途中不改任何 RenderEffect 参数，避免逐帧重建模糊核 / AGSL shader；
 * - 选中指示器是 **零采样** 轻玻璃高光胶囊（半透明蓝 / 白渐变 + 顶部高光细描边 + 轻投影），
 *   只走 graphicsLayer 的 translationX / scaleX / scaleY 硬件图层合成，滑动不产生任何采样开销；
 * - 支持在底栏上水平拖动跟手移动指示器，松手按位置 + 速度投影吸附到最近 tab。
 *
 * ⚠️ 层级红线：底栏整体位于内容层 `layerBackdrop` 记录层**之外**（兄弟节点）；内容层子树内没有任何 drawBackdrop，
 * 不会出现「记录层采样自身」的循环（该循环是 StationScreen-Android v1.0.0 冷启动 SIGSEGV 的根因）。
 */
@Composable
fun BottomGlassNav(store: TuxingStore, backdrop: Backdrop?, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val tabs = remember { Tab.entries.toList() }
    val lastIndex = (tabs.size - 1).toFloat()

    val indicator = remember {
        Animatable(store.selectedTab.ordinal.toFloat().coerceIn(0f, lastIndex))
    }
    val press = remember { Animatable(0f) }
    var isDragging by remember { mutableStateOf(false) }
    var dragVelocity by remember { mutableFloatStateOf(0f) }

    val indicatorSpring = remember {
        spring<Float>(dampingRatio = 0.88f, stiffness = 620f, visibilityThreshold = 0.002f)
    }
    val pressSpring = remember {
        spring<Float>(dampingRatio = 0.70f, stiffness = 640f, visibilityThreshold = 0.001f)
    }

    LaunchedEffect(store.selectedTab) {
        val target = store.selectedTab.ordinal.toFloat().coerceIn(0f, lastIndex)
        if (!isDragging && indicator.targetValue != target) {
            indicator.animateTo(target, indicatorSpring)
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .widthIn(max = 460.dp)
            .fillMaxWidth()
            .height(64.dp)
    ) {
        val tabWidth = ((maxWidth - 8.dp) / tabs.size).coerceAtLeast(1.dp)
        val tabWidthPx = with(density) { tabWidth.toPx() }.coerceAtLeast(1f)

        LiquidGlassSurface(
            backdrop = backdrop,
            modifier = Modifier.fillMaxSize(),
            shape = RoundedCornerShape(50),
            tone = GlassTone.NEUTRAL,
            contentPadding = PaddingValues(4.dp),
            pressScale = 1f,
            boost = { press.value },
            lensHeight = 8.dp,
            lensAmount = 12.dp,
            blurRadius = 6.dp
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(tabWidthPx, tabs.size) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val startX = down.position.x
                            var dragging = false
                            var lastX = startX
                            var lastUptime = down.uptimeMillis
                            dragVelocity = 0f
                            scope.launch { press.animateTo(1f, pressSpring) }
                            try {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed) break
                                    val dx = change.position.x - lastX
                                    val dt = change.uptimeMillis - lastUptime
                                    lastX = change.position.x
                                    lastUptime = change.uptimeMillis
                                    if (!dragging && abs(change.position.x - startX) > viewConfiguration.touchSlop) {
                                        dragging = true
                                        isDragging = true
                                    }
                                    if (dragging) {
                                        change.consume()
                                        val next = (indicator.value + dx / tabWidthPx).coerceIn(0f, lastIndex)
                                        scope.launch(start = CoroutineStart.UNDISPATCHED) { indicator.snapTo(next) }
                                        if (dt > 0L) {
                                            val rawVelocity = (dx / dt) * 1000f / tabWidthPx
                                            if (rawVelocity.isFinite()) {
                                                dragVelocity += (rawVelocity - dragVelocity) * 0.45f
                                            } else {
                                                dragVelocity = 0f
                                            }
                                        }
                                    }
                                }
                            } finally {
                                val releaseVelocity = dragVelocity
                                dragVelocity = 0f
                                scope.launch { press.animateTo(0f, pressSpring) }
                                if (dragging) {
                                    val projected = indicator.value + (releaseVelocity * 0.04f).coerceIn(-0.30f, 0.30f)
                                    val target = projected.roundToInt().coerceIn(0, tabs.size - 1)
                                    val targetTab = tabs[target]
                                    isDragging = false
                                    scope.launch {
                                        indicator.animateTo(
                                            targetValue = target.toFloat(),
                                            animationSpec = indicatorSpring,
                                            initialVelocity = (releaseVelocity * 0.45f).coerceIn(-10f, 10f)
                                        )
                                    }
                                    if (targetTab != store.selectedTab) {
                                        store.switchTab(targetTab)
                                    }
                                }
                            }
                        }
                    }
            ) {
                NavIndicator(
                    width = tabWidth,
                    indicator = indicator,
                    press = press,
                    isDragging = { isDragging },
                    dragVelocity = { dragVelocity },
                    modifier = Modifier.fillMaxHeight()
                )
                Row(modifier = Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    for (tab in tabs) {
                        NavTab(store, tab, Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/// 零采样滑动指示器：纯半透明蓝 / 白渐变胶囊 + 顶部高光细描边 + 轻投影。
/// 只用 graphicsLayer 的 translationX / scaleX / scaleY 做硬件合成动画，不对 backdrop 做任何 blur / lens 采样。
@Composable
private fun NavIndicator(
    width: androidx.compose.ui.unit.Dp,
    indicator: Animatable<Float, *>,
    press: Animatable<Float, *>,
    isDragging: () -> Boolean,
    dragVelocity: () -> Float,
    modifier: Modifier = Modifier
) {
    val p = LocalPalette.current
    val density = LocalDensity.current
    val widthPx = with(density) { width.toPx() }.coerceAtLeast(1f)
    val shape = RoundedCornerShape(50)
    val dark = p.isDark

    val fillBrush = remember(dark, p.blue) {
        if (dark) {
            Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.14f),
                    p.blue.copy(alpha = 0.30f)
                )
            )
        } else {
            Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.86f),
                    p.blue.copy(alpha = 0.28f)
                )
            )
        }
    }
    val rimBrush = remember(dark, p.blue) {
        Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = if (dark) 0.46f else 0.95f),
                p.blue.copy(alpha = if (dark) 0.42f else 0.55f)
            )
        )
    }

    val layerBlock: GraphicsLayerScope.() -> Unit = {
        val value = indicator.value
        translationX = (if (value.isFinite()) value.coerceIn(0f, 1f) else 0f) * widthPx
        val progress = sanitizeProgress(press.value)
        val rawVelocity = if (isDragging()) dragVelocity() else indicator.velocity
        val v = if (rawVelocity.isFinite()) (rawVelocity / 14f).coerceIn(-1f, 1f) else 0f
        val stretch = (v * 0.12f).coerceIn(-0.05f, 0.05f)
        val squash = (v * 0.18f).coerceIn(-0.04f, 0.04f)
        val base = 1f + 0.03f * progress
        transformOrigin = TransformOrigin(0.5f, 0.5f)
        scaleX = base * (1f + stretch)
        scaleY = base * (1f - squash)
    }

    Box(
        modifier = modifier
            .width(width)
            .graphicsLayer(layerBlock)
            .shadow(
                elevation = 5.dp,
                shape = shape,
                clip = false,
                ambientColor = if (dark) Color.Black else p.shadow,
                spotColor = if (dark) Color.Black else p.shadow
            )
            .clip(shape)
            .drawBehind {
                drawRect(fillBrush)
                val progress = sanitizeProgress(press.value)
                val overlay = (if (dark) 0.07f else 0.18f) * progress
                if (overlay > 0.001f) drawRect(Color.White.copy(alpha = overlay))
                strokeGlassShape(shape = shape, brush = rimBrush, width = 1.1.dp.toPx())
                strokeGlassShape(
                    shape = shape,
                    brush = SolidColor(Color.White.copy(alpha = if (dark) 0.10f else 0.55f)),
                    width = 0.6.dp.toPx(),
                    inset = 1.6.dp.toPx()
                )
            }
    )
}

@Composable
private fun RowScope.NavTab(store: TuxingStore, tab: Tab, modifier: Modifier) {
    val p = LocalPalette.current
    val selected = store.selectedTab == tab
    val interaction = remember { MutableInteractionSource() }
    val tabPressScale = rememberPressScale(interaction, pressedScale = 0.92f)
    val active by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.80f, stiffness = 480f),
        label = "navTabActive"
    )
    val tint = androidx.compose.animation.animateColorAsState(
        targetValue = if (selected) p.blue else p.textSecondary,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 420f),
        label = "navTabTint"
    )
    val shape = RoundedCornerShape(50)
    Column(
        modifier = modifier
            .fillMaxHeight()
            .graphicsLayer {
                val press = tabPressScale.value
                val a = active
                val s = press * (0.97f + 0.03f * a)
                val safe = if (s.isFinite()) s else 1f
                scaleX = safe
                scaleY = safe
            }
            .clip(shape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Tab,
                onClick = { store.switchTab(tab) }
            )
            .padding(vertical = 6.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        GlyphIcon(glyph = tab.glyph, tint = tint.value, iconSize = 20.dp)
        Spacer(Modifier.height(2.dp))
        BasicText(
            text = tab.title,
            style = textStyle(tint.value, if (tab.title.length >= 3) 9.5f else 10.5f, FontWeight.SemiBold),
            maxLines = 1
        )
    }
}
