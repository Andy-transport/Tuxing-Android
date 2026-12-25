package com.andytransport.tuxing

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.BackdropEffectScope
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.highlight.HighlightStyle
import com.kyant.backdrop.shadow.Shadow

/// 自适应液态玻璃色调（深色系统蓝 / 浅色系统蓝）。
enum class GlassTone(val tintOpacity: Float) {
    /// 未选中 / 普通按钮：无色玻璃。
    NEUTRAL(0f),

    /// 选中 / 强调：蓝色染色玻璃。
    SELECTED(0.30f),

    /// 主要操作（查询 / 开始对比）：更明显的蓝色染色玻璃。
    PRIMARY(0.44f)
}

/// Android 13+（API 33）启用真实 AGSL 折射 / 高光 / 模糊；API 26–32 自动降级为半透明磨砂 + 细描边。
fun isLiquidGlassSupported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

/// 本次进程是否允许启用 Backdrop 实时采样：
/// - 仅 Android 13+（API 33）启用（blur 需要 API 31 的 RenderEffect，lens 需要 API 33 的 AGSL RuntimeShader）。
/// - 上次运行发生过未捕获崩溃（[CrashGuard.safeMode]）时自动关闭，退回磨砂材质，优先保证能启动。
fun canSampleBackdrop(): Boolean = isLiquidGlassSupported() && !CrashGuard.safeMode

/// 安全正值：把 dp 值换算成 px 并夹在 [minDp, maxDp]，任何 NaN / Infinity 都回退到 fallbackDp。
/// 用于 AGSL `lens()` 折射高度 / 幅度，避免把 NaN 传入 shader。
internal fun safeDpPx(
    dp: Float,
    density: Density,
    fallbackDp: Float = dp,
    minDp: Float = 0.5f,
    maxDp: Float = 48f
): Float {
    val minPx = with(density) { minDp.dp.toPx() }
    val maxPx = with(density) { maxDp.dp.toPx() }
    val raw = with(density) { dp.dp.toPx() }
    if (raw.isFinite()) return raw.coerceIn(minPx, maxPx)
    val fallback = with(density) { fallbackDp.dp.toPx() }
    return if (fallback.isFinite()) fallback.coerceIn(minPx, maxPx) else minPx
}

/// 把任意浮点进度清洗成 0..1，NaN / Infinity 记 0。
internal fun sanitizeProgress(value: Float): Float =
    if (value.isFinite()) value.coerceIn(0f, 1f) else 0f

/// 合并内部按压缩放进度与外部传入的按压/拖动进度（取较大者），清洗到 0..1。
private fun combinedPress(interactionProgress: Float, boost: Float): Float =
    maxOf(sanitizeProgress(interactionProgress), sanitizeProgress(boost))

/// 按形状描边（支持任意 Shape 的 Rounded / Generic / Rectangle 轮廓）。
internal fun DrawScope.strokeGlassShape(
    shape: Shape,
    brush: Brush,
    width: Float,
    inset: Float = 0f
) {
    val w = size.width - inset * 2
    val h = size.height - inset * 2
    if (w <= 0f || h <= 0f) return
    val outline = shape.createOutline(Size(w, h), layoutDirection, this)
    translate(inset, inset) {
        when (outline) {
            is Outline.Rounded -> {
                val rr = outline.roundRect
                drawRoundRect(
                    brush = brush,
                    topLeft = androidx.compose.ui.geometry.Offset(rr.left, rr.top),
                    size = Size(w, h),
                    cornerRadius = rr.topLeftCornerRadius,
                    style = Stroke(width = width)
                )
            }
            is Outline.Generic -> drawPath(outline.path, brush, style = Stroke(width = width))
            is Outline.Rectangle -> drawRect(
                brush = brush,
                topLeft = outline.rect.topLeft,
                size = outline.rect.size,
                style = Stroke(width = width)
            )
        }
    }
}

/// 弹性按压缩放（按下略缩、松手带回弹）。
/// 返回 State：调用方应在 `graphicsLayer` 中读取，避免按压弹簧动画逐帧驱动重组。
@Composable
fun rememberPressScale(interactionSource: MutableInteractionSource, pressedScale: Float = 0.96f): State<Float> {
    val pressed by interactionSource.collectIsPressedAsState()
    return animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 620f),
        label = "glassPressScale"
    )
}

