package com.andytransport.tuxing

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.sin

// MARK: - 文本样式辅助

fun textStyle(
    color: Color,
    size: Float,
    weight: FontWeight = FontWeight.Normal,
    mono: Boolean = false,
    letterSpacing: Float = 0f,
    textAlign: TextAlign? = null,
    lineHeight: Float? = null
): TextStyle = TextStyle(
    color = color,
    fontSize = size.sp,
    fontWeight = weight,
    fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
    letterSpacing = letterSpacing.sp,
    textAlign = textAlign ?: TextAlign.Start,
    lineHeight = lineHeight?.sp ?: TextUnit.Unspecified
)

// MARK: - 图标（Canvas 手绘，无第三方图标库）

enum class Glyph {
    BACK, CHEVRON_RIGHT, CLOSE, SEARCH, SWAP, STAR, STAR_FILL, ARROW_RIGHT, PLUS, MINUS, RESET,
    TRAIN, BRANCH, IMAGE, MAP, INFO, REFRESH, CHECK, PIN
}

@Composable
fun GlyphIcon(
    glyph: Glyph,
    tint: Color,
    iconSize: Dp = 16.dp,
    modifier: Modifier = Modifier,
    strokeWidth: Dp = 1.6.dp
) {
    Canvas(modifier.size(iconSize)) {
        val w = size.width
        val sw = strokeWidth.toPx()
        val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun p(x: Float, y: Float) = Offset(x * w, y * w)
        when (glyph) {
            Glyph.BACK -> {
                drawLine(tint, p(0.62f, 0.2f), p(0.32f, 0.5f), sw, StrokeCap.Round)
                drawLine(tint, p(0.32f, 0.5f), p(0.62f, 0.8f), sw, StrokeCap.Round)
            }
            Glyph.CHEVRON_RIGHT -> {
                drawLine(tint, p(0.38f, 0.2f), p(0.68f, 0.5f), sw, StrokeCap.Round)
                drawLine(tint, p(0.68f, 0.5f), p(0.38f, 0.8f), sw, StrokeCap.Round)
            }
            Glyph.CLOSE -> {
                drawLine(tint, p(0.26f, 0.26f), p(0.74f, 0.74f), sw, StrokeCap.Round)
                drawLine(tint, p(0.74f, 0.26f), p(0.26f, 0.74f), sw, StrokeCap.Round)
            }
            Glyph.SEARCH -> {
                drawCircle(tint, radius = w * 0.26f, center = p(0.42f, 0.42f), style = stroke)
                drawLine(tint, p(0.61f, 0.61f), p(0.86f, 0.86f), sw, StrokeCap.Round)
            }
            Glyph.SWAP -> {
                drawLine(tint, p(0.16f, 0.36f), p(0.82f, 0.36f), sw, StrokeCap.Round)
                drawLine(tint, p(0.82f, 0.36f), p(0.62f, 0.18f), sw, StrokeCap.Round)
                drawLine(tint, p(0.84f, 0.64f), p(0.18f, 0.64f), sw, StrokeCap.Round)
                drawLine(tint, p(0.18f, 0.64f), p(0.38f, 0.82f), sw, StrokeCap.Round)
            }
            Glyph.STAR, Glyph.STAR_FILL -> {
                val path = Path()
                val cx = 0.5f * w
                val cy = 0.52f * w
                val outer = w * 0.42f
                val inner = w * 0.19f
                for (i in 0 until 10) {
                    val r = if (i % 2 == 0) outer else inner
                    val a = Math.toRadians(-90.0 + i * 36.0)
                    val x = cx + (r * cos(a)).toFloat()
                    val y = cy + (r * sin(a)).toFloat()
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
                if (glyph == Glyph.STAR_FILL) drawPath(path, tint)
                else drawPath(path, tint, style = stroke)
            }
            Glyph.ARROW_RIGHT -> {
                drawLine(tint, p(0.14f, 0.5f), p(0.84f, 0.5f), sw, StrokeCap.Round)
                drawLine(tint, p(0.84f, 0.5f), p(0.62f, 0.3f), sw, StrokeCap.Round)
                drawLine(tint, p(0.84f, 0.5f), p(0.62f, 0.7f), sw, StrokeCap.Round)
            }
            Glyph.PLUS -> {
                drawLine(tint, p(0.5f, 0.2f), p(0.5f, 0.8f), sw, StrokeCap.Round)
                drawLine(tint, p(0.2f, 0.5f), p(0.8f, 0.5f), sw, StrokeCap.Round)
            }
            Glyph.MINUS -> {
                drawLine(tint, p(0.2f, 0.5f), p(0.8f, 0.5f), sw, StrokeCap.Round)
            }
            Glyph.RESET -> {
                // 四角取景框 + 中心点：恢复全国视图
                val a = 0.16f; val b = 0.34f; val c = 0.84f; val d = 0.66f
                drawLine(tint, p(a, b), p(a, a), sw, StrokeCap.Round)
                drawLine(tint, p(a, a), p(b, a), sw, StrokeCap.Round)
                drawLine(tint, p(d, a), p(c, a), sw, StrokeCap.Round)
                drawLine(tint, p(c, a), p(c, b), sw, StrokeCap.Round)
                drawLine(tint, p(a, d), p(a, c), sw, StrokeCap.Round)
                drawLine(tint, p(a, c), p(b, c), sw, StrokeCap.Round)
                drawLine(tint, p(d, c), p(c, c), sw, StrokeCap.Round)
                drawLine(tint, p(c, c), p(c, d), sw, StrokeCap.Round)
                drawCircle(tint, radius = w * 0.06f, center = p(0.5f, 0.5f))
            }
            Glyph.TRAIN -> {
                drawRoundRect(
                    color = tint,
                    topLeft = p(0.22f, 0.12f),
                    size = Size(w * 0.56f, w * 0.62f),
                    cornerRadius = CornerRadius(w * 0.12f, w * 0.12f),
                    style = stroke
                )
                drawRoundRect(
                    color = tint,
                    topLeft = p(0.31f, 0.22f),
                    size = Size(w * 0.38f, w * 0.22f),
                    cornerRadius = CornerRadius(w * 0.04f, w * 0.04f),
                    style = Stroke(width = sw * 0.85f)
                )
                drawCircle(tint, radius = w * 0.045f, center = p(0.36f, 0.6f))
                drawCircle(tint, radius = w * 0.045f, center = p(0.64f, 0.6f))
                drawLine(tint, p(0.34f, 0.74f), p(0.22f, 0.9f), sw, StrokeCap.Round)
                drawLine(tint, p(0.66f, 0.74f), p(0.78f, 0.9f), sw, StrokeCap.Round)
            }
            Glyph.BRANCH -> {
                drawLine(tint, p(0.22f, 0.18f), p(0.22f, 0.82f), sw, StrokeCap.Round)
                drawLine(tint, p(0.22f, 0.42f), p(0.56f, 0.42f), sw, StrokeCap.Round)
                drawLine(tint, p(0.56f, 0.42f), p(0.78f, 0.22f), sw, StrokeCap.Round)
                drawCircle(tint, radius = w * 0.07f, center = p(0.22f, 0.18f))
                drawCircle(tint, radius = w * 0.07f, center = p(0.22f, 0.82f))
                drawCircle(tint, radius = w * 0.07f, center = p(0.8f, 0.2f))
            }
            Glyph.IMAGE -> {
                drawRoundRect(
                    color = tint,
                    topLeft = p(0.12f, 0.18f),
                    size = Size(w * 0.76f, w * 0.64f),
                    cornerRadius = CornerRadius(w * 0.1f, w * 0.1f),
                    style = stroke
                )
                drawCircle(tint, radius = w * 0.06f, center = p(0.34f, 0.38f))
                val m = Path().apply {
                    moveTo(p(0.18f, 0.76f).x, p(0.18f, 0.76f).y)
                    lineTo(p(0.42f, 0.52f).x, p(0.42f, 0.52f).y)
                    lineTo(p(0.58f, 0.66f).x, p(0.58f, 0.66f).y)
                    lineTo(p(0.68f, 0.56f).x, p(0.68f, 0.56f).y)
                    lineTo(p(0.84f, 0.74f).x, p(0.84f, 0.74f).y)
                }
                drawPath(m, tint, style = stroke)
            }
            Glyph.MAP -> {
                val path = Path().apply {
                    moveTo(p(0.12f, 0.24f).x, p(0.12f, 0.24f).y)
                    lineTo(p(0.38f, 0.14f).x, p(0.38f, 0.14f).y)
                    lineTo(p(0.62f, 0.24f).x, p(0.62f, 0.24f).y)
                    lineTo(p(0.88f, 0.14f).x, p(0.88f, 0.14f).y)
                    lineTo(p(0.88f, 0.76f).x, p(0.88f, 0.76f).y)
                    lineTo(p(0.62f, 0.86f).x, p(0.62f, 0.86f).y)
                    lineTo(p(0.38f, 0.76f).x, p(0.38f, 0.76f).y)
                    lineTo(p(0.12f, 0.86f).x, p(0.12f, 0.86f).y)
                    close()
                }
                drawPath(path, tint, style = stroke)
                drawLine(tint, p(0.38f, 0.14f), p(0.38f, 0.76f), sw * 0.85f, StrokeCap.Round)
                drawLine(tint, p(0.62f, 0.24f), p(0.62f, 0.86f), sw * 0.85f, StrokeCap.Round)
            }
            Glyph.INFO -> {
                drawCircle(tint, radius = w * 0.38f, center = p(0.5f, 0.5f), style = stroke)
                drawCircle(tint, radius = w * 0.045f, center = p(0.5f, 0.32f))
                drawLine(tint, p(0.5f, 0.45f), p(0.5f, 0.7f), sw, StrokeCap.Round)
            }
            Glyph.REFRESH -> {
                drawArc(
                    color = tint,
                    startAngle = -60f,
                    sweepAngle = 300f,
                    useCenter = false,
                    topLeft = p(0.18f, 0.18f),
                    size = Size(w * 0.64f, w * 0.64f),
                    style = stroke
                )
                drawLine(tint, p(0.68f, 0.21f), p(0.53f, 0.17f), sw, StrokeCap.Round)
                drawLine(tint, p(0.68f, 0.21f), p(0.66f, 0.37f), sw, StrokeCap.Round)
            }
            Glyph.CHECK -> {
                drawLine(tint, p(0.2f, 0.52f), p(0.42f, 0.73f), sw, StrokeCap.Round)
                drawLine(tint, p(0.42f, 0.73f), p(0.8f, 0.28f), sw, StrokeCap.Round)
            }
            Glyph.PIN -> {
                drawCircle(tint, radius = w * 0.22f, center = p(0.5f, 0.4f), style = stroke)
                drawLine(tint, p(0.35f, 0.56f), p(0.5f, 0.88f), sw, StrokeCap.Round)
                drawLine(tint, p(0.65f, 0.56f), p(0.5f, 0.88f), sw, StrokeCap.Round)
                drawCircle(tint, radius = w * 0.06f, center = p(0.5f, 0.4f))
            }
        }
    }
}

@Composable
fun RingSpinner(color: Color, iconSize: Dp = 18.dp, strokeWidth: Dp = 2.dp) {
    val transition = rememberInfiniteTransition(label = "ringSpinner")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart),
        label = "ringSpinnerAngle"
    )
    Canvas(Modifier.size(iconSize).graphicsLayer { rotationZ = angle }) {
        val sw = strokeWidth.toPx()
        drawArc(
            color = color,
            startAngle = 0f,
            sweepAngle = 270f,
            useCenter = false,
            topLeft = Offset(sw / 2f, sw / 2f),
            size = Size(size.width - sw, size.height - sw),
            style = Stroke(width = sw, cap = StrokeCap.Round)
        )
    }
}

