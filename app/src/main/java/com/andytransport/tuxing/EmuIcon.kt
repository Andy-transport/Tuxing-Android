package com.andytransport.tuxing

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// MARK: - 自画动车组车头图标（原创矢量，不描摹任何现成图、不含任何 logo）
// 按车型家族以鼻型 / 风挡 / 色带区分；配不上用通用兜底。

enum class EmuFamily(val label: String, val stripe: Color, val noseSharpness: Float, val splitWindshield: Boolean) {
    CRH1("CRH1", Color(0.15f, 0.45f, 0.85f), 0.25f, true),
    CRH2("CRH2", Color(0.10f, 0.35f, 0.75f), 0.45f, true),
    CRH3("CRH3", Color(0.55f, 0.60f, 0.65f), 0.55f, false),
    CRH5("CRH5", Color(0.20f, 0.55f, 0.80f), 0.45f, true),
    CRH6("CRH6", Color(0.15f, 0.65f, 0.55f), 0.25f, true),
    CRH380("CRH380", Color(0.10f, 0.30f, 0.70f), 0.80f, false),
    CR400AF("CR400AF", Color(0.85f, 0.20f, 0.20f), 0.95f, false),
    CR400BF("CR400BF", Color(0.85f, 0.65f, 0.20f), 0.95f, false),
    CR300AF("CR300AF", Color(0.80f, 0.35f, 0.30f), 0.70f, false),
    CR300BF("CR300BF", Color(0.75f, 0.55f, 0.25f), 0.70f, false),
    CJ("CJ", Color(0.30f, 0.60f, 0.90f), 0.25f, true),
    GENERIC("通用", Color(0.35f, 0.45f, 0.60f), 0.55f, false);

    companion object {
        fun of(model: String): EmuFamily {
            val m = model.uppercase().replace("-", "")
            if (m.startsWith("CR400AF")) return CR400AF
            if (m.startsWith("CR400BF")) return CR400BF
            if (m.startsWith("CR300AF")) return CR300AF
            if (m.startsWith("CR300BF")) return CR300BF
            if (m.startsWith("CRH380")) return CRH380
            if (m.startsWith("CRH1")) return CRH1
            if (m.startsWith("CRH2")) return CRH2
            if (m.startsWith("CRH3")) return CRH3
            if (m.startsWith("CRH5")) return CRH5
            if (m.startsWith("CRH6")) return CRH6
            if (m.startsWith("CJ")) return CJ
            return GENERIC
        }
    }
}

@Composable
fun EmuIconView(model: String, width: Dp = 56.dp, modifier: Modifier = Modifier) {
    val family = EmuFamily.of(model)
    Canvas(modifier.width(width).height(width * 0.78f)) {
        val w = size.width
        val h = size.height
        val cx = w / 2f
        val sharp = family.noseSharpness
        val topHalf = w * 0.40f
        val bottomHalf = w * (0.40f - 0.20f * sharp)
        val topY = h * 0.08f
        val shoulderY = h * (0.45f + 0.15f * sharp)
        val bottomY = h * 0.94f

        val body = Path().apply {
            moveTo(cx - topHalf, shoulderY)
            quadraticBezierTo(cx - topHalf, topY, cx, topY)
            quadraticBezierTo(cx + topHalf, topY, cx + topHalf, shoulderY)
            quadraticBezierTo(cx + topHalf, h * 0.80f, cx + bottomHalf, bottomY)
            lineTo(cx - bottomHalf, bottomY)
            quadraticBezierTo(cx - topHalf, h * 0.80f, cx - topHalf, shoulderY)
            close()
        }
        drawPath(body, Color(0.96f, 0.96f, 0.96f))
        drawPath(body, Color(0.55f, 0.55f, 0.55f), style = Stroke(width = 1.2f * density))

        // 风挡
        val glassY = h * 0.20f
        val glassH = h * 0.20f
        val glassHalf = w * 0.30f
        val glassColor = Color(0.12f, 0.18f, 0.28f)
        if (family.splitWindshield) {
            for (side in listOf(-1f, 1f)) {
                val x = cx + side * w * 0.03f + if (side < 0f) -glassHalf else 0f
                val rect = Path().apply {
                    addRoundRect(
                        RoundRect(
                            Rect(x, glassY, x + glassHalf, glassY + glassH),
                            CornerRadius(4f * density, 4f * density)
                        )
                    )
                }
                drawPath(rect, glassColor)
            }
        } else {
            val glass = Path().apply {
                moveTo(cx - glassHalf, glassY)
                lineTo(cx + glassHalf, glassY)
                quadraticBezierTo(cx + glassHalf, glassY + glassH, cx, glassY + glassH + h * 0.10f * sharp)
                quadraticBezierTo(cx - glassHalf, glassY + glassH, cx - glassHalf, glassY)
                close()
            }
            drawPath(glass, glassColor)
        }

        // 色带
        val stripeY = h * 0.62f
        val stripe = Path().apply {
            moveTo(cx - topHalf + 2f, stripeY)
            quadraticBezierTo(cx, stripeY + h * 0.10f * sharp, cx + topHalf - 2f, stripeY)
            lineTo(cx + topHalf - 2f, stripeY + h * 0.09f)
            quadraticBezierTo(cx, stripeY + h * (0.09f + 0.10f * sharp), cx - topHalf + 2f, stripeY + h * 0.09f)
            close()
        }
        clipPath(body) {
            drawPath(stripe, family.stripe)
        }

        // 头灯
        for (side in listOf(-1f, 1f)) {
            drawOval(
                color = Color(1.0f, 0.90f, 0.55f),
                topLeft = Offset(cx + side * w * 0.26f - w * 0.045f, h * 0.80f),
                size = Size(w * 0.09f, h * 0.07f)
            )
        }
    }
}