/// 按压进度 0..1（弹簧动画），返回 State 以便只在绘制阶段读取、不触发逐帧重组。
@Composable
private fun rememberPressProgress(interactionSource: MutableInteractionSource): State<Float> {
    val pressed by interactionSource.collectIsPressedAsState()
    return animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 520f),
        label = "glassPressProgress"
    )
}

/**
 * 磨砂玻璃表面（不采样 backdrop）：半透明磨砂底 + 渐变描边 + 弹性按压形变。
 * 不做任何 Backdrop 采样，因此可以安全地放在 `Modifier.layerBackdrop(...)` 记录层内部
 * （内容层里的所有普通控件都用它）。
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(14.dp),
    tone: GlassTone = GlassTone.NEUTRAL,
    onClick: (() -> Unit)? = null,
    role: Role = Role.Button,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    content: @Composable BoxScope.() -> Unit
) {
    GlassSurfaceImpl(
        backdrop = null,
        modifier = modifier,
        shape = shape,
        tone = tone,
        onClick = onClick,
        role = role,
        contentPadding = contentPadding,
        pressScale = 0.96f,
        boost = { 0f },
        lensHeight = 14.dp,
        lensAmount = 20.dp,
        blurRadius = 6.dp,
        content = content
    )
}

/**
 * 液态玻璃表面（仅用于内容记录层**之外**的悬浮控制层，例如底部悬浮导航栏、
 * 顶部/侧边悬浮玻璃按钮、悬浮操作胶囊）：
 * - Android 13+ 且未处于安全模式：通过 `drawBackdrop` 采样兄弟层 `layerBackdrop`，
 *   叠加 vibrancy + blur + 单次折射采样（chromaticAberration = false）+ 高光 + 投影 + 双层细描边；
 * - 其他情况：自动降级为磨砂材质。
 *
 * 性能约定：`blur` / `lens` 半径固定不变（不随按压/拖动逐帧修改），effects lambda 不读取任何动画状态，
 * 因此 Backdrop 的 RenderEffect 只建一次，不会在动画期间逐帧重建模糊核与 AGSL shader。
 * 按压反馈由绘制阶段的轻量白膜 + 按压缩放承担。
 *
 * ⚠️ 严禁把任何使用 `drawBackdrop` 的节点放进它采样的 `Modifier.layerBackdrop(backdrop)` 子树里：
 * 记录层会采样正在录制的自身图层，形成循环引用并在 RenderThread 触发 SIGSEGV native 崩溃。
 */
@Composable
fun LiquidGlassSurface(
    backdrop: Backdrop?,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(14.dp),
    tone: GlassTone = GlassTone.NEUTRAL,
    onClick: (() -> Unit)? = null,
    role: Role = Role.Button,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    pressScale: Float = 0.96f,
    boost: () -> Float = { 0f },
    lensHeight: Dp = 14.dp,
    lensAmount: Dp = 20.dp,
    blurRadius: Dp = 6.dp,
    content: @Composable BoxScope.() -> Unit
) {
    GlassSurfaceImpl(
        backdrop = backdrop,
        modifier = modifier,
        shape = shape,
        tone = tone,
        onClick = onClick,
        role = role,
        contentPadding = contentPadding,
        pressScale = pressScale,
        boost = boost,
        lensHeight = lensHeight,
        lensAmount = lensAmount,
        blurRadius = blurRadius,
        content = content
    )
}