// MARK: - 卡片

/// 实色底卡片（浅色白 / 深色 #1C1C1E），带细边。
@Composable
fun SolidCard(
    modifier: Modifier = Modifier,
    corner: Dp = 14.dp,
    padding: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(corner)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (p.isDark) Modifier
                else Modifier.shadow(3.dp, shape, clip = true, ambientColor = p.shadow, spotColor = p.shadow)
            )
            .clip(shape)
            .background(p.card)
            .padding(padding),
        content = content
    )
}

/// 卡内控件实色底（浅灰 / 深灰，与外卡区分）。
@Composable
fun InnerCard(
    modifier: Modifier = Modifier,
    corner: Dp = 12.dp,
    padding: PaddingValues = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
    content: @Composable BoxScope.() -> Unit
) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(corner)
    Box(
        modifier = modifier
            .clip(shape)
            .background(p.inner)
            .padding(padding),
        content = content
    )
}

@Composable
fun Hairline(modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    Box(modifier.fillMaxWidth().height(0.7.dp).background(p.separator))
}

// MARK: - 小徽标 / 标签

@Composable
fun TypeChip(text: String, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(50)
    Box(
        modifier = modifier
            .clip(shape)
            .background(p.blue.copy(alpha = 0.14f))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        BasicText(text, style = textStyle(p.blue, 11f, FontWeight.SemiBold), maxLines = 1)
    }
}

