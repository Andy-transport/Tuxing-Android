package com.andytransport.tuxing

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/// 显示外观选项：默认跟随系统（浅色 / 深色自动切换）。
enum class AppearanceMode(val raw: String, val label: String, val footnote: String) {
    SYSTEM("system", "跟随系统", "跟随手机系统外观，自动切换浅色 / 深色主题。"),
    DARK("dark", "深色", "固定使用深色主题（纯黑背景 + 深灰卡片）。"),
    LIGHT("light", "浅色", "固定使用浅色主题（系统分组灰背景 + 白色卡片）。");

    companion object {
        fun from(raw: String?): AppearanceMode = entries.firstOrNull { it.raw == raw } ?: SYSTEM
    }
}

/// 途行 iOS 版系统配色（systemGroupedBackground / secondarySystemGroupedBackground /
/// tertiarySystemGroupedBackground + systemBlue），浅色深色两套。
@Immutable
data class Palette(
    val isDark: Boolean,
    val background: Color,
    val card: Color,
    val inner: Color,
    val separator: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val blue: Color,
    val green: Color,
    val red: Color,
    val orange: Color,
    val purple: Color,
    val gray: Color,
    val shadow: Color,
    /// 液态玻璃 / 磨砂表面底色。
    val glassSurface: Color,
    /// API 26–32 降级磨砂底色。
    val fallbackGlass: Color
)

val DarkPalette = Palette(
    isDark = true,
    background = Color(0xFF000000),
    card = Color(0xFF1C1C1E),
    inner = Color(0xFF2C2C2E),
    separator = Color(0xFF38383A),
    textPrimary = Color(0xFFFFFFFF),
    textSecondary = Color(0xFF98989F),
    textMuted = Color(0xFF6E6E73),
    blue = Color(0xFF0A84FF),
    green = Color(0xFF30D158),
    red = Color(0xFFFF453A),
    orange = Color(0xFFFF9F0A),
    purple = Color(0xFFBF5AF2),
    gray = Color(0xFF8E8E93),
    shadow = Color.Black,
    glassSurface = Color(0xFF1C1C1E).copy(alpha = 0.46f),
    fallbackGlass = Color(0xFF1C1C1E).copy(alpha = 0.90f)
)

val LightPalette = Palette(
    isDark = false,
    background = Color(0xFFF2F2F7),
    card = Color(0xFFFFFFFF),
    inner = Color(0xFFF2F2F7),
    separator = Color(0xFFC6C6C8),
    textPrimary = Color(0xFF000000),
    textSecondary = Color(0xFF616166),
    textMuted = Color(0xFF86868B),
    blue = Color(0xFF007AFF),
    green = Color(0xFF34C759),
    red = Color(0xFFFF3B30),
    orange = Color(0xFFFF9500),
    purple = Color(0xFFAF52DE),
    gray = Color(0xFF8E8E93),
    shadow = Color(0x14000000),
    glassSurface = Color.White.copy(alpha = 0.55f),
    fallbackGlass = Color.White.copy(alpha = 0.88f)
)

val LocalPalette = staticCompositionLocalOf { LightPalette }