@Composable
private fun GlassSurfaceImpl(
    backdrop: Backdrop?,
    modifier: Modifier,
    shape: Shape,
    tone: GlassTone,
    onClick: (() -> Unit)?,
    role: Role,
    contentPadding: PaddingValues,
    pressScale: Float,
    boost: () -> Float,
    lensHeight: Dp,
    lensAmount: Dp,
    blurRadius: Dp,
    content: @Composable BoxScope.() -> Unit
) {
    val palette = LocalPalette.current
    val interactionSource = remember { MutableInteractionSource() }
    val scaleState = rememberPressScale(interactionSource, pressScale)
    val pressProgress = rememberPressProgress(interactionSource)
    val clickableModifier = if (onClick != null) {
        Modifier.clickable(
            interactionSource = interactionSource,
            indication = null,
            role = role,
            onClick = onClick
        )
    } else {
        Modifier
    }

    // 色调 / 描边 / 表面颜色平滑过渡：保持 State 形态，只在绘制阶段读取，避免颜色动画逐帧重组整个表面。
    val dark = palette.isDark
    val colorSpec = spring<Color>(dampingRatio = 0.82f, stiffness = 300f)
    val surfaceColor = animateColorAsState(
        targetValue = palette.glassSurface,
        animationSpec = colorSpec,
        label = "glassSurfaceColor"
    )
    val tintColor = animateColorAsState(
        targetValue = palette.blue.copy(alpha = if (dark) tone.tintOpacity * 0.62f else tone.tintOpacity * 0.50f),
        animationSpec = colorSpec,
        label = "glassTintColor"
    )
    val fallbackColor = animateColorAsState(
        targetValue = if (tone.tintOpacity > 0f) {
            lerp(palette.fallbackGlass, palette.blue.copy(alpha = 0.45f), tone.tintOpacity * 0.55f)
        } else {
            palette.fallbackGlass
        },
        animationSpec = colorSpec,
        label = "glassFallbackColor"
    )
    val borderTop = animateColorAsState(
        targetValue = Color.White.copy(alpha = if (dark) 0.30f else 0.85f),
        animationSpec = colorSpec,
        label = "glassBorderTop"
    )
    val borderBlue = animateColorAsState(
        targetValue = palette.blue.copy(alpha = if (tone == GlassTone.NEUTRAL) 0.42f else 0.80f),
        animationSpec = colorSpec,
        label = "glassBorderBlue"
    )

    // 按压缩放只写图层属性（不读组合态），弹簧动画全程零重组。
    val base = modifier.graphicsLayer {
        val s = scaleState.value
        scaleX = if (s.isFinite()) s else 1f
        scaleY = if (s.isFinite()) s else 1f
    }

    if (backdrop != null && canSampleBackdrop()) {
        val density = LocalDensity.current
        // 固定折射 / 模糊常量：整个表面生命周期内只算一次（按尺寸密度 remember），
        // 不随按压、拖动逐帧改变 → Backdrop 不会逐帧重建 RenderEffect / 模糊核 / AGSL uniform。
        val blurPx = remember(blurRadius, density) {
            safeDpPx(blurRadius.value, density, fallbackDp = blurRadius.value, maxDp = 32f)
        }
        val lensHPx = remember(lensHeight, density) {
            safeDpPx(lensHeight.value, density, fallbackDp = lensHeight.value, maxDp = 40f)
        }
        val lensAPx = remember(lensAmount, density) {
            safeDpPx(lensAmount.value, density, fallbackDp = lensAmount.value, maxDp = 48f)
        }

        // 所有 lambda 都 remember 下来且只捕获稳定引用 → drawBackdrop 的 ModifierNodeElement 比较相等，
        // 不会在重组时触发 invalidateDrawCache() → updateEffects() 的 RenderEffect 重建。
        val shapeBlock = remember(shape) { { shape } }
        val effectsBlock: BackdropEffectScope.() -> Unit = remember(blurPx, lensHPx, lensAPx) {
            {
                vibrancy()
                blur(blurPx)
                // 单次折射采样（chromaticAberration = false）：视觉通透，像素成本低。
                lens(lensHPx, lensAPx, chromaticAberration = false)
            }
        }
        val highlightBlock = remember {
            { Highlight.Default.copy(alpha = 0.62f, style = HighlightStyle.Default(angle = 45f, falloff = 1f)) }
        }
        val shadowBlock = remember(dark) {
            { Shadow(radius = 12.dp, alpha = if (dark) 0.45f else 0.16f) }
        }
        val drawSurfaceBlock: DrawScope.() -> Unit = remember(
            dark, surfaceColor, tintColor, pressProgress, boost
        ) {
            {
                val progress = combinedPress(pressProgress.value, boost())
                drawRect(surfaceColor.value)
                val tint = tintColor.value
                if (tint.alpha > 0.001f) drawRect(tint)
                val overlay = (if (dark) 0.08f else 0.22f) * progress
                if (overlay > 0.001f) drawRect(Color.White.copy(alpha = overlay))
            }
        }
        val doubleBorderBlock: DrawScope.() -> Unit = remember(dark, shape) {
            {
                strokeGlassShape(
                    shape = shape,
                    brush = Brush.linearGradient(
                        listOf(
                            Color.White.copy(alpha = if (dark) 0.34f else 0.85f),
                            Color.White.copy(alpha = if (dark) 0.04f else 0.22f)
                        )
                    ),
                    width = 1.1.dp.toPx()
                )
                strokeGlassShape(
                    shape = shape,
                    brush = SolidColor(Color.White.copy(alpha = if (dark) 0.10f else 0.40f)),
                    width = 0.7.dp.toPx(),
                    inset = 2.4.dp.toPx()
                )
            }
        }
        Box(
            base
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = shapeBlock,
                    effects = effectsBlock,
                    highlight = highlightBlock,
                    shadow = shadowBlock,
                    onDrawSurface = drawSurfaceBlock,
                    onDrawFront = doubleBorderBlock
                )
                .then(clickableModifier)
                .padding(contentPadding),
            content = content
        )
    } else {
        // 降级磨砂材质：同样只在绘制阶段读颜色状态，颜色过渡零重组。
        val fallbackDraw: DrawScope.() -> Unit = remember(
            dark, shape, fallbackColor, borderTop, borderBlue, pressProgress, boost
        ) {
            {
                val progress = combinedPress(pressProgress.value, boost())
                drawRect(fallbackColor.value)
                val overlay = (if (dark) 0.07f else 0.20f) * progress
                if (overlay > 0.001f) drawRect(Color.White.copy(alpha = overlay))
                val brush = Brush.linearGradient(listOf(borderTop.value, borderBlue.value))
                strokeGlassShape(shape = shape, brush = brush, width = 1.2.dp.toPx())
            }
        }
        Box(
            base
                .clip(shape)
                .drawBehind(fallbackDraw)
                .then(clickableModifier)
                .padding(contentPadding),
            content = content
        )
    }
}