@Composable
fun OrangeTag(text: String, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    BasicText(text, style = textStyle(p.orange, 11f, FontWeight.Medium), modifier = modifier, maxLines = 2)
}

/// 磨砂筛选胶囊（内容层内使用，不采样 backdrop）。
@Composable
fun FilterChip(text: String, highlighted: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    GlassSurface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        tone = if (highlighted) GlassTone.SELECTED else GlassTone.NEUTRAL,
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 11.dp, vertical = 6.dp)
    ) {
        BasicText(
            text,
            style = textStyle(if (highlighted) Color.White else p.textPrimary, 12f, FontWeight.SemiBold),
            maxLines = 1
        )
    }
}

/// 错误 / 空状态提示卡片。
@Composable
fun EmptyCard(title: String, message: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    val p = LocalPalette.current
    SolidCard(modifier = modifier) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            BasicText(
                title,
                style = textStyle(p.textPrimary, 15f, FontWeight.Bold, textAlign = TextAlign.Center),
                modifier = Modifier.fillMaxWidth()
            )
            BasicText(
                message,
                style = textStyle(p.textSecondary, 12f, textAlign = TextAlign.Center, lineHeight = 18f),
                modifier = Modifier.fillMaxWidth()
            )
            if (action != null) {
                Spacer(Modifier.height(2.dp))
                action()
            }
        }
    }
}

// MARK: - 车次结果卡片（结果页 / 同城替代 / 对比结果共用）

@Composable
fun TrainRowCard(
    result: TrainResult,
    fromName: String,
    toName: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (p.isDark) Modifier
                else Modifier.shadow(2.dp, shape, clip = true, ambientColor = p.shadow, spotColor = p.shadow)
            )
            .clip(shape)
            .background(p.card)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BasicText(result.train.code, style = textStyle(p.textPrimary, 17f, FontWeight.Bold))
            TypeChip(result.train.typeName)
            Spacer(Modifier.weight(1f))
            BasicText(fmtDuration(result.durationMin), style = textStyle(p.textSecondary, 12f))
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column {
                BasicText(fmtMin(result.departMin), style = textStyle(p.textPrimary, 20f, FontWeight.Bold))
                BasicText(fromName, style = textStyle(p.textSecondary, 12f))
            }
            GlyphIcon(Glyph.ARROW_RIGHT, p.textSecondary, 14.dp)
            Column {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    BasicText(fmtMin(result.arriveMin), style = textStyle(p.textPrimary, 20f, FontWeight.Bold))
                    val dl = dayLabel(result.arriveMin)
                    if (dl.isNotEmpty()) OrangeTag(dl)
                }
                BasicText(toName, style = textStyle(p.textSecondary, 12f))
            }
            Spacer(Modifier.weight(1f))
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                BasicText(
                    "${result.train.fromName} → ${result.train.toName}",
                    style = textStyle(p.textSecondary, 11f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (result.train.onlyFirstLast) OrangeTag("仅首末站时刻")
            }
        }
    }
}

// MARK: - 横向滚动行容器

@Composable
fun HorizScrollRow(
    modifier: Modifier = Modifier,
    spacing: Dp = 8.dp,
    content: @Composable () -> Unit
) {
    Box(modifier = modifier.horizontalScroll(rememberScrollState())) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing),
            content = { content() }
        )
    }
}

/// 画布文字绘制辅助（android.graphics.Paint），用于地图站点名 / 时空图标注。
internal fun DrawScope.drawLabel(
    text: String,
    x: Float,
    y: Float,
    paint: android.graphics.Paint,
    alpha: Int = 255
) {
    val old = paint.alpha
    paint.alpha = alpha
    drawContext.canvas.nativeCanvas.drawText(text, x, y, paint)
    paint.alpha = old
}