/// 胶囊 / 圆形 / 圆角磨砂按钮：内容为一枚横向排列的 Row（不采样 backdrop，内容层内安全）。
@Composable
fun GlassButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(50),
    tone: GlassTone = GlassTone.NEUTRAL,
    horizontalPadding: Dp = 11.dp,
    verticalPadding: Dp = 7.dp,
    rowModifier: Modifier = Modifier,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.spacedBy(4.dp),
    content: @Composable RowScope.() -> Unit
) {
    GlassSurface(
        modifier = modifier,
        shape = shape,
        tone = tone,
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = horizontalPadding, vertical = verticalPadding)
    ) {
        Row(
            modifier = rowModifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = horizontalArrangement,
            content = content
        )
    }
}

/// 液态玻璃胶囊按钮（仅限记录层之外的悬浮控制层使用）。
@Composable
fun LiquidGlassButton(
    backdrop: Backdrop?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(50),
    tone: GlassTone = GlassTone.NEUTRAL,
    horizontalPadding: Dp = 11.dp,
    verticalPadding: Dp = 7.dp,
    rowModifier: Modifier = Modifier,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.spacedBy(4.dp),
    pressScale: Float = 0.96f,
    content: @Composable RowScope.() -> Unit
) {
    LiquidGlassSurface(
        backdrop = backdrop,
        modifier = modifier,
        shape = shape,
        tone = tone,
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = horizontalPadding, vertical = verticalPadding),
        pressScale = pressScale
    ) {
        Row(
            modifier = rowModifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = horizontalArrangement,
            content = content
        )
    }
}

/// 液态玻璃圆形按钮（悬浮返回钮、缩放钮等）。尺寸由调用方 modifier 的 `size(...)` 指定。
@Composable
fun LiquidGlassCircleButton(
    backdrop: Backdrop?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tone: GlassTone = GlassTone.NEUTRAL,
    content: @Composable BoxScope.() -> Unit
) {
    LiquidGlassSurface(
        backdrop = backdrop,
        modifier = modifier,
        shape = RoundedCornerShape(50),
        tone = tone,
        onClick = onClick,
        pressScale = 0.92f,
        lensHeight = 10.dp,
        lensAmount = 14.dp,
        content = {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center, content = content)
        }
    )
}
